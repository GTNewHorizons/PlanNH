package com.sbancuz.plannh.data.flowchart;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.IntPredicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import javax.annotation.Nullable;

import com.sbancuz.plannh.data.flowchart.balancer.BalanceMode;
import com.sbancuz.plannh.data.flowchart.balancer.BalanceResult;
import com.sbancuz.plannh.data.flowchart.balancer.BalanceView;
import com.sbancuz.plannh.data.flowchart.balancer.ChoiceKey;
import com.sbancuz.plannh.data.flowchart.balancer.LiveBalance;
import com.sbancuz.plannh.data.flowchart.balancer.PortRef;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.Setter;

@Getter
public class Graph {

    /**
     * Sorted, so the graph hands its contents back in id order and every consumer that needs a
     * reproducible answer gets one without sorting first - the solver, the serializer, the router
     * and the layout all read these directly.
     */
    private final GraphIndex<Node> nodes = new GraphIndex<>();
    private final GraphIndex<Edge> edges = new GraphIndex<>();
    private final GraphIndex<Note> notes = new GraphIndex<>();
    private final GraphIndex<Group> groups = new GraphIndex<>();
    private final GraphIndex<Knot> knots = new GraphIndex<>();

    @Setter
    private String name;

    @Setter
    private float zoom = 1f;
    @Setter
    private float panX;
    @Setter
    private float panY;
    @Setter
    private boolean snapToGrid;
    @Setter
    private boolean showCoveredArrows;

    private BalanceMode balanceMode = BalanceMode.AUTO;

    /**
     * Per-graph undo/redo stack, transient because snapshots are content-encoded and never stored.
     */
    @Setter
    private transient UndoHistory undoHistory = new UndoHistory();

    /**
     * The display view, built on first ask after a solve rather than with it: the canvas wants the
     * boundary every frame and never the choices, which the summary reads straight from the solve.
     */
    private transient List<BalanceView.Boundary> boundaryView = null;
    @Getter(AccessLevel.NONE)
    @Nullable
    private transient BalanceResult boundaryFor = null;

    /**
     * Monotonic counter bumped on every mutation; derived caches (the solve, the summary, the
     * boundary view) each compare against it to know when they are stale. Transient because
     * a loaded plan starts cold and re-derives everything on first ask.
     */
    private transient long version = 0;

    @Getter(AccessLevel.NONE)
    private final transient LiveBalance liveBalance = new LiveBalance(this);

    public Graph() {
        this.name = "";
    }

    public Graph(final String name) {
        this.name = name;
    }

    /** Configures a filtered save view without removing entries from the live indexes. */
    public void prepareForSave() {
        final Set<UUID> ids = allNodes().map(Node::getId)
            .collect(Collectors.toSet());
        edges.setValidator(edge -> ids.contains(edge.getSourceNodeId()) && ids.contains(edge.getTargetNodeId()));
    }

    /** Repairs loaded model state and returns the number of discarded entries. */
    public int validate() {
        final int malformed = nodes.validate() + notes.validate() + groups.validate() + knots.validate();
        prepareForSave();
        if (name == null) name = "";
        if (balanceMode == null) balanceMode = BalanceMode.AUTO;
        final int discarded = malformed + edges.validate();
        repairKnots();
        return discarded;
    }

    /** Take the ports of removed nodes out of the knots, remove each empty knot, and link each knot again. */
    private void repairKnots() {
        final Set<UUID> ids = allNodes().map(Node::getId)
            .collect(Collectors.toSet());
        for (final Knot knot : knots.values()) {
            knot.getPorts()
                .removeIf(port -> !ids.contains(port.nodeId()));
            linkKnot(knot);
        }
        knots.values()
            .removeIf(
                knot -> knot.getPorts()
                    .isEmpty());
    }

    /** Add an edge for each pair of an output port and an input port of {@code knot} that doesn't have an edge. */
    private void linkKnot(final Knot knot) {
        final List<PortRef> ports = knot.getPorts();
        for (final PortRef output : ports) {
            if (output.input()) continue;
            for (final PortRef input : ports) {
                if (!input.input() || hasEdge(output, input)) continue;

                final Edge edge = new Edge(output, input);
                edges.put(edge.getId(), edge);
            }
        }
    }

