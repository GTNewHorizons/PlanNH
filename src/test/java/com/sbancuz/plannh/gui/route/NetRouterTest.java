package com.sbancuz.plannh.gui.route;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

import org.junit.jupiter.api.Test;

import com.cleanroommc.modularui.widget.sizer.Area;

/** Routes from {@link NetRouter} on generated charts and on boundary cases. */
public final class NetRouterTest {

    private static final RouteSettings SETTINGS = RouteSettings.DEFAULT;
    private static final int CHARTS = 40;
    private static final RouteChecks CHECKS = new RouteChecks(SETTINGS);

    @Test
    public void routesJoinTheirTerminalsAndStayOutOfOtherNodes() {
        int edges = 0;
        int blocked = 0;
        for (int seed = 0; seed < CHARTS; seed++) {
            final SceneGenerator.Scene scene = new SceneGenerator(seed, SETTINGS).generate(25);
            for (final List<Polyline> net : scene.routeNets(SETTINGS)) {
                for (final Polyline route : net) {
                    edges++;
                    if (route.kind == RouteKind.BLOCKED) {
                        blocked++;
                        continue;
                    }
                    CHECKS.assertRouteIsClear(scene.padded(), route, "seed " + seed);
                }
            }
        }
        assertTrue(blocked * 50 < edges, blocked + " of " + edges + " edges are blocked");
    }

    @Test
    public void edgesOfOneTerminalShareTheirTrunk() {
        int shared = 0;
        for (int seed = 0; seed < CHARTS; seed++) {
            final SceneGenerator.Scene scene = new SceneGenerator(seed, SETTINGS).generate(25);
            for (final List<Polyline> lines : scene.routeNets(SETTINGS)) {
                if (lines.size() < 2) continue;

                double separate = 0;
                for (final Polyline line : lines) separate += CHECKS.unionLength(List.of(line));

                // a trunk is drawn once, so the union of the routes is shorter than the sum of the route lengths
                assertTrue(
                    CHECKS.unionLength(lines) < separate,
                    "seed " + seed + " net of edge " + lines.get(0).edge.id());
                shared++;
            }
        }
        assertTrue(shared > CHARTS, "only " + shared + " nets have more than one edge");
    }

    @Test
    public void routesDoNotDependOnTheOrderOfTheEdges() {
        final Random random = new Random(3);
        for (int seed = 0; seed < CHARTS; seed++) {
            final SceneGenerator.Scene scene = new SceneGenerator(seed, SETTINGS).generate(25);
            final List<EdgeEnds> shuffled = new ArrayList<>(scene.edges());
            Collections.shuffle(shuffled, random);
            final SceneGenerator.Scene reordered = new SceneGenerator.Scene(
                scene.nodes(),
                scene.padded(),
                scene.tightPadded(),
                shuffled);

            assertEquals(scene.routeNets(SETTINGS), reordered.routeNets(SETTINGS), "seed " + seed);
        }
    }

    @Test
    public void alignedTerminalsGetAStraightRoute() {
        final Area left = new Area(0, 0, 100, 60);
        final Area right = new Area(300, 0, 100, 60);
        final EdgeEnds edge = new EdgeEnds(
            0,
            new Terminal(100, 30, Terminal.Side.OUTPUT, 0),
            new Terminal(300, 30, Terminal.Side.INPUT, 1));
        final AreaIndex padded = new AreaIndex(List.of(left, right), SETTINGS.clearance());
        final Polyline route = new NetRouter(SETTINGS, RouteKind.CLEAR).route(List.of(edge), padded)
            .get(0);

        assertEquals(2, route.size());
    }

    @Test
    public void enclosedTargetIsBlockedAndStillDrawnTerminalToTerminal() {
        final Area source = new Area(0, 0, 100, 60);
        final Area target = new Area(400, 0, 100, 60);
        final List<Area> nodes = List.of(
            source,
            target,
            new Area(300, -200, 20, 460),
            new Area(300, -200, 400, 20),
            new Area(300, 240, 400, 20),
            new Area(680, -200, 20, 460));
        final AreaIndex index = new AreaIndex(nodes, SETTINGS.clearance());
        final EdgeEnds edge = new EdgeEnds(
            0,
            new Terminal(100, 30, Terminal.Side.OUTPUT, 0),
            new Terminal(400, 30, Terminal.Side.INPUT, 1));
        final Polyline route = new NetRouter(SETTINGS, RouteKind.CLEAR).route(List.of(edge), index)
            .get(0);

        assertEquals(RouteKind.BLOCKED, route.kind);
        assertEquals(100, route.x(0));
        assertEquals(400, route.x(route.size() - 1));
    }
}
