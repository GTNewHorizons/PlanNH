package com.sbancuz.plannh.gui.route;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

import javax.annotation.Nullable;

import com.cleanroommc.modularui.widget.sizer.Area;

import it.unimi.dsi.fastutil.ints.Int2IntMap;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.IntArrayFIFOQueue;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntList;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.ints.IntSet;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;

/**
 * Routes the edges that share terminals as one tree, so a fan-out or a fan-in draws as one trunk with branches. A net
 * of one edge gets a route from {@link ShapeRouter} when a shape is clear. The tree of another net starts at the
 * busiest output terminal. Grid searches in windows of growing size add the other terminals nearest first. Call an
 * instance from one thread.
 */
public final class NetRouter {

    /** How far the widest search window reaches past the stub ends of a net. */
    public static final int MAX_WINDOW_MARGIN = 480;

    private static final int[] WINDOW_MARGINS = { 48, 160, MAX_WINDOW_MARGIN };

    private static final Comparator<Terminal> TERMINAL_ORDER = Comparator.comparingInt(Terminal::x)
        .thenComparingInt(Terminal::y)
        .thenComparing(Terminal::side);

    private final RouteSettings settings;
    private final RouteKind kind;
    private final ShapeRouter shapes;
    private final SparseGrid grid;
    private final GridSearch search;

    /** @param kind the kind of the routes of {@link #route}. An edge without a route gets a {@code BLOCKED} route */
    public NetRouter(final RouteSettings settings, final RouteKind kind) {
        this.settings = settings;
        this.kind = kind;
        this.shapes = new ShapeRouter(settings, kind);
        this.grid = new SparseGrid(settings.hugPenalty());
        this.search = new GridSearch(settings.turnPenalty());
    }

    /** @return one route per edge. The routes are in the order of {@code net} */
    public List<Polyline> route(final List<EdgeEnds> net, final AreaIndex obstacles) {
        if (net.size() == 1) {
            final Polyline shape = shapes.route(net.get(0), obstacles);
            if (shape != null) return List.of(shape);
        }

        final List<Terminal> terminals = collectTerminals(net);
        final IntList stubEnds = new IntArrayList();
        final Terminal first = terminals.get(0);
        final Area stubBounds = new Area(first.stubX(settings), first.y(), 0, 0);
        for (final Terminal terminal : terminals) {
            stubEnds.add(terminal.stubX(settings));
            stubEnds.add(terminal.y());
            stubBounds.add(terminal.stubX(settings), terminal.y());
        }

        // search windows around the stub ends, wider after each failure. A wider window has a larger grid, so `route()`
        // stops at the first grid that is too large
        List<Polyline> routes = blockedRoutes(net);
        for (final int margin : WINDOW_MARGINS) {
            final Area frame = new Area(stubBounds);
            frame.expand(margin);
            if (!grid.build(frame, obstacles, stubEnds)) break;

            final Tree tree = growTree(net, terminals);
            routes = tree.routeEdges(net);
            if (tree.failed.isEmpty()) break;
        }
        return routes;
    }

    private List<Terminal> collectTerminals(final List<EdgeEnds> net) {
        final Set<Terminal> unique = new ObjectOpenHashSet<>();
        for (final EdgeEnds edge : net) {
            unique.add(edge.source());
            unique.add(edge.target());
        }

        // a fixed order, so the tree doesn't depend on the order of the edges
        final List<Terminal> terminals = new ArrayList<>(unique);
        terminals.sort(TERMINAL_ORDER);
        return terminals;
    }

    private List<Polyline> blockedRoutes(final List<EdgeEnds> net) {
        final List<Polyline> routes = new ArrayList<>();
        for (final EdgeEnds edge : net) routes.add(throughNodes(edge));
        return routes;
    }

    /**
     * A zigzag from stub to stub through the nodes, or a loop below both stubs when the target stub is west of the
     * source stub. An edge without a route gets this path.
     */
    private Polyline throughNodes(final EdgeEnds edge) {
        final Terminal source = edge.source();
        final Terminal target = edge.target();
        final int ax = source.stubX(settings);
        final int bx = target.stubX(settings);
        final IntList points = IntArrayList.of(source.x(), source.y(), ax, source.y());

        // the middle of a zigzag to a western stub is west of the source terminal. The first segment of a loop below
        // the stubs is east of the source terminal
        if (bx >= ax) {
            final int middle = ax + (bx - ax) / 2;
            points.addAll(IntArrayList.of(middle, source.y(), middle, target.y()));
        } else {
            final int loopY = Math.max(source.y(), target.y()) + settings.effectiveStub();
            points.addAll(IntArrayList.of(ax, loopY, bx, loopY));
        }
        points.addAll(IntArrayList.of(bx, target.y(), target.x(), target.y()));
        return new Polyline(edge, RouteKind.BLOCKED, points);
    }

