package com.sbancuz.plannh.gui.route;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntList;

/** Parts from {@link NetParts} on generated charts and on a fan-out. */
public final class NetPartsTest {

    private static final RouteSettings SETTINGS = RouteSettings.DEFAULT;
    private static final RouteChecks CHECKS = new RouteChecks(SETTINGS);
    private static final int CHARTS = 30;

    @Test
    public void segmentsCoverTheRoutesOnceAndListTheirEdges() {
        for (int seed = 0; seed < CHARTS; seed++) {
            for (final List<Polyline> net : routedNets(seed)) {
                final NetParts parts = new NetParts(net);
                final List<Polyline> segmentLines = new ArrayList<>();
                double segmentLength = 0;
                for (final ArrowPart.Segment segment : parts.segments()) {
                    segmentLength += segment.x1() - segment.x0() + segment.y1() - segment.y0();

                    // the listed edges are the edges whose routes cover the segment
                    Polyline covering = null;
                    for (final Polyline route : net) {
                        final boolean covers = coversSegment(route, segment);
                        assertEquals(
                            covers,
                            segment.edgeIds()
                                .contains(route.edge.id()),
                            "seed " + seed + " " + segment);
                        if (covers && covering == null) covering = route;
                    }

                    assertNotNull(covering, "seed " + seed + " " + segment);
                    final IntList ends = IntArrayList.of(segment.x0(), segment.y0(), segment.x1(), segment.y1());
                    segmentLines.add(new Polyline(covering.edge, RouteKind.CLEAR, ends));
                }

                final Polyline first = net.get(0);
                final String context = "seed " + seed + " net of edge " + first.edge.id();
                assertEquals(CHECKS.unionLength(net), CHECKS.unionLength(segmentLines), context);
                assertEquals(CHECKS.unionLength(segmentLines), segmentLength, context + " has overlapping segments");
            }
        }
    }

    @Test
    public void everyBendIsACornerOrAJunction() {
        for (int seed = 0; seed < CHARTS; seed++) {
            for (final List<Polyline> net : routedNets(seed)) {
                final NetParts parts = new NetParts(net);
                for (final Polyline line : net) {
                    for (int k = 1; k + 1 < line.size(); k++) {
                        assertTrue(hasBendAt(parts, line.x(k), line.y(k)), "seed " + seed + " " + line + " point " + k);
                    }
                }
                for (final ArrowPart.Point point : parts.points()) {
                    final int count = Integer.bitCount(point.directions());
                    switch (point.kind()) {
                        case CORNER -> assertEquals(2, count, point.toString());
                        case JUNCTION -> assertTrue(count >= 3, point.toString());
                        case HEAD -> assertEquals(Direction.WEST.bit, point.directions());
                    }
                }
            }
        }
    }

    @Test
    public void partsWithoutHeadsAreThePartsWithHeadsLessTheHeads() {
        for (int seed = 0; seed < CHARTS; seed++) {
            for (final List<Polyline> net : routedNets(seed)) {
                final NetParts withHeads = new NetParts(net);
                final NetParts withoutHeads = new NetParts(List.of(), net);
                final List<ArrowPart.Point> expected = new ArrayList<>(withHeads.points());
                expected.removeIf(point -> point.kind() == ArrowPart.PointKind.HEAD);

                assertEquals(withHeads.segments(), withoutHeads.segments(), "seed " + seed);
                assertEquals(expected, withoutHeads.points(), "seed " + seed);
            }
        }
    }

    @Test
    public void fanOutHasOneJunctionAndAShortTrunk() {
        // one output at (100, 50). Both branches share the trunk to x = 200. The lower branch turns south at x = 200
        final Terminal output = new Terminal(100, 50, Terminal.Side.OUTPUT, 0);
        final EdgeEnds upperEdge = new EdgeEnds(0, output, new Terminal(400, 50, Terminal.Side.INPUT, 1));
        final EdgeEnds lowerEdge = new EdgeEnds(1, output, new Terminal(400, 150, Terminal.Side.INPUT, 2));
        final IntList lowerPoints = IntArrayList.of(100, 50, 200, 50, 200, 150, 400, 150);
        final Polyline upper = new Polyline(upperEdge, RouteKind.CLEAR, IntArrayList.of(100, 50, 400, 50));
        final Polyline lower = new Polyline(lowerEdge, RouteKind.CLEAR, lowerPoints);
        final NetParts parts = new NetParts(List.of(upper, lower));

        final List<ArrowPart.Point> junctions = new ArrayList<>();
        for (final ArrowPart.Point point : parts.points()) {
            if (point.kind() == ArrowPart.PointKind.JUNCTION) junctions.add(point);
        }
        assertEquals(1, junctions.size());
        assertEquals(
            200,
            junctions.get(0)
                .x());

        final ArrowPart.Segment trunk = parts.segments()
            .get(0);
        assertEquals(IntList.of(0, 1), trunk.edgeIds());
        assertTrue(trunk.isTrunk());
        assertEquals(200, trunk.x1());
    }

    @Test
    public void aHeadFacesBackAlongTheLastSegmentOfTheRoute() {
        // the ends of the routes, each after a last segment from another side
        final List<IntList> lines = List.of(
            IntArrayList.of(0, 0, 50, 0),
            IntArrayList.of(300, 0, 250, 0),
            IntArrayList.of(0, 100, 20, 100, 20, 150),
            IntArrayList.of(300, 300, 320, 300, 320, 250));
        final List<Direction> expected = List.of(Direction.WEST, Direction.EAST, Direction.NORTH, Direction.SOUTH);

        for (int k = 0; k < lines.size(); k++) {
            final Polyline line = new Polyline(k, RouteKind.CLEAR, lines.get(k));
            final NetParts parts = new NetParts(List.of(line));
            final List<ArrowPart.Point> heads = new ArrayList<>(parts.points());
            heads.removeIf(point -> point.kind() != ArrowPart.PointKind.HEAD);
            assertEquals(1, heads.size());
            final Direction back = expected.get(k);
            assertEquals(
                back.bit,
                heads.get(0)
                    .directions(),
                "route " + k);
        }
    }

    private List<List<Polyline>> routedNets(final int seed) {
        final SceneGenerator.Scene scene = new SceneGenerator(seed, SETTINGS).generate(25);
        return new LaneNudger(SETTINGS).nudge(scene.routeNets(SETTINGS), scene.tightPadded());
    }

    private boolean coversSegment(final Polyline line, final ArrowPart.Segment segment) {
        final boolean vertical = segment.isVertical();
        final int across = vertical ? segment.x0() : segment.y0();
        final int low = vertical ? segment.y0() : segment.x0();
        final int high = vertical ? segment.y1() : segment.x1();
        for (final Polyline.Segment piece : line.segments()) {
            final boolean isOnLine = piece.isVertical() == vertical && piece.line() == across;
            if (isOnLine && Math.min(piece.start(), piece.end()) <= low && Math.max(piece.start(), piece.end()) >= high)
                return true;
        }
        return false;
    }

    private boolean hasBendAt(final NetParts parts, final int x, final int y) {
        for (final ArrowPart.Point point : parts.points()) {
            if (point.kind() != ArrowPart.PointKind.HEAD && point.x() == x && point.y() == y) return true;
        }
        return false;
    }
}
