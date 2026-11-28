package com.sbancuz.plannh.gui.route;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.junit.jupiter.api.Test;

import com.cleanroommc.modularui.widget.sizer.Area;

import it.unimi.dsi.fastutil.ints.IntArrayList;

/** Incremental routing in {@link ChartRouter} against a fresh router of the final chart. */
public final class ChartRouterTest {

    private static final RouteSettings SETTINGS = RouteSettings.DEFAULT;
    private static final long UNLIMITED = Long.MAX_VALUE / 4;
    private static final int CHARTS = 15;

    @Test
    public void movesThenSettleMatchAFreshRouter() {
        final Random random = new Random(5);
        for (int seed = 0; seed < CHARTS; seed++) {
            final SceneGenerator.Scene scene = new SceneGenerator(seed, SETTINGS).generate(30);
            final Chart chart = new Chart(scene);
            final Drawn incremental = new Drawn();
            final ChartRouter router = new ChartRouter(SETTINGS, Runnable::run);
            chart.putAll(router);
            runUntilIdle(router, incremental, UNLIMITED);

            // drag a few nodes in steps, routing after each step
            for (int drag = 0; drag < 4; drag++) {
                final int node = random.nextInt(chart.nodes.size());
                for (int step = 0; step < 5; step++) {
                    chart.move(node, random.nextInt(41) - 20, random.nextInt(41) - 20);
                    router.putNode(node, chart.nodes.get(node));
                    router.update(UNLIMITED, incremental);
                }
                router.settle();
                runUntilIdle(router, incremental, UNLIMITED);
            }

            assertEquals(drawFresh(chart, UNLIMITED), incremental.routes(), "seed " + seed);
        }
    }

    @Test
    public void backgroundJobsMatchRoutingInPlace() throws InterruptedException {
        final ExecutorService worker = Executors.newSingleThreadExecutor();
        try {
            for (int seed = 0; seed < CHARTS; seed++) {
                final Chart chart = new Chart(new SceneGenerator(seed, SETTINGS).generate(30));
                final Drawn background = new Drawn();
                final ChartRouter router = new ChartRouter(SETTINGS, worker);
                chart.putAll(router);
                runUntilIdle(router, background, 0);

                assertEquals(drawFresh(chart, UNLIMITED), background.routes(), "seed " + seed);
            }
        } finally {
            worker.shutdownNow();
        }
    }

    @Test
    public void aStaleJobResultDoesNotReplaceANewerRoute() {
        final Chart chart = new Chart(new SceneGenerator(2, SETTINGS).generate(30));
        final Queue<Runnable> queued = new ArrayDeque<>();
        final Drawn drawn = new Drawn();
        final ChartRouter router = new ChartRouter(SETTINGS, queued::add);
        chart.putAll(router);

        // the job starts on the first chart, then every node moves and the nets are routed in place
        router.update(0, drawn);
        assertEquals(1, queued.size());
        for (int node = 0; node < chart.nodes.size(); node++) {
            chart.move(node, 7, 3);
            router.putNode(node, chart.nodes.get(node));
        }
        router.update(UNLIMITED, drawn);
        queued.remove()
            .run();
        runUntilIdle(router, drawn, UNLIMITED);

        assertEquals(drawFresh(chart, UNLIMITED), drawn.routes());
    }

    @Test
    public void removingTheLastEdgeOfANetRemovesTheNet() {
        final Chart chart = new Chart(new SceneGenerator(4, SETTINGS).generate(20));
        final Drawn drawn = new Drawn();
        final ChartRouter router = new ChartRouter(SETTINGS, Runnable::run);
        chart.putAll(router);
        runUntilIdle(router, drawn, UNLIMITED);

        final RoutedNet net = drawn.nets.values()
            .iterator()
            .next();
        for (final Polyline route : net.routes()) router.removeEdge(route.edge.id());
        runUntilIdle(router, drawn, UNLIMITED);

        assertFalse(drawn.nets.containsKey(net.key()));
        assertTrue(drawn.removed.contains(net.key()));
    }

    @Test
    public void aGapNarrowerThanTheCorridorGetsATightRoute() {
        final int gap = 16;
        final ChartRouter router = new ChartRouter(SETTINGS, Runnable::run);
        router.putNode(0, new Area(0, 0, 100, 80));
        router.putNode(1, new Area(100 + gap, 0, 100, 80));
        router.putEdge(new EdgeSpec(0, new Anchor(0, 100, 40), new Anchor(1, 0, 40)));
        final Drawn drawn = new Drawn();
        runUntilIdle(router, drawn, UNLIMITED);

        final Polyline route = drawn.routes()
            .get(0)
            .get(0);
        assertEquals(RouteKind.TIGHT, route.kind);
        assertEquals(IntArrayList.of(100, 40, 100 + gap, 40), route.coordinates());
    }

