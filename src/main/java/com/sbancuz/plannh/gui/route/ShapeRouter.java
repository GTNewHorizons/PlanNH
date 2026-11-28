package com.sbancuz.plannh.gui.route;

import javax.annotation.Nullable;

import com.cleanroommc.modularui.widget.sizer.Area;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntList;

/**
 * Straight, zigzag and U-turn routes for a single edge, tried before a grid search. `route()` doesn't build a grid, so
 * a drag of a node with simple edges skips the search.
 */
public final class ShapeRouter {

    private final RouteSettings settings;
    private final RouteKind kind;

    /** @param kind the kind of each route that {@link #route} returns */
    public ShapeRouter(final RouteSettings settings, final RouteKind kind) {
        this.settings = settings;
        this.kind = kind;
    }

    /** @return the cheapest clear shape from terminal to terminal, or null when each shape crosses a node */
    public @Nullable Polyline route(final EdgeEnds edge, final AreaIndex obstacles) {
        final Terminal source = edge.source();
        final Terminal target = edge.target();
        final int ax = source.stubX(settings);
        final int ay = source.y();
        final int bx = target.stubX(settings);
        final int by = target.y();

        // forward edges: a straight run, or a zigzag at the middle or at either stub
        IntList best = null;
        double bestCost = Double.POSITIVE_INFINITY;
        if (bx >= ax) {
            if (ay == by) {
                final IntList straight = IntArrayList.of(ax, ay, bx, by);
                bestCost = costOf(straight, obstacles);
                best = straight;
            }
            for (final int x : new int[] { ax + (bx - ax) / 2, ax, bx }) {
                final IntList zigzag = IntArrayList.of(ax, ay, x, ay, x, by, bx, by);
                final double cost = costOf(zigzag, obstacles);
                if (cost < bestCost) {
                    bestCost = cost;
                    best = zigzag;
                }
            }
        }

        // any edge: a U-turn above or below both nodes
        final Area sourceNode = obstacles.get(source.obstacle());
        final Area targetNode = obstacles.get(target.obstacle());
        for (final int y : new int[] { Math.min(sourceNode.y(), targetNode.y()),
            Math.max(sourceNode.ey(), targetNode.ey()) }) {
            final IntList turn = IntArrayList.of(ax, ay, ax, y, bx, y, bx, by);
            final double cost = costOf(turn, obstacles);
            if (cost < bestCost) {
                bestCost = cost;
                best = turn;
            }
        }
        if (best == null || bestCost == Double.POSITIVE_INFINITY) return null;

        final IntList points = IntArrayList.of(source.x(), source.y());
        points.addAll(best);
        points.add(target.x());
        points.add(target.y());
        return new Polyline(edge, kind, points);
    }

    /**
     * Length plus one turn penalty per quarter turn, or infinity when a segment crosses a node. The route leaves the
     * source stub heading east and arrives at the target stub with {@link Terminal.Side#arrival}.
     */
    private double costOf(final IntList stubToStub, final AreaIndex obstacles) {
        double cost = 0;
        Direction heading = Terminal.Side.OUTPUT.stub;
        for (int k = 0; k + 3 < stubToStub.size(); k += 2) {
            final int ax = stubToStub.getInt(k);
            final int ay = stubToStub.getInt(k + 1);
            final int bx = stubToStub.getInt(k + 2);
            final int by = stubToStub.getInt(k + 3);
            if (ax == bx && ay == by) continue;
            if (!obstacles.isSegmentClear(ax, ay, bx, by)) return Double.POSITIVE_INFINITY;

            final Direction next = Direction.findHeading(bx - ax, by - ay);
            cost += Math.abs(bx - ax) + Math.abs(by - ay) + heading.quarterTurnsTo(next) * settings.turnPenalty();
            heading = next;
        }
        return cost + heading.quarterTurnsTo(Terminal.Side.INPUT.arrival) * settings.turnPenalty();
    }
}
