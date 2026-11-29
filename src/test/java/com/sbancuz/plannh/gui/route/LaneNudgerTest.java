package com.sbancuz.plannh.gui.route;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

/** Lanes from {@link LaneNudger} on generated charts. */
public final class LaneNudgerTest {

    private static final RouteSettings SETTINGS = RouteSettings.DEFAULT;
    private static final RouteChecks CHECKS = new RouteChecks(SETTINGS);
    private static final int CHARTS = 40;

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

    private List<List<Polyline>> clearLinesOf(final List<List<Polyline>> routes) {
        final List<List<Polyline>> lines = new ArrayList<>();
        for (final List<Polyline> net : routes) {
            final List<Polyline> netLines = new ArrayList<>();
            for (final Polyline route : net) if (route.kind != RouteKind.BLOCKED) netLines.add(route);
            lines.add(netLines);
        }
        return lines;
    }

}