    @Test
    public void theArrowsOfAMovedNodeEndOnTheNewTerminalsAfterOneUpdate() {
        final Random random = new Random(11);
        for (int seed = 0; seed < CHARTS; seed++) {
            final Chart chart = new Chart(new SceneGenerator(seed, SETTINGS).generate(30));
            final Queue<Runnable> queued = new ArrayDeque<>();
            final Drawn drawn = new Drawn();
            final ChartRouter router = new ChartRouter(SETTINGS, queued::add);
            chart.putAll(router);
            do {
                router.update(UNLIMITED, drawn);
                while (!queued.isEmpty()) queued.remove()
                    .run();
            } while (router.isBusy());

            // one update with no budget, and the job of that update doesn't run
            final int node = random.nextInt(chart.nodes.size());
            chart.move(node, random.nextInt(81) - 40, random.nextInt(81) - 40);
            router.putNode(node, chart.nodes.get(node));
            router.update(0, drawn);

            for (final EdgeSpec edge : chart.edges) {
                final Anchor source = edge.source();
                final Anchor target = edge.target();
                if (!(source.node() == node || target.node() == node)) continue;

                final Polyline line = lineOf(drawn, edge.id());
                final Area sourceNode = chart.nodes.get(source.node());
                final Area targetNode = chart.nodes.get(target.node());
                final int last = line.size() - 1;
                final String context = "seed " + seed + " edge " + edge.id() + " " + line;
                assertEquals(sourceNode.x() + source.dx(), line.x(0), context);
                assertEquals(sourceNode.y() + source.dy(), line.y(0), context);
                assertEquals(targetNode.x() + target.dx(), line.x(last), context);
                assertEquals(targetNode.y() + target.dy(), line.y(last), context);
            }
        }
    }

    private Polyline lineOf(final Drawn drawn, final int edgeId) {
        for (final RoutedNet net : drawn.nets.values()) {
            for (final Polyline route : net.routes()) if (route.edge.id() == edgeId) return route;
        }
        throw new AssertionError("edge " + edgeId + " has no route");
    }

    @Test
    public void aSingleEdgeGetsTheRouteOfTheSameEdgeAloneInTheChart() {
        for (int seed = 0; seed < CHARTS; seed++) {
            final Chart chart = new Chart(new SceneGenerator(seed, SETTINGS).generate(20));
            final ChartRouter router = new ChartRouter(SETTINGS, Runnable::run);
            for (int node = 0; node < chart.nodes.size(); node++) router.putNode(node, chart.nodes.get(node));
            runUntilIdle(router, new Drawn(), UNLIMITED);

            // the first edge of the scene, alone in the chart
            final EdgeSpec edge = chart.edges.get(0);
            final Polyline single = router.routeSingleEdge(edge);
            router.putEdge(edge);
            final Drawn drawn = new Drawn();
            runUntilIdle(router, drawn, UNLIMITED);
            assertEquals(
                drawn.routes()
                    .get(edge.id())
                    .get(0),
                single,
                "seed " + seed);
        }
    }

    @Test
    public void aSingleEdgeOfAMissingNodeHasNoRoute() {
        final ChartRouter router = new ChartRouter(SETTINGS, Runnable::run);
        router.putNode(0, new Area(0, 0, 100, 80));
        runUntilIdle(router, new Drawn(), UNLIMITED);

        assertNull(router.routeSingleEdge(new EdgeSpec(0, new Anchor(0, 100, 40), new Anchor(1, 0, 40))));
    }

    private Map<Integer, List<Polyline>> drawFresh(final Chart chart, final long budget) {
        final Drawn fresh = new Drawn();
        final ChartRouter router = new ChartRouter(SETTINGS, Runnable::run);
        chart.putAll(router);
        runUntilIdle(router, fresh, budget);
        return fresh.routes();
    }

    private void runUntilIdle(final ChartRouter router, final Drawn drawn, final long budget) {
        final long giveUp = System.nanoTime() + 30_000_000_000L;
        do {
            router.update(budget, drawn);
            Thread.onSpinWait();
        } while (router.isBusy() && System.nanoTime() < giveUp);
        assertFalse(router.isBusy(), "the router didn't finish");
    }

    /** The nodes and edges of a generated scene, as anchors relative to the nodes. */
    private static final class Chart {

        private final List<Area> nodes;
        private final List<EdgeSpec> edges;

        private Chart(final SceneGenerator.Scene scene) {
            nodes = scene.nodes()
                .stream()
                .map(Area::new)
                .toList();
            edges = scene.edges()
                .stream()
                .map(edge -> new EdgeSpec(edge.id(), anchorOf(edge.source()), anchorOf(edge.target())))
                .toList();
        }

        private Anchor anchorOf(final Terminal terminal) {
            final Area node = nodes.get(terminal.obstacle());
            return new Anchor(terminal.obstacle(), terminal.x() - node.x(), terminal.y() - node.y());
        }

        private void putAll(final ChartRouter router) {
            for (int node = 0; node < nodes.size(); node++) router.putNode(node, nodes.get(node));
            for (final EdgeSpec edge : edges) router.putEdge(edge);
        }

        private void move(final int node, final int dx, final int dy) {
            final Area area = nodes.get(node);
            area.x(area.x() + dx);
            area.y(area.y() + dy);
        }
    }

    /** The latest {@link RoutedNet} of each key from {@link RouteListener#netChanged}. */
    private static final class Drawn implements RouteListener {

        private final Map<Integer, RoutedNet> nets = new HashMap<>();
        private final Set<Integer> removed = new HashSet<>();

        @Override
        public void netChanged(final RoutedNet net) {
            nets.put(net.key(), net);
        }

        @Override
        public void netRemoved(final int key) {
            nets.remove(key);
            removed.add(key);
        }

        private Map<Integer, List<Polyline>> routes() {
            final Map<Integer, List<Polyline>> routes = new HashMap<>();
            for (final RoutedNet net : nets.values()) routes.put(net.key(), net.routes());
            return routes;
        }
    }
}
