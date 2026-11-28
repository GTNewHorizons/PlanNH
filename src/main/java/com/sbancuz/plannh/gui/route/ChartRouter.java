package com.sbancuz.plannh.gui.route;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;

import javax.annotation.Nullable;

import com.cleanroommc.modularui.widget.sizer.Area;

import it.unimi.dsi.fastutil.ints.Int2IntMap;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntComparators;
import it.unimi.dsi.fastutil.ints.IntIterator;
import it.unimi.dsi.fastutil.ints.IntLinkedOpenHashSet;
import it.unimi.dsi.fastutil.ints.IntList;
import it.unimi.dsi.fastutil.ints.IntSet;

/**
 * The routes of a whole chart, kept up to date as nodes and edges change. {@link #update} routes the nets that changes
 * to the chart made dirty.
 *
 * <p>
 * A net is dirty in these cases:
 * <ul>
 * <li>the terminals of an edge of the net move</li>
 * <li>a moved node crosses a drawn route of the net</li>
 * <li>after {@link #settle}, when a node moved within the reach of the search windows of the net</li>
 * </ul>
 * A drawn net whose terminals moved is routed on the calling thread in the same {@link #update}, whatever the budget,
 * so the arrows of a dragged node stay on the terminals. {@link #update} routes the other dirty nets on the calling
 * thread until the budget runs out, and starts one background job on {@code worker} for the nets left over. The job
 * routes against a snapshot of the chart. {@link #update} drops the result of the job for a net whose edges changed
 * after the snapshot, and for a net that {@link #update} routed on the calling thread after the snapshot.
 *
 * <p>
 * The lanes of one net depend on the routes of the other nets. So when {@link #update} changes a route, the router
 * spreads the lanes of all nets again and passes each net whose drawn routes changed to
 * {@link RouteListener#netChanged}. Call every method from one thread.
 */
public final class ChartRouter {

    private final RouteSettings settings;
    private final Executor worker;
    private final RouterPair foreground;
    private final RouterPair background;
    private final LaneNudger nudger;

    // the chart from the put and remove calls
    private final Int2ObjectMap<Area> nodes = new Int2ObjectOpenHashMap<>();
    private final Int2ObjectMap<EdgeSpec> edges = new Int2ObjectOpenHashMap<>();
    private final List<Area> movedSinceUpdate = new ArrayList<>();
    private @Nullable Area sweptSinceSettle;
    private boolean isChartChanged;
    private long revision;

    // derived from the chart on update
    private AreaIndex obstacles = new AreaIndex(List.of(), 0);
    private AreaIndex tightObstacles = new AreaIndex(List.of(), 0);
    private Int2IntMap obstacleOf = new Int2IntOpenHashMap();
    private final Int2ObjectMap<NetState> nets = new Int2ObjectOpenHashMap<>();
    private final IntSet dirty = new IntLinkedOpenHashSet();
    private final IntSet terminalsMoved = new IntLinkedOpenHashSet();
    private @Nullable CompletableFuture<JobResult> job;

    public ChartRouter(final RouteSettings settings, final Executor worker) {
        final RouteSettings tight = settings.tightened();
        this.settings = settings;
        this.worker = worker;
        this.foreground = new RouterPair(
            new NetRouter(settings, RouteKind.CLEAR),
            new NetRouter(tight, RouteKind.TIGHT));
        this.background = new RouterPair(
            new NetRouter(settings, RouteKind.CLEAR),
            new NetRouter(tight, RouteKind.TIGHT));
        this.nudger = new LaneNudger(settings);
    }

    /** Add a node, or move or resize the node. */
    public void putNode(final int id, final Area bounds) {
        final Area old = nodes.get(id);
        final boolean isSameBox = old != null && old.x() == bounds.x()
            && old.y() == bounds.y()
            && old.w() == bounds.w()
            && old.h() == bounds.h();
        if (isSameBox) return;

        final Area box = new Area(bounds.x(), bounds.y(), bounds.w(), bounds.h());
        nodes.put(id, box);
        movedSinceUpdate.add(padded(box));
        sweep(box);
        if (old != null) sweep(old);
        isChartChanged = true;
        revision++;
    }