    private boolean hasEdge(final PortRef output, final PortRef input) {
        for (final Edge edge : edges.values()) {
            if (edge.getSource()
                .equals(output)
                && edge.getTarget()
                    .equals(input))
                return true;
        }
        return false;
    }

    /** Grouped nodes belong to their group's children, not the top-level node index. */
    public Stream<Node> allNodes() {
        return Stream.concat(
            nodes.values()
                .stream(),
            groups.values()
                .stream())
            .flatMap(Graph::nodesIn);
    }

    /** All current graph data, including groups and their nested children. */
    public Stream<GraphData> allData() {
        return Stream.concat(
            Stream.concat(
                nodes.values()
                    .stream(),
                notes.values()
                    .stream()),
            groups.values()
                .stream()
                .flatMap(Graph::dataIn));
    }

    private static Stream<GraphData> dataIn(final GraphData data) {
        if (data instanceof Group group) return Stream.concat(
            Stream.of(group),
            group.getChildren()
                .values()
                .stream()
                .flatMap(Graph::dataIn));
        return Stream.of(data);
    }

    /** Recipe descendants of a node or group; annotations do not contribute to calculations. */
    public static Stream<Node> nodesIn(final GraphData data) {
        if (data.invalid()) return Stream.empty();
        if (data instanceof Node node) return Stream.of(node);
        if (data instanceof Group group) {
            return group.getChildren()
                .entrySet()
                .stream()
                .filter(
                    entry -> entry.getValue() != null && entry.getKey()
                        .equals(
                            entry.getValue()
                                .getId()))
                .flatMap(entry -> nodesIn(entry.getValue()));
        }
        return Stream.empty();
    }

    /**
     * Mutations bump the graph version internally; callers that change solve-relevant
     * state should route through the graph's own methods instead. This is closely related to the maps at
     * the beginning which should have proper accessors
     */
    public void bumpVersion() {
        version++;
        boundaryView = null;
        liveBalance.cancel();
    }

    public ChoiceKey getExcessChoice() {
        return Plan.getInstance()
            .getSummary()
            .getExcessChoice();
    }

    public void setExcessChoice(final ChoiceKey choice) {
        Plan.getInstance()
            .getSummary()
            .setExcessChoice(choice);
        bumpVersion();
    }

    public void setBalanceMode(final BalanceMode mode) {
        balanceMode = mode;
        bumpVersion();
    }

    public void removeNode(final UUID id) {
        nodes.remove(id);

        edges.values()
            .removeIf(
                e -> e.getSourceNodeId()
                    .equals(id)
                    || e.getTargetNodeId()
                        .equals(id));
        repairKnots();
        bumpVersion();
    }

    public BalanceResult balance() {
        return liveBalance.current();
    }

    public boolean isBalancing() {
        return liveBalance.isRunning();
    }

    public void stopBalancing() {
        liveBalance.cancel();
    }

    /**
     * Everything crossing the chart's boundary. Held from solve to solve because the canvas asks
     * once per frame and the answer only moves when the chart does.
     */
    public List<BalanceView.Boundary> boundary() {
        final BalanceResult result = balance();
        if (boundaryView == null || boundaryFor != result) {
            boundaryView = BalanceView.boundary(this);
            boundaryFor = result;
        }
        return boundaryView;
    }

    public void addNode(final Node node) {
        nodes.put(node.id, node);
        bumpVersion();
    }

    public void addEdge(final Edge edge) {
        edges.values()
            .removeIf(e -> e.sameConnection(edge));
        edges.put(edge.getId(), edge);
        bumpVersion();
    }

    public void removeEdge(final UUID id) {
        edges.remove(id);
        bumpVersion();
    }

