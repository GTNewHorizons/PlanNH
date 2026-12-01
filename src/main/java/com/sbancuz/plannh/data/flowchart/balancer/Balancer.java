package com.sbancuz.plannh.data.flowchart.balancer;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

import com.sbancuz.plannh.PlanNH;
import com.sbancuz.plannh.data.flowchart.Graph;
import com.sbancuz.plannh.data.flowchart.Node;
import com.sbancuz.plannh.data.flowchart.balancer.alternatives.Alternatives;
import com.sbancuz.plannh.data.flowchart.balancer.alternatives.Enumerator;
import com.sbancuz.plannh.data.properties.RecipeProperty;

/**
 * The single entry point of the balancer package. Every {@link BalanceMode} is a {@link Chain}:
 * NONE is an empty chain that leaves the point untested, OUTPUT / INPUT are each one
 * {@code ExtentMinStage} pick, and AUTO is the full lexicographic chain plus its pass-2 replay.
 * The chain is the whole difference between the modes; {@link #balance} is the GUI-facing read-out
 * over that machinery.
 */
public final class Balancer {

    private Balancer() {}

    /**
     * Runs the mode's chain against the chart and returns the context plus its {@link Settlement}
     * (a point, or the reason there is none). Callers that want a fresh budget hand one rebuilt per
     * call; {@link Graph#balance()} thunks the mode here.
     */
    public static RunContext run(final BalanceMode mode, final Graph graph) {
        return run(mode, graph, Profiler.disabled());
    }

    /**
     * The same run with an instrumentation hook attached. The profiler's {@code runStarted} event
     * fires with the model's size, each chain element reports through it, and {@code runFinished}
     * hands back a {@link SolutionView} - only ever built here, when a profiler is actually
     * attached, so the default path never constructs it.
     */
    public static RunContext run(final BalanceMode mode, final Graph graph, final Profiler profiler) {
        final SolveContext ctx = ctxOf(mode, graph, Map.of(), profiler);
        profiler.runStarted(
            mode,
            ctx.model.machines.size(),
            ctx.model.connectedPorts.size(),
            ctx.model.gates.size(),
            ctx.model.edges.size());
        final long start = System.currentTimeMillis();
        // Unpinned chart = wiring, not a problem to solve: AUTO reports the NO_PIN idle answer.
        // The OUTPUT / INPUT modes solve regardless - their "fewest machines" LP needs no scale anchor.
        if (mode == BalanceMode.AUTO && !ctx.anyPin) {
            profiler.runFinished(null, SolverMessage.NO_PIN.describe());
            return new RunContext(ctx, new Settlement.Stalled(SolverMessage.NO_PIN.toNote()));
        }
        final Settlement settlement = mode.chain()
            .run(ctx);
        final SolutionView view = profiler.enabled() && ctx.point() != null
            ? SolutionView.of(ctx, System.currentTimeMillis() - start)
            : null;
        profiler.runFinished(
            view,
            settlement instanceof Settlement.Stalled(Note reason) ? reason.describe() : null);
        return new RunContext(ctx, settlement);
    }

    /** The context after a run plus how it ended: a point, or the reason it stalled. */
    public record RunContext(SolveContext ctx, Settlement settlement) {}

    private static SolveContext ctxOf(final BalanceMode mode, final Graph graph,
        final Map<UUID, Double> extraExtentPins, final Profiler profiler) {
        final long budgetMillis = mode.heuristics()
            .numerics().solveBudgetMillis;
        return new SolveContext(
            graph,
            mode.heuristics(),
            Budget.of(budgetMillis),
            extraExtentPins,
            mode.pins(),
            profiler);
    }

    /**
     * Runs the mode's chain against the chart and then, when the mode has a choices surface
     * ({@link BalanceMode#supportsAlternatives()}), the alternatives search around the committed
     * point. A stored {@link ChoiceKey} that cannot be resolved or needs more gates than the
     * answer produces the same notes the corpus keys on, and the point stays the solver's own.
     */
    public static Alternatives alternatives(final BalanceMode mode, final Graph graph) {
        return alternatives(mode, graph, null, Map.of());
    }

