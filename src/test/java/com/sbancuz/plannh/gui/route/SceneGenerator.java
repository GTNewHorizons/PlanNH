package com.sbancuz.plannh.gui.route;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import com.cleanroommc.modularui.widget.sizer.Area;

/**
 * Layered charts for the routing tests: columns of nodes with terminals on their sides, edges to the next two columns,
 * fan-outs, fan-ins, and a few edges back to an earlier column. Two generators with one seed generate the same chart.
 */
public final class SceneGenerator {

    private static final int COLUMN_WIDTH = 240;
    private static final int TERMINAL_SPACING = 18;

    private final Random random;
    private final RouteSettings settings;

    public SceneGenerator(final long seed, final RouteSettings settings) {
        this.random = new Random(seed);
        this.settings = settings;
    }

    public Scene generate(final int nodeCount) {
        final List<Area> nodes = new ArrayList<>();
        final List<List<Terminal>> outputs = new ArrayList<>();
        final List<List<Terminal>> inputs = new ArrayList<>();
        final List<Integer> columns = new ArrayList<>();

        // columns of nodes with random gaps
        final int columnCount = Math.max(2, (int) Math.sqrt(nodeCount));
        final int[] columnBottom = new int[columnCount];
        for (int id = 0; id < nodeCount; id++) {
            final int column = id % columnCount;
            final int terminalCount = 1 + random.nextInt(3);
            final int height = 30 + terminalCount * TERMINAL_SPACING + random.nextInt(30);
            final Area node = new Area(
                column * COLUMN_WIDTH + random.nextInt(40),
                columnBottom[column] + 30 + random.nextInt(60),
                100 + random.nextInt(40),
                height);
            columnBottom[column] = node.ey();
            nodes.add(node);
            columns.add(column);
            outputs.add(terminalsOf(node, id, Terminal.Side.OUTPUT, terminalCount));
            inputs.add(terminalsOf(node, id, Terminal.Side.INPUT, 1 + random.nextInt(3)));
        }

        // forward edges and a few backward edges. Some edges share a terminal for fan-out or fan-in
        final List<EdgeEnds> edges = new ArrayList<>();
        for (int from = 0; from < nodeCount; from++) {
            for (final Terminal source : outputs.get(from)) {
                final int fanOut = random.nextDouble() < 0.2 ? 2 + random.nextInt(2) : 1;
                for (int branch = 0; branch < fanOut; branch++) {
                    final int to = pickTarget(columns, from, columnCount);
                    if (to < 0) continue;
                    final List<Terminal> targets = inputs.get(to);
                    edges.add(new EdgeEnds(edges.size(), source, targets.get(random.nextInt(targets.size()))));
                }
            }
        }

        final AreaIndex padded = new AreaIndex(nodes, settings.clearance());
        return new Scene(
            nodes,
            padded,
            new AreaIndex(
                nodes,
                settings.tightened()
                    .clearance()),
            edges);
    }

    private List<Terminal> terminalsOf(final Area node, final int id, final Terminal.Side side, final int count) {
        final List<Terminal> terminals = new ArrayList<>();
        final int x = side == Terminal.Side.OUTPUT ? node.ex() : node.x();
        for (int k = 0; k < count; k++) terminals.add(new Terminal(x, node.y() + 20 + k * TERMINAL_SPACING, side, id));
        return terminals;
    }

    /**
     * @return a node one or two columns east, or rarely one column west, or -1 when that column is empty or off the
     *         chart
     */
    private int pickTarget(final List<Integer> columns, final int from, final int columnCount) {
        final int step = random.nextDouble() < 0.08 ? -1 : 1 + random.nextInt(2);
        final int column = columns.get(from) + step;
        if (column < 0 || column >= columnCount) return -1;

        final List<Integer> candidates = new ArrayList<>();
        for (int id = 0; id < columns.size(); id++) if (columns.get(id) == column) candidates.add(id);
        return candidates.isEmpty() ? -1 : candidates.get(random.nextInt(candidates.size()));
    }

    /**
     * A chart to route. The padded areas are the nodes grown by {@link RouteSettings#clearance}, and the tight areas by
     * the clearance of {@link RouteSettings#tightened}.
     */
    public record Scene(List<Area> nodes, AreaIndex padded, AreaIndex tightPadded, List<EdgeEnds> edges) {

        /** @return the routes of each net of {@link NetPartition}, routed against {@link #padded} */
        public List<List<Polyline>> routeNets(final RouteSettings settings) {
            final NetRouter router = new NetRouter(settings, RouteKind.CLEAR);
            final List<List<Polyline>> routes = new ArrayList<>();
            for (final List<EdgeEnds> net : new NetPartition(edges).nets()) routes.add(router.route(net, padded));
            return routes;
        }
    }
}
