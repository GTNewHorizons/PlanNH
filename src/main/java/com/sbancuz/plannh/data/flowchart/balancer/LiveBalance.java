package com.sbancuz.plannh.data.flowchart.balancer;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

import javax.annotation.Nullable;

import com.sbancuz.plannh.PlanNH;
import com.sbancuz.plannh.data.flowchart.Graph;
import com.sbancuz.plannh.nei.config.SolverConfig;

/**
 * The balance of one chart, solved on a worker thread of {@link PlanNH#BACKGROUND} so the client thread doesn't wait
 * for the solver. {@link #current} returns the balance of the last finished solve while a solve for a newer version of
 * the chart runs. Call every method from the thread that edits the chart.
 */
public final class LiveBalance {

    private final Graph graph;

    @Nullable
    private BalanceResult shown;
    private long shownVersion = -1;
    @Nullable
    private String shownFreeIngredients;

    @Nullable
    private Job running;

    public LiveBalance(final Graph graph) {
        this.graph = graph;
    }

    /**
     * The balance of the last finished solve, or {@link Balancer#unsolved} before the first solve finishes. Starts a
     * solve when the chart or the free ingredients changed since the shown balance.
     */
    public BalanceResult current() {
        final String freeIngredients = SolverConfig.freeIngredients();
        if (running != null && running.answer.isDone()) accept(running, freeIngredients);
        if (running == null && !(shownVersion == graph.getVersion() && freeIngredients.equals(shownFreeIngredients))) {
            start(freeIngredients);
        }

        if (shown == null) shown = Balancer.unsolved(graph, graph.getBalanceMode(), List.of());
        return shown;
    }

    public boolean isRunning() {
        return running != null;
    }

    public void cancel() {
        if (running == null) return;
        running.budget.cancel();
        running = null;
    }

    private void accept(final Job job, final String freeIngredients) {
        running = null;
        // the answer of a solve for an older version of the chart is dropped, and current() starts the next solve
        if (!(job.version == graph.getVersion() && job.freeIngredients.equals(freeIngredients))) return;
        show(Balancer.resolve(graph, job.mode, job.answer.join()), job.version, job.freeIngredients);
    }

    private void start(final String freeIngredients) {
        final BalanceMode mode = graph.getBalanceMode();
        final long version = graph.getVersion();
        if (mode == BalanceMode.NONE) {
            show(Balancer.configured(graph), version, freeIngredients);
            return;
        }

        // the context and the choice are read here, because the chart can change during the solve on the worker thread
        final SolveContext context = Balancer.context(mode, graph, Map.of());
        final ChoiceKey choice = graph.getExcessChoice();
        final CompletableFuture<Balancer.Answer> answer = PlanNH.BACKGROUND
            .runOnWorker(() -> Balancer.solve(mode, context, choice))
            .exceptionally(failure -> {
                // solve() reads the live nodes and can throw on an edit during the solve. Graph.bumpVersion() calls
                // cancel(), and cancel() clears `running`
                if (context.budget.isCancelled()) PlanNH.LOG.debug("balance.crashed.cancelled mode={}", mode, failure);
                else PlanNH.LOG.error("balance.crashed mode={}", mode, failure);
                return new Balancer.Answer.Failed(SolverMessage.BALANCE_FAILED.toNote(failure.getMessage()));
            });
        running = new Job(version, freeIngredients, mode, context.budget, answer);
    }

    private void show(final BalanceResult result, final long version, final String freeIngredients) {
        shown = result;
        shownVersion = version;
        shownFreeIngredients = freeIngredients;
    }

    /** A solve on a worker thread, and the version of the chart that the solve read. */
    private record Job(long version, String freeIngredients, BalanceMode mode, Budget budget,
        CompletableFuture<Balancer.Answer> answer) {}
}
