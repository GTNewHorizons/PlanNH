package com.sbancuz.plannh.gui.route;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Checks of the rules for a drawn route, and measures of a set of routes. */
public final class RouteChecks {

    private final RouteSettings settings;

    public RouteChecks(final RouteSettings settings) {
        this.settings = settings;
    }

    /**
     * The route joins the terminals of the edge of {@code line}. The route leaves the source heading east with at least
     * {@link LaneNudger#MIN_SOURCE_STUB}, enters the target heading east with room for the head, and passes
     * {@link AreaIndex#isRouteClear}.
     */
    public void assertRouteIsClear(final AreaIndex padded, final Polyline line, final String context) {
        final String where = context + " " + line;
        final int last = line.size() - 1;
        final EdgeEnds edge = line.edge;
        final Terminal source = edge.source();
        final Terminal target = edge.target();
        assertEquals(source.x(), line.x(0), where);
        assertEquals(source.y(), line.y(0), where);
        assertEquals(target.x(), line.x(last), where);
        assertEquals(target.y(), line.y(last), where);
        assertTrue(line.y(1) == line.y(0) && line.x(1) >= line.x(0) + LaneNudger.MIN_SOURCE_STUB, where);
        assertTrue(
            line.y(last - 1) == line.y(last) && line.x(last - 1) <= line.x(last) - settings.headLength() - 1,
            where);
        assertTrue(padded.isRouteClear(line), where);
    }

    /** Total length of the union of the segments of {@code lines}. A run that two lines share counts once. */
    public double unionLength(final List<Polyline> lines) {
        double total = 0;
        for (final List<int[]> intervals : intervalsByLine(lines).values()) {
            intervals.sort((p, q) -> Integer.compare(p[0], q[0]));
            int end = Integer.MIN_VALUE;
            for (final int[] interval : intervals) {
                final int from = Math.max(end, interval[0]);
                if (interval[1] > from) total += interval[1] - from;
                end = Math.max(end, interval[1]);
            }
        }
        return total;
    }

    /** Length that segments of different nets run on top of each other. */
    public double overlapBetweenNets(final List<List<Polyline>> nets) {
        final Map<String, List<int[]>> byLine = new HashMap<>();
        for (int net = 0; net < nets.size(); net++) {
            for (final Map.Entry<String, List<int[]>> entry : intervalsByLine(nets.get(net)).entrySet()) {
                for (final int[] interval : entry.getValue()) {
                    byLine.computeIfAbsent(entry.getKey(), unused -> new ArrayList<>())
                        .add(new int[] { interval[0], interval[1], net });
                }
            }
        }

        double overlap = 0;
        for (final List<int[]> intervals : byLine.values()) {
            for (int i = 0; i < intervals.size(); i++) {
                for (int j = i + 1; j < intervals.size(); j++) {
                    final int[] a = intervals.get(i);
                    final int[] b = intervals.get(j);
                    if (a[2] == b[2]) continue;
                    overlap += Math.max(0, Math.min(a[1], b[1]) - Math.max(a[0], b[0]));
                }
            }
        }
        return overlap;
    }

    private Map<String, List<int[]>> intervalsByLine(final List<Polyline> lines) {
        final Map<String, List<int[]>> byLine = new HashMap<>();
        for (final Polyline line : lines) {
            for (final Polyline.Segment segment : line.segments()) {
                final String key = (segment.isVertical() ? "x" : "y") + segment.line();
                final int low = Math.min(segment.start(), segment.end());
                final int high = Math.max(segment.start(), segment.end());
                byLine.computeIfAbsent(key, unused -> new ArrayList<>())
                    .add(new int[] { low, high });
            }
        }
        return byLine;
    }
}
