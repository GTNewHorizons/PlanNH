package com.sbancuz.plannh.gui.route;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.cleanroommc.modularui.widget.sizer.Area;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntList;

/** Lanes from {@link LaneNudger} on generated charts and on boundary cases. */
public final class LaneNudgerTest {

    private static final RouteSettings SETTINGS = RouteSettings.DEFAULT;
    private static final RouteChecks CHECKS = new RouteChecks(SETTINGS);
    private static final int CHARTS = 40;
    /** Two nodes far apart. The routes of the tests turn down between the nodes. */
    private static final List<Area> NODES_APART = List.of(new Area(0, 0, 100, 200), new Area(500, 300, 100, 200));

    @Test
    public void nudgedRoutesStayPinnedAndClear() {
        for (int seed = 0; seed < CHARTS; seed++) {
            final SceneGenerator.Scene scene = new SceneGenerator(seed, SETTINGS).generate(30);
            final List<List<Polyline>> nudged = new LaneNudger(SETTINGS)
                .nudge(scene.routeNets(SETTINGS), scene.padded());
            for (final List<Polyline> net : nudged) {
                for (final Polyline route : net) {
                    if (route.kind == RouteKind.BLOCKED) continue;
                    CHECKS.assertRouteIsClear(scene.padded(), route, "seed " + seed);
                }
            }
        }
    }

    @Test
    public void nudgingSeparatesOverlappingNets() {
        double before = 0;
        double after = 0;
        for (int seed = 0; seed < CHARTS; seed++) {
            final SceneGenerator.Scene scene = new SceneGenerator(seed, SETTINGS).generate(30);
            final List<List<Polyline>> routed = scene.routeNets(SETTINGS);
            before += CHECKS.overlapBetweenNets(clearLinesOf(routed));
            after += CHECKS.overlapBetweenNets(clearLinesOf(new LaneNudger(SETTINGS).nudge(routed, scene.padded())));
        }

        assertTrue(before > 0, "the charts have no overlap to separate");
        assertTrue(after * 10 < before, "overlap went from " + before + " to " + after);
    }

    @Test
    public void twoNetsOnOneLineGetLanesOneSpacingApart() {
        // two edges whose routes both turn down at x = 207. The turn is far from both nodes
        final AreaIndex padded = new AreaIndex(NODES_APART, SETTINGS.clearance());
        final List<List<Polyline>> nets = List.of(List.of(zigzag(0, 40, 340)), List.of(zigzag(1, 80, 380)));

        final List<List<Polyline>> nudged = new LaneNudger(SETTINGS).nudge(nets, padded);
        final Polyline first = nudged.get(0)
            .get(0);
        final Polyline second = nudged.get(1)
            .get(0);
        assertEquals(SETTINGS.laneSpacing(), Math.abs(first.x(2) - second.x(2)));
    }

    @Test
    public void aSingleNetStaysWhereTheRouterPutIt() {
        final AreaIndex padded = new AreaIndex(NODES_APART, SETTINGS.clearance());
        final Polyline line = zigzag(0, 40, 340);
        final List<List<Polyline>> nudged = new LaneNudger(SETTINGS).nudge(List.of(List.of(line)), padded);

        final Polyline nudgedLine = nudged.get(0)
            .get(0);
        assertEquals(line, nudgedLine);
    }

    private List<List<Polyline>> clearLinesOf(final List<List<Polyline>> routes) {
        final List<List<Polyline>> lines = new ArrayList<>();
        for (final List<Polyline> net : routes) {
            final List<Polyline> netLines = new ArrayList<>();
            for (final Polyline route : net) if (route.kind != RouteKind.BLOCKED) netLines.add(route);
            lines.add(netLines);
        }
        return lines;
    }

    /**
     * A route east from the east side of the left node at {@code fromY} to x = 207, then down to {@code toY}, then east
     * to the west side of the right node.
     */
    private Polyline zigzag(final int edgeId, final int fromY, final int toY) {
        final int fromX = 100;
        final int turnX = 207;
        final int toX = 500;
        final Terminal source = new Terminal(fromX, fromY, Terminal.Side.OUTPUT, 0);
        final Terminal target = new Terminal(toX, toY, Terminal.Side.INPUT, 1);
        final IntList points = IntArrayList.of(fromX, fromY, turnX, fromY, turnX, toY, toX, toY);
        return new Polyline(new EdgeEnds(edgeId, source, target), RouteKind.CLEAR, points);
    }
}