    /**
     * As above, but with a stored {@link ChoiceKey} to honour (applied between the solve and the
     * enumeration) and per-machine extent pins.
     */
    public static Alternatives alternatives(final BalanceMode mode, final Graph graph,
                                            @Nullable final ChoiceKey choice, final Map<UUID, Double> extraExtentPins) {
        final SolveContext ctx = context(mode, graph, extraExtentPins);
        if (mode == BalanceMode.AUTO && !ctx.anyPin || ctx.model.machines.isEmpty()) {
            return new Alternatives(null, List.of(), true, List.of());
        }
        final Settlement settlement = mode.chain()
            .run(ctx);
        if (settlement instanceof final Settlement.Stalled stalled || ctx.point() == null) {
            return new Alternatives(null, List.of(), true, List.of());
        }
        if (!mode.supportsAlternatives()) {
            // The simple modes have no choices to offer; still answer with an empty, complete list
            // so the panel renders nothing rather than a broken promise.
            return new Alternatives(ctx.keyOf(ctx.support()), List.of(), true, List.of());
        }
        if (choice != null) {
            ctx.commit(Enumerator.applyChoice(ctx, choice));
        }
        return Enumerator.enumerate(ctx);
    }

    /**
     * Reads the chart into the context that a mode's chain runs under. Call on the thread that edits the chart. The
     * chain can then run on any thread.
     */
    public static SolveContext context(final BalanceMode mode, final Graph graph,
        final Map<UUID, Double> extraExtentPins) {
        return ctxOf(mode, graph, extraExtentPins, Profiler.disabled());
    }

    /**
     * The GUI entry: solves and enumerates in one pass, so the panel does not pay for the whole
     * pipeline twice - once to draw the chart and again to ask what else it could have been. Unlike
     * {@link #run}, the {@link SolutionView} is always built: the panel is a real consumer of it
     * (the boundary, the open-gate count, the solver notes), not just the profiler.
     *
     * @param choice          a stored {@link ChoiceKey} to honour between the solve and the
     *                        enumeration, or null for the solver's own answer.
     * @param extraExtentPins per-machine extent pins (crafts/s), e.g. from a target-rate pin.
     */
    public static Answer solveWithAlternatives(final BalanceMode mode, final Graph graph,
        @Nullable final ChoiceKey choice, final Map<UUID, Double> extraExtentPins) {
        return solve(mode, context(mode, graph, extraExtentPins), choice);
    }

    /**
     * The part of {@link #solveWithAlternatives} after the chart is read. An edit of the chart while this runs can make
     * the answer wrong, so cancel {@code ctx.budget} on an edit and drop the answer.
     */
    public static Answer solve(final BalanceMode mode, final SolveContext ctx, @Nullable final ChoiceKey choice) {
        final long start = System.currentTimeMillis();
        if (ctx.model.machines.isEmpty()) {
            return new Answer.Failed(SolverMessage.EMPTY_GRAPH.toNote());
        }
        if (mode == BalanceMode.AUTO && !ctx.anyPin) {
            return new Answer.Failed(SolverMessage.NO_PIN.toNote());
        }
        final Settlement settlement = mode.chain()
            .run(ctx);
        if (settlement instanceof final Settlement.Stalled stalled) {
            return new Answer.Failed(stalled.reason());
        }
        if (ctx.point() == null) {
            return new Answer.Failed(SolverMessage.BALANCE_FAILED.toNote(ctx.rejection));
        }
        if (ctx.budget.isCancelled()) {
            return new Answer.Failed(SolverMessage.SOLVER_BUDGET.toNote("CANCELLED"));
        }
        if (choice != null && mode.supportsAlternatives()) {
            ctx.commit(Enumerator.applyChoice(ctx, choice));
        }
        // The independent conservation check is AUTO's contract - the extent-flow family's positive
        // "at least" residuals (OUTPUT / INPUT) legitimately fail it, so those modes never route
        // through this entry.
        if (mode == BalanceMode.AUTO) {
            final String residualError = ctx.validate(ctx.extents(), ctx.flows(), ctx.externals());
            if (residualError != null) {
                return new Answer.Failed(SolverMessage.VALIDATION_FAILED.toNote(residualError));
            }
        }
        final SolutionView view = SolutionView.of(ctx, System.currentTimeMillis() - start);
        final Alternatives alternatives = mode.supportsAlternatives() ? Enumerator.enumerate(ctx)
            : new Alternatives(ctx.keyOf(ctx.support()), List.of(), true, List.of());
        return new Answer.Solved(view, alternatives);
    }