    /**
     * Remove each edge on a port of node {@code nodeId} on side {@code input} whose index passes {@code isRemoved}, and
     * take each such port out of the knot of the port.
     */
    public void removeEdges(final UUID nodeId, final boolean input, final IntPredicate isRemoved) {
        edges.values()
            .removeIf(edge -> {
                final UUID end = input ? edge.getTargetNodeId() : edge.getSourceNodeId();
                final int index = input ? edge.getTargetInputItemIndex() : edge.getSourceOutputItemIndex();
                return end.equals(nodeId) && isRemoved.test(index);
            });

        for (final Knot knot : knots.values()) {
            knot.getPorts()
                .removeIf(
                    port -> port.nodeId()
                        .equals(nodeId) && port.input() == input
                        && isRemoved.test(port.portIndex()));
        }
        repairKnots();
        bumpVersion();
    }

    /**
     * Tie {@code ports} into {@code knot}, and link each output port of the knot to each input port. The knot takes in
     * the ports of {@link #collectTiedPorts}, and {@code tieKnot} removes each other knot of those ports.
     */
    public void tieKnot(final Knot knot, final Collection<PortRef> ports) {
        final Set<PortRef> tied = collectTiedPorts(knot, ports);
        for (final PortRef port : tied) {
            final Knot other = findKnot(port);
            if (other != null && other != knot) knots.remove(other.getId());
        }
        knot.getPorts()
            .clear();
        knot.getPorts()
            .addAll(tied);

        knots.put(knot.getId(), knot);
        linkKnot(knot);
        bumpVersion();
    }

    /**
     * Return the ports of {@code knot} after a tie of {@code ports}. A port in a knot has links only through the knot,
     * so a port linked to a tied port is tied too, and so is each port of another knot of a tied port.
     */
    private Set<PortRef> collectTiedPorts(final Knot knot, final Collection<PortRef> ports) {
        final Set<PortRef> tied = new LinkedHashSet<>();
        final Deque<PortRef> pending = new ArrayDeque<>(knot.getPorts());
        pending.addAll(ports);
        while (!pending.isEmpty()) {
            final PortRef port = pending.pop();
            if (!tied.add(port)) continue;

            final Knot other = findKnot(port);
            if (other != null) pending.addAll(other.getPorts());
            for (final Edge edge : edges.values()) {
                if (edge.getSource()
                    .equals(port)) pending.add(edge.getTarget());
                if (edge.getTarget()
                    .equals(port)) pending.add(edge.getSource());
            }
        }
        return tied;
    }

    public @Nullable Knot findKnot(final PortRef port) {
        for (final Knot knot : knots.values()) {
            if (knot.getPorts()
                .contains(port)) return knot;
        }
        return null;
    }

    /** Take {@code port} out of {@code knot}, and remove the edges between the port and the other ports of the knot. */
    public void untiePort(final Knot knot, final PortRef port) {
        final List<PortRef> ports = knot.getPorts();
        ports.remove(port);
        edges.values()
            .removeIf(
                edge -> (edge.getSource()
                    .equals(port) && ports.contains(edge.getTarget()))
                    || (edge.getTarget()
                        .equals(port) && ports.contains(edge.getSource())));
        if (ports.isEmpty()) knots.remove(knot.getId());
        bumpVersion();
    }

    /** Remove {@code knot}, and keep the edges of the knot. */
    public void untieKnot(final Knot knot) {
        knots.remove(knot.getId());
        bumpVersion();
    }

    /** Remove {@code knot} with the edges between the ports of the knot. */
    public void deleteKnot(final Knot knot) {
        for (final Edge edge : listKnotEdges(knot)) edges.remove(edge.getId());
        knots.remove(knot.getId());
        bumpVersion();
    }

    /** Return the edges between the ports of {@code knot}. */
    public List<Edge> listKnotEdges(final Knot knot) {
        final List<PortRef> ports = knot.getPorts();
        final List<Edge> knotEdges = new ArrayList<>();
        for (final Edge edge : edges.values()) {
            if (ports.contains(edge.getSource()) && ports.contains(edge.getTarget())) knotEdges.add(edge);
        }
        return knotEdges;
    }
}