    public void removeNode(final int id) {
        final Area old = nodes.remove(id);
        if (old == null) return;

        sweep(old);
        isChartChanged = true;
        revision++;
    }

    /**
     * Add an edge, or change the terminals of the edge. {@link #update} routes an edge after both nodes of the edge are
     * put.
     */
    public void putEdge(final EdgeSpec edge) {
        if (edge.equals(edges.get(edge.id()))) return;

        edges.put(edge.id(), edge);
        isChartChanged = true;
        revision++;
    }

    public void removeEdge(final int id) {
        if (edges.remove(id) == null) return;

        isChartChanged = true;
        revision++;
    }

    /**
     * Mark the nets whose routes can improve after the moves of nodes since the last settle. During a drag,
     * {@link #update} reroutes the nets that the node touches or crosses. Call {@code settle()} after the drag to mark
     * the nets whose search windows reach the path of the node.
     */
    public void settle() {
        if (sweptSinceSettle == null) return;

        final Area reach = new Area(sweptSinceSettle);
        reach.expand(NetRouter.MAX_WINDOW_MARGIN + settings.effectiveStub());
        for (final NetState net : nets.values()) {
            if (net.bounds == null || net.bounds.isTouching(reach)) dirty.add(net.key);
        }
        sweptSinceSettle = null;
    }

    /**
     * Route the dirty nets and report the nets whose drawn routes changed.
     *
     * @param budgetNanos the time to spend routing on the calling thread. The nets left over go to the background job
     * @throws IllegalStateException when a background job failed
     */
    public void update(final long budgetNanos, final RouteListener listener) {
        final long deadline = System.nanoTime() + budgetNanos;
        boolean isChanged = false;
        if (isChartChanged) isChanged = refreshNets(listener);
        markCrossedNets();

        isChanged |= acceptJob();
        isChanged |= routeInPlace(deadline);
        startJob();
        if (isChanged) spreadLanes(listener);
    }

    public boolean isBusy() {
        return job != null || !dirty.isEmpty() || !terminalsMoved.isEmpty();
    }

    /**
     * Route {@code edge} alone against the nodes of the last {@link #update}. The routes of the chart don't change.
     *
     * @return null when a node of {@code edge} wasn't in the last update
     */
    public @Nullable Polyline routeSingleEdge(final EdgeSpec edge) {
        final EdgeEnds ends = resolve(edge);
        if (ends == null) return null;

        return foreground.route(List.of(ends), obstacles, tightObstacles)
            .get(0);
    }

    /** @return true when a net was removed */
    private boolean refreshNets(final RouteListener listener) {
        isChartChanged = false;

        // padded nodes, and the edges with both nodes present
        final IntList nodeIds = new IntArrayList(nodes.keySet());
        nodeIds.unstableSort(IntComparators.NATURAL_COMPARATOR);
        final List<Area> sortedNodes = new ArrayList<>();
        obstacleOf = new Int2IntOpenHashMap();
        for (int k = 0; k < nodeIds.size(); k++) {
            sortedNodes.add(nodes.get(nodeIds.getInt(k)));
            obstacleOf.put(nodeIds.getInt(k), k);
        }
        obstacles = new AreaIndex(sortedNodes, settings.clearance());
        tightObstacles = new AreaIndex(
            sortedNodes,
            settings.tightened()
                .clearance());

        final List<EdgeEnds> resolved = new ArrayList<>();
        for (final EdgeSpec edge : edges.values()) {
            final EdgeEnds ends = resolve(edge);
            if (ends != null) resolved.add(ends);
        }

        // a new net is dirty, and a drawn net with changed edges is in `terminalsMoved`. Nets that are gone are removed
        final IntSet present = new IntLinkedOpenHashSet();
        for (final List<EdgeEnds> netEdges : new NetPartition(resolved).nets()) {
            final int key = netEdges.get(0)
                .id();
            present.add(key);
            final NetState net = nets.computeIfAbsent(key, unused -> new NetState(key));
            if (net.edges.equals(netEdges)) continue;
            net.edges = netEdges;
            if (netEdges.equals(net.routedEdges)) continue;
            if (net.drawn.isEmpty()) dirty.add(key);
            else terminalsMoved.add(key);
        }

        final IntList gone = new IntArrayList();
        for (final int key : nets.keySet()) if (!present.contains(key)) gone.add(key);
        for (int k = 0; k < gone.size(); k++) {
            nets.remove(gone.getInt(k));
            dirty.remove(gone.getInt(k));
            terminalsMoved.remove(gone.getInt(k));
            listener.netRemoved(gone.getInt(k));
        }
        return !gone.isEmpty();
    }