    /** A solved chart plus the other answers it could have had, or the failure that prevented both. */
    public sealed interface Answer permits Answer.Solved,Answer.Failed {

        /** The solve committed a usable point and the enumeration that goes with it. */
        record Solved(SolutionView solution, Alternatives alternatives) implements Answer {}

        /** The solve committed no point; {@code failure} is why. */
        record Failed(Note failure) implements Answer {}
    }

    /**
     * The GUI dispatcher: every solving mode runs the SAME engine - build a context, run the
     * mode's own {@link Chain}, and derive the result from the committed point's {@link SolutionView}
     * - so a new balancer is a new {@link BalanceMode} constant and nothing else. Only NONE is a
     * separate branch, because it never solves: the chart's configured counts as-is, which the chain
     * cannot express (an empty chain stalls rather than succeeding-without-a-point).
     */
    @Nonnull
    public static BalanceResult balance(final Graph graph, final BalanceMode mode) {
        if (mode == BalanceMode.NONE) {
            return configured(graph);
        }
        // One pass produces both the chart and the answers it could have had: the panel shows the
        // alternatives unconditionally now, and re-deriving them would mean solving twice per edit.
        return resolve(graph, mode, solveWithAlternatives(mode, graph, graph.getExcessChoice(), Map.of()));
    }

    /** Turns an answer of {@link #solve} into the numbers of the chart. Reads the live nodes of {@code graph}. */
    @Nonnull
    public static BalanceResult resolve(final Graph graph, final BalanceMode mode, final Answer answer) {
        if (answer instanceof final Answer.Failed failed) {
            final Note reason = failed.failure();
            if (reason != null && reason.message() == SolverMessage.NO_PIN) {
                // Expected state, not an error: an unpinned chart is just wiring, so it gets no
                // quantities at all rather than numbers derived from an anchor nobody set.
                PlanNH.LOG.info("{} balance idle: {}", mode, reason.describe());
            } else {
                PlanNH.LOG.warn(
                    "{} balance failed ({}); showing the chart without solve-derived quantities",
                    mode,
                    reason == null ? "no point" : reason.describe());
            }
            final List<Note> failureNotes = reason == null ? List.of() : List.of(reason);
            return unsolved(graph, mode, failureNotes);
        }
        final Answer.Solved solved = (Answer.Solved) answer;
        final SolutionView view = solved.solution();
        for (final Note note : view.notes) {
            PlanNH.LOG.info("{} balance: {}", mode, note.describe());
        }
        PlanNH.LOG.info(
            "{} balance: {} machines, {} open gates, {}ms",
            mode,
            view.copyCounts.size(),
            view.openGates,
            view.wallMillis);
        return buildResultFractional(graph, view.copyCounts, view.notes, view, solved.alternatives());
    }

    /**
     * Builds the result of a chart without a solve. The machine counts are 0 when the mode is AUTO, and the configured
     * counts otherwise.
     */
    @Nonnull
    public static BalanceResult unsolved(final Graph graph, final BalanceMode mode, final List<Note> notes) {
        final Map<UUID, Double> counts = mode == BalanceMode.AUTO ? Map.of() : configuredCounts(graph);
        return buildResultFractional(graph, counts, notes, null, null);
    }

