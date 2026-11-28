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
    public void nudgedRoutesStayPinnedAndOutOfTheTightPadding() {
        for (int seed = 0; seed < CHARTS; seed++) {
            final SceneGenerator.Scene scene = new SceneGenerator(seed, SETTINGS).generate(30);
            final List<List<Polyline>> nudged = new LaneNudger(SETTINGS)
                .nudge(scene.routeNets(SETTINGS), scene.tightPadded());
            for (final List<Polyline> net : nudged) {
                for (final Polyline route : net) {
                    if (route.kind == RouteKind.BLOCKED) continue;
                    CHECKS.assertRouteIsClear(scene.tightPadded(), route, "seed " + seed);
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
            final List<List<Polyline>> nudged = new LaneNudger(SETTINGS).nudge(routed, scene.tightPadded());
            before += CHECKS.overlapBetweenNets(clearLinesOf(routed));
            after += CHECKS.overlapBetweenNets(clearLinesOf(nudged));
        }

        assertTrue(before > 0, "the charts have no overlap to separate");
        assertTrue(after * 40 < before, "overlap went from " + before + " to " + after);
    }

    @Test
    public void twoNetsOnOneLineGetLanesOneSpacingApart() {
        // two edges whose routes both turn down at x = 207. The turn is far from both nodes
        final AreaIndex padded = new AreaIndex(
            NODES_APART,
            SETTINGS.tightened()
                .clearance());
        final Polyline upper = new Polyline(0, RouteKind.CLEAR, zigzag(100, 40, 207, 340, 500));
        final Polyline lower = new Polyline(1, RouteKind.CLEAR, zigzag(100, 80, 207, 380, 500));

        final List<List<Polyline>> nets = List.of(List.of(upper), List.of(lower));
        final List<List<Polyline>> nudged = new LaneNudger(SETTINGS).nudge(nets, padded);
        final Polyline first = nudged.get(0)
            .get(0);
        final Polyline second = nudged.get(1)
            .get(0);
        assertEquals(SETTINGS.laneSpacing(), Math.abs(first.x(2) - second.x(2)));
    }

    @Test
    public void tightRoutesOnOneLineGetLanesToo() {
        final AreaIndex padded = new AreaIndex(
            NODES_APART,
            SETTINGS.tightened()
                .clearance());
        final Polyline upper = new Polyline(0, RouteKind.TIGHT, zigzag(100, 40, 207, 340, 500));
        final Polyline lower = new Polyline(1, RouteKind.TIGHT, zigzag(100, 80, 207, 380, 500));

        final List<List<Polyline>> nets = List.of(List.of(upper), List.of(lower));
        final List<List<Polyline>> nudged = new LaneNudger(SETTINGS).nudge(nets, padded);
        final Polyline first = nudged.get(0)
            .get(0);
        final Polyline second = nudged.get(1)
            .get(0);
        assertEquals(SETTINGS.laneSpacing(), Math.abs(first.x(2) - second.x(2)));
    }

    @Test
    public void crowdedLanesMoveIntoTheClearanceBeforeTheSpacingShrinks() {
        // four nets turn down on one line in a gap that fits three lanes outside the clearance and four inside
        final int gap = 40;
        final List<Area> nodes = List.of(new Area(0, 0, 100, 300), new Area(100 + gap, 0, 100, 300));
        final AreaIndex padded = new AreaIndex(
            nodes,
            SETTINGS.tightened()
                .clearance());
        final List<List<Polyline>> nets = new ArrayList<>();
        for (int net = 0; net < 4; net++) {
            final IntList points = zigzag(100, 40 + net * 10, 100 + gap / 2, 200 + net * 10, 100 + gap);
            nets.add(List.of(new Polyline(net, RouteKind.CLEAR, points)));
        }

        final List<List<Polyline>> nudged = new LaneNudger(SETTINGS).nudge(nets, padded);
        final List<Integer> lanes = new ArrayList<>();
        for (final List<Polyline> net : nudged) {
            final Polyline line = net.get(0);
            lanes.add(line.x(2));
        }
        lanes.sort(null);
        for (int k = 1; k < lanes.size(); k++) {
            assertTrue(lanes.get(k) - lanes.get(k - 1) >= SETTINGS.laneSpacing(), "lanes " + lanes);
        }
    }

    @Test
    public void aSingleNetStaysWhereTheRouterPutIt() {
        final AreaIndex padded = new AreaIndex(
            NODES_APART,
            SETTINGS.tightened()
                .clearance());
        final Polyline line = new Polyline(0, RouteKind.CLEAR, zigzag(100, 40, 207, 340, 500));
        final List<List<Polyline>> nudged = new LaneNudger(SETTINGS).nudge(List.of(List.of(line)), padded);

        final Polyline nudgedLine = nudged.get(0)
            .get(0);
        assertEquals(line, nudgedLine);
    }

    @Test
    public void lanesOnSeparateLinesStayWhereTheRouterPutThem() {
        // two zigzags turn down on lines 90 apart. Both lines are in the gap between the nodes, and the zigzags don't
        // cross
        final AreaIndex padded = new AreaIndex(
            NODES_APART,
            SETTINGS.tightened()
                .clearance());
        final Polyline near = new Polyline(0, RouteKind.CLEAR, zigzag(100, 80, 200, 380, 500));
        final Polyline far = new Polyline(1, RouteKind.CLEAR, zigzag(100, 40, 290, 340, 500));
        final List<List<Polyline>> nets = List.of(List.of(near), List.of(far));
        final List<List<Polyline>> nudged = new LaneNudger(SETTINGS).nudge(nets, padded);

        final Polyline nudgedNear = nudged.get(0)
            .get(0);
        final Polyline nudgedFar = nudged.get(1)
            .get(0);
        assertEquals(near, nudgedNear);
        assertEquals(far, nudgedFar);
    }

    @Test
    public void aLaneDoesNotMovePastTheStubOfAPin() {
        // the middle segment of `loop` is over the source stub of `stub`, and turns down at both ends. A lane above the
        // stub crosses the stub fewer times
        final IntList stubPoints = IntArrayList.of(100, 300, 200, 300, 200, 400, 300, 400);
        final IntList loopPoints = IntArrayList.of(0, 500, 120, 500, 120, 218, 150, 218, 150, 500, 300, 500);
        final Polyline stub = new Polyline(0, RouteKind.CLEAR, stubPoints);
        final Polyline loop = new Polyline(1, RouteKind.CLEAR, loopPoints);
        final List<List<Polyline>> nets = List.of(List.of(stub), List.of(loop));
        final List<List<Polyline>> nudged = new LaneNudger(SETTINGS).nudge(
            nets,
            new AreaIndex(
                List.of(),
                SETTINGS.tightened()
                    .clearance()));

        final Polyline middle = nudged.get(1)
            .get(0);
        assertTrue(middle.y(2) < stub.y(0), "the middle segment moved from y 218 to y " + middle.y(2));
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

    /** @return the points of a route that turns down from {@code fromY} to {@code toY} at {@code turnX} */
    private IntList zigzag(final int fromX, final int fromY, final int turnX, final int toY, final int toX) {
        return IntArrayList.of(fromX, fromY, turnX, fromY, turnX, toY, toX, toY);
    }
}