    /**
     * @return the terminals of {@code edge}, or null when the chart or the last update doesn't have a node of
     *         {@code edge}
     */
    private @Nullable EdgeEnds resolve(final EdgeSpec edge) {
        final Terminal source = terminalOf(edge.source(), Terminal.Side.OUTPUT);
        final Terminal target = terminalOf(edge.target(), Terminal.Side.INPUT);
        return source == null || target == null ? null : new EdgeEnds(edge.id(), source, target);
    }

    private @Nullable Terminal terminalOf(final Anchor anchor, final Terminal.Side side) {
        final Area node = nodes.get(anchor.node());
        if (node == null || !obstacleOf.containsKey(anchor.node())) return null;

        return new Terminal(node.x() + anchor.dx(), node.y() + anchor.dy(), side, obstacleOf.get(anchor.node()));
    }

    /** Mark the nets with a route that a node moved onto. */
    private void markCrossedNets() {
        for (final Area moved : movedSinceUpdate) {
            for (final NetState net : nets.values()) {
                if (net.bounds == null || !net.bounds.isTouching(moved)) continue;
                if (!(isClear(net.routes, false) && isClear(net.drawn, true))) dirty.add(net.key);
            }
        }
        movedSinceUpdate.clear();
    }

    /**
     * @return true when {@code acceptJob()} replaced a route with a result of the job
     * @throws IllegalStateException when the job failed
     */
    private boolean acceptJob() {
        if (job == null || !job.isDone()) return false;

        final JobResult result;
        try {
            result = job.join();
        } catch (final CompletionException failure) {
            throw new IllegalStateException("arrow routing job failed", failure);
        } finally {
            job = null;
        }

        boolean isAccepted = false;
        for (int k = 0; k < result.work.size(); k++) {
            final NetWork work = result.work.get(k);
            final NetState net = nets.get(work.key);
            if (net == null || !net.edges.equals(work.edges) || net.routedRevision >= result.revision) continue;

            net.setRoutes(result.routes.get(k), result.revision);
            isAccepted = true;

            // nodes can move while the job runs. A net whose new route crosses a node is dirty again
            if (!isClear(net.routes, false)) dirty.add(net.key);
        }
        return isAccepted;
    }

    /** @return true when a net was routed */
    private boolean routeInPlace(final long deadline) {
        boolean isRouted = !terminalsMoved.isEmpty();
        for (final int key : terminalsMoved) {
            final NetState net = nets.get(key);
            dirty.remove(key);
            net.setRoutes(foreground.route(net.edges, obstacles, tightObstacles), revision);
        }
        terminalsMoved.clear();

        final IntIterator keys = dirty.iterator();
        while (keys.hasNext() && System.nanoTime() < deadline) {
            final NetState net = nets.get(keys.nextInt());
            keys.remove();
            net.setRoutes(foreground.route(net.edges, obstacles, tightObstacles), revision);
            isRouted = true;
        }
        return isRouted;
    }

    private void startJob() {
        if (job != null || dirty.isEmpty()) return;

        final List<NetWork> work = new ArrayList<>();
        for (final int key : dirty) work.add(new NetWork(key, nets.get(key).edges));
        dirty.clear();

        final AreaIndex snapshot = obstacles;
        final AreaIndex tightSnapshot = tightObstacles;
        final long snapshotRevision = revision;
        job = CompletableFuture.supplyAsync(() -> {
            final List<List<Polyline>> routes = new ArrayList<>();
            for (final NetWork net : work) routes.add(background.route(net.edges, snapshot, tightSnapshot));
            return new JobResult(snapshotRevision, work, routes);
        }, worker);
    }