    @Nonnull
    public static BalanceResult configured(final Graph graph) {
        return buildResultFractional(graph, configuredCounts(graph), List.of(), null, null);
    }

    /**
     * The configured machine counts: NONE's answer, and the simple modes' answer when their solve
     * is refused. A chart with no solve-derived quantities reads its own configuration.
     */
    @Nonnull
    private static Map<UUID, Double> configuredCounts(final Graph graph) {
        final Map<UUID, Double> counts = new HashMap<>();
        for (final Node node : graph.allNodes()
            .toList()) {
            if (!node.isAvailable()) continue;
            counts.put(node.getId(), (double) node.configuredCopies());
        }
        return counts;
    }

    /**
     * Builds the balance result from (possibly fractional) machine counts. Every displayed
     * number derives from the exact fractional count; rounding up for placement is left to the
     * reader. A node missing from {@code copyCounts} reads zero - the way a chart with no
     * solve-derived quantities is presented.
     */
    @Nonnull
    private static BalanceResult buildResultFractional(final Graph graph, final Map<UUID, Double> copyCounts,
        final List<Note> notes, @Nullable final SolutionView auto, @Nullable final Alternatives alternatives) {
        final Map<UUID, NodeBalance> nodeBalances = new HashMap<>();
        final Map<RecipeProperty<?>, Double> propertyTotals = new HashMap<>();
        double totalOps = 0;
        int totalDuration = 0;

        for (final Node node : graph.allNodes().toList()) {
            if (!node.isAvailable()) continue;
            final double count = copyCounts.getOrDefault(node.getId(), 0.0);
            totalOps += count;

            final var eff = node.computeEffect();
            final double energyPerOp = eff.energyPerT();
            final int durPerOp = eff.durationTicks();
            final int throughputFactor = eff.throughputFactor();

            final long totalEnergy = Math.round(energyPerOp * durPerOp * count);
            if (durPerOp > totalDuration) totalDuration = durPerOp;

            final Map<Integer, Double> effOuts = new HashMap<>(node.getOutputs().size());
            for (int i = 0; i < node.getOutputs().size(); i++) {
                final var outStack = node.getOutputs().get(i);
                final double total = count * Math.max(0d, outStack.getAmount()) * outStack.getChance()
                    * eff.outputMultiplier(i)
                    * throughputFactor;
                if (total <= 0) continue;
                effOuts.put(i, total);
            }

            final Map<Integer, Double> effIns = new HashMap<>(node.getInputs().size());
            for (int i = 0; i < node.getInputs().size(); i++) {
                final var inStack = node.getInputs().get(i);
                final double total = count * Math.max(0d, inStack.getAmount()) * inStack.getChance()
                    * eff.inputMultiplier(i)
                    * throughputFactor;
                if (total <= 0) continue;
                effIns.put(i, total);
            }

            final Map<RecipeProperty<?>, Double> propertyContributions = new HashMap<>();
            for (final Map.Entry<RecipeProperty<?>, Object> entry : node.displayProperties(eff).entrySet()) {
                if (entry.getValue() instanceof final Number num) {
                    final double contribution = num.doubleValue() * count;
                    propertyContributions.put(entry.getKey(), contribution);
                    propertyTotals.merge(entry.getKey(), contribution, Double::sum);
                }
            }

            nodeBalances.put(
                node.getId(),
                new NodeBalance(count, totalEnergy, durPerOp, effOuts, effIns, propertyContributions));
        }

        if (auto == null) {
            return new BalanceResult.Fallback(nodeBalances, propertyTotals, totalOps, totalDuration, notes);
        }
        return new BalanceResult.Solved(nodeBalances, propertyTotals, totalOps, totalDuration, notes, auto, alternatives);
    }

    /** One machine's share of a solved balance, for the node widget and the machine-count panel. */
    public record NodeBalance(double operations, long totalEnergy, int durationPerOp,
        Map<Integer, Double> effectiveOutputs, Map<Integer, Double> effectiveInputs,
        Map<RecipeProperty<?>, Double> propertyContributions) {}

}