    private Tree growTree(final List<EdgeEnds> net, final List<Terminal> terminals) {
        final Object2IntMap<Terminal> degree = new Object2IntOpenHashMap<>();
        for (final EdgeEnds edge : net) {
            degree.mergeInt(edge.source(), 1, Integer::sum);
            degree.mergeInt(edge.target(), 1, Integer::sum);
        }

        // the root is the busiest output. Ties go to the first terminal in TERMINAL_ORDER
        Terminal root = null;
        for (final Terminal terminal : terminals) {
            if (terminal.side() != Terminal.Side.OUTPUT) continue;
            if (root == null || degree.getInt(terminal) > degree.getInt(root)) root = terminal;
        }
        final Terminal start = root;
        final List<Terminal> rest = new ArrayList<>(terminals);
        rest.remove(start);
        final Comparator<Terminal> nearestFirst = Comparator.comparingInt(
            (final Terminal terminal) -> Math.abs(terminal.x() - start.x()) + Math.abs(terminal.y() - start.y()));
        rest.sort(nearestFirst.thenComparing(TERMINAL_ORDER));

        final Tree tree = new Tree();
        final int rootVertex = stubVertex(start);
        tree.adjacency.put(rootVertex, new IntArrayList());
        tree.outputStubs.add(rootVertex);
        for (final Terminal terminal : rest) tree.join(terminal);
        return tree;
    }

    private int stubVertex(final Terminal terminal) {
        return grid.vertexAt(terminal.stubX(settings), terminal.y());
    }

    /** The tree of one net on the current {@link #grid}. */
    private final class Tree {

        private final Int2ObjectMap<IntList> adjacency = new Int2ObjectLinkedOpenHashMap<>();
        private final IntSet outputStubs = new IntOpenHashSet();
        private final IntSet inputStubs = new IntOpenHashSet();
        private final Set<Terminal> failed = new ObjectOpenHashSet<>();

        private void join(final Terminal terminal) {
            final int goal = stubVertex(terminal);
            final IntSet stubs = terminal.side() == Terminal.Side.INPUT ? inputStubs : outputStubs;
            if (adjacency.containsKey(goal)) {
                stubs.add(goal);
                return;
            }

            // a branch leaves an output stub heading east, and never leaves from an input stub
            final IntList seeds = new IntArrayList();
            for (final int vertex : adjacency.keySet()) {
                // an output stub and the input stub of a facing terminal can end on one vertex
                if (outputStubs.contains(vertex)) {
                    seeds.add(vertex * GridSearch.HEADINGS + Direction.EAST.ordinal());
                    continue;
                }
                if (inputStubs.contains(vertex)) continue;
                for (int heading = 0; heading < GridSearch.HEADINGS; heading++) {
                    seeds.add(vertex * GridSearch.HEADINGS + heading);
                }
            }

            final IntList path = search.search(grid, seeds, goal, terminal.side().arrival);
            if (path == null) {
                failed.add(terminal);
                return;
            }
            for (int k = 0; k + 1 < path.size(); k++) link(path.getInt(k), path.getInt(k + 1));
            stubs.add(goal);
        }

        private void link(final int from, final int to) {
            adjacency.computeIfAbsent(from, vertex -> new IntArrayList())
                .add(to);
            adjacency.computeIfAbsent(to, vertex -> new IntArrayList())
                .add(from);
        }

        private List<Polyline> routeEdges(final List<EdgeEnds> net) {
            final List<Polyline> routes = new ArrayList<>();
            for (final EdgeEnds edge : net) {
                final Terminal source = edge.source();
                final Terminal target = edge.target();
                final boolean isJoined = !(failed.contains(source) || failed.contains(target));
                final IntList path = isJoined ? pathBetween(stubVertex(source), stubVertex(target)) : null;
                if (path == null) {
                    routes.add(throughNodes(edge));
                    continue;
                }

                final IntList points = IntArrayList.of(source.x(), source.y());
                for (int k = 0; k < path.size(); k++) {
                    final int vertex = path.getInt(k);
                    points.add(grid.columnX(vertex % grid.columnCount()));
                    points.add(grid.rowY(vertex / grid.columnCount()));
                }
                points.add(target.x());
                points.add(target.y());
                routes.add(new Polyline(edge, kind, points));
            }
            return routes;
        }

        /** @return the vertices from {@code from} to {@code to} through the tree, or null when they aren't joined */
        private @Nullable IntList pathBetween(final int from, final int to) {
            if (!(adjacency.containsKey(from) && adjacency.containsKey(to))) return null;

            // breadth-first from `from`. The tree can have a cycle where a branch crossed an output stub
            final Int2IntMap parent = new Int2IntOpenHashMap();
            parent.put(from, -1);
            final IntArrayFIFOQueue queue = new IntArrayFIFOQueue();
            queue.enqueue(from);
            while (!queue.isEmpty() && !parent.containsKey(to)) {
                final int vertex = queue.dequeueInt();
                final IntList neighbours = adjacency.get(vertex);
                for (int k = 0; k < neighbours.size(); k++) {
                    final int next = neighbours.getInt(k);
                    if (parent.containsKey(next)) continue;
                    parent.put(next, vertex);
                    queue.enqueue(next);
                }
            }
            if (!parent.containsKey(to)) return null;

            final IntList path = new IntArrayList();
            for (int vertex = to; vertex != -1; vertex = parent.get(vertex)) path.add(vertex);
            Collections.reverse(path);
            return path;
        }
    }
}