    private void spreadLanes(final RouteListener listener) {
        final IntList keys = new IntArrayList(nets.keySet());
        keys.unstableSort(IntComparators.NATURAL_COMPARATOR);
        final List<List<Polyline>> routed = new ArrayList<>();
        for (int k = 0; k < keys.size(); k++) routed.add(nets.get(keys.getInt(k)).routes);

        final List<List<Polyline>> nudged = nudger.nudge(routed, tightObstacles);
        for (int k = 0; k < keys.size(); k++) {
            final NetState net = nets.get(keys.getInt(k));
            if (nudged.get(k)
                .equals(net.drawn)) continue;

            net.setDrawn(nudged.get(k));
            listener.netChanged(new RoutedNet(net.key, net.drawn, new NetParts(net.drawn)));
        }
    }

    /**
     * Whether the routes that aren't blocked stay out of the padded nodes. A tight route has the padding of the tight
     * settings.
     *
     * @param isDrawn true for the routes after {@link LaneNudger}. The nudger moves a crowded lane into the clearance,
     *                so each drawn route has the padding of the tight settings
     */
    private boolean isClear(final List<Polyline> routes, final boolean isDrawn) {
        for (final Polyline line : routes) {
            if (line.kind == RouteKind.BLOCKED) continue;

            final boolean isTight = isDrawn || line.kind == RouteKind.TIGHT;
            final AreaIndex padded = isTight ? tightObstacles : obstacles;
            if (!padded.isRouteClear(line)) return false;
        }
        return true;
    }

    private Area padded(final Area node) {
        final Area box = new Area(node);
        box.expand(settings.clearance());
        return box;
    }

    private void sweep(final Area node) {
        final Area box = padded(node);
        if (sweptSinceSettle == null) sweptSinceSettle = box;
        else sweptSinceSettle.add(box);
    }

    /** The routes of one net, as routed and as drawn after the lanes spread. */
    private static final class NetState {

        private final int key;
        private List<EdgeEnds> edges = List.of();
        private @Nullable List<EdgeEnds> routedEdges;
        private long routedRevision = -1;
        private List<Polyline> routes = List.of();
        private List<Polyline> drawn = List.of();
        private @Nullable RouteArea bounds;

        private NetState(final int key) {
            this.key = key;
        }

        private void setRoutes(final List<Polyline> newRoutes, final long atRevision) {
            routedEdges = edges;
            routes = newRoutes;
            routedRevision = atRevision;
        }

        private void setDrawn(final List<Polyline> newDrawn) {
            drawn = newDrawn;
            bounds = null;
            for (final Polyline line : newDrawn) {
                for (int k = 0; k < line.size(); k++) {
                    if (bounds == null) bounds = new RouteArea(new Area(line.x(k), line.y(k), 0, 0));
                    else bounds.add(line.x(k), line.y(k));
                }
            }
        }
    }

    /** A {@link NetRouter} for the regular settings and one for the tight settings. Each thread has a separate pair. */
    private record RouterPair(NetRouter regular, NetRouter tight) {

        /**
         * Route {@code edges} with the regular settings. A net with a blocked edge gets the routes of the tight
         * settings when fewer edges are blocked with the tight settings.
         */
        private List<Polyline> route(final List<EdgeEnds> edges, final AreaIndex padded, final AreaIndex tightPadded) {
            final List<Polyline> routes = regular.route(edges, padded);
            final int blocked = countBlocked(routes);
            if (blocked == 0) return routes;

            final List<Polyline> tightRoutes = tight.route(edges, tightPadded);
            return countBlocked(tightRoutes) < blocked ? tightRoutes : routes;
        }

        private int countBlocked(final List<Polyline> routes) {
            int blocked = 0;
            for (final Polyline route : routes) if (route.kind == RouteKind.BLOCKED) blocked++;
            return blocked;
        }
    }

    /** A net that a background job routes. {@code edges} are the edges of the net at the snapshot. */
    private record NetWork(int key, List<EdgeEnds> edges) {}

    private record JobResult(long revision, List<NetWork> work, List<List<Polyline>> routes) {}
}
