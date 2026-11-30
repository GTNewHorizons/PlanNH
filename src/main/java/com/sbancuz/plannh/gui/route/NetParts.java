package com.sbancuz.plannh.gui.route;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntComparators;
import it.unimi.dsi.fastutil.ints.IntList;
import it.unimi.dsi.fastutil.longs.Long2IntMap;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongComparators;
import it.unimi.dsi.fastutil.longs.LongList;

/**
 * The drawn parts of one net. Routes on one line merge into one run, and the run is cut at each corner, junction, and
 * end of a route on the line, so each {@link ArrowPart.Segment} is straight between two points of the net and has the
 * same edges along the segment. Each input terminal gets one head. Segments sort by (line, vertical, start), and points
 * by (kind, x, y).
 */
public final class NetParts {

    private final List<ArrowPart.Segment> segments = new ArrayList<>();
    private final List<ArrowPart.Point> points = new ArrayList<>();

    /** Runs of the routes by {@link #lineKey}. A run is (low, high, edge id). */
    private final Long2ObjectMap<List<int[]>> runs = new Long2ObjectOpenHashMap<>();

    public NetParts(final List<Polyline> routes) {
        this(routes, List.of());
    }

    /**
     * @param headless routes without a head at the end, such as the path from the icon of an output to the terminal of
     *                 the output
     */
    public NetParts(final List<Polyline> routes, final List<Polyline> headless) {
        // runs per line, and the bends of every route
        final List<Polyline> all = new ArrayList<>(routes);
        all.addAll(headless);
        final LongList bends = new LongArrayList();
        for (final Polyline line : all) {
            for (final Polyline.Segment segment : line.segments()) {
                final int low = Math.min(segment.start(), segment.end());
                final int high = Math.max(segment.start(), segment.end());
                runs.computeIfAbsent(lineKey(segment.isVertical(), segment.line()), unused -> new ArrayList<>())
                    .add(new int[] { low, high, line.edge.id() });

                // each segment after the first starts on a bend
                final int start = segment.index();
                if (start > 0) bends.add(pointKey(line.x(start), line.y(start)));
            }
        }
        bends.unstableSort(LongComparators.NATURAL_COMPARATOR);

        // corners and junctions, by the directions the net leaves each bend in
        long previous = Long.MIN_VALUE;
        for (int k = 0; k < bends.size(); k++) {
            final long key = bends.getLong(k);
            if (key == previous) continue;
            previous = key;

            final int x = (int) (key >> Integer.SIZE);
            final int y = (int) key;
            final IntList edges = new IntArrayList();
            final int directions = directionsOnLine(true, x, y, edges) | directionsOnLine(false, y, x, edges);
            final int count = Integer.bitCount(directions);
            if (count >= 3) points.add(new ArrowPart.Point(ArrowPart.PointKind.JUNCTION, x, y, directions, edges));
            else if (count == 2 && !isStraight(directions)) {
                points.add(new ArrowPart.Point(ArrowPart.PointKind.CORNER, x, y, directions, edges));
            }
        }

        addHeads(routes);
        cutSegments();
        points.sort(
            Comparator.comparing(ArrowPart.Point::kind)
                .thenComparingInt(ArrowPart.Point::x)
                .thenComparingInt(ArrowPart.Point::y));
    }

    public List<ArrowPart.Segment> segments() {
        return segments;
    }

    public List<ArrowPart.Point> points() {
        return points;
    }

    /** @param edges receives the ids of the edges with a run through or ending at {@code at} */
    private int directionsOnLine(final boolean vertical, final int line, final int at, final IntList edges) {
        final List<int[]> lineRuns = runs.get(lineKey(vertical, line));
        if (lineRuns == null) return 0;

        final int towardHigh = vertical ? Direction.SOUTH.bit : Direction.EAST.bit;
        final int towardLow = vertical ? Direction.NORTH.bit : Direction.WEST.bit;
        int directions = 0;
        for (final int[] run : lineRuns) {
            if (at < run[0] || at > run[1]) continue;
            if (at < run[1]) directions |= towardHigh;
            if (at > run[0]) directions |= towardLow;
            if (!edges.contains(run[2])) edges.add(run[2]);
        }
        return directions;
    }

    private boolean isStraight(final int directions) {
        return directions == (Direction.EAST.bit | Direction.WEST.bit)
            || directions == (Direction.SOUTH.bit | Direction.NORTH.bit);
    }

    /** Add a head at the end of each route. The directions of a head are the direction back along the route. */
    private void addHeads(final List<Polyline> routes) {
        final Long2ObjectMap<IntList> byEnd = new Long2ObjectOpenHashMap<>();
        final Long2IntMap directions = new Long2IntOpenHashMap();
        for (final Polyline line : routes) {
            final int last = line.size() - 1;
            final long end = pointKey(line.x(last), line.y(last));
            byEnd.computeIfAbsent(end, unused -> new IntArrayList())
                .add(line.edge.id());
            final int backX = line.x(last - 1) - line.x(last);
            final int backY = line.y(last - 1) - line.y(last);
            directions.put(end, Direction.findHeading(backX, backY).bit);
        }

        for (final Long2ObjectMap.Entry<IntList> end : byEnd.long2ObjectEntrySet()) {
            final long key = end.getLongKey();
            final int x = (int) (key >> Integer.SIZE);
            final int y = (int) key;
            points.add(new ArrowPart.Point(ArrowPart.PointKind.HEAD, x, y, directions.get(key), end.getValue()));
        }
    }

    /** Merge the runs of each line, and cut the merged runs at the corners and junctions on the line. */
    private void cutSegments() {
        final List<Long> lines = new ArrayList<>(runs.keySet());
        // line keys sort by coordinate, then horizontal before vertical
        lines.sort(null);
        for (final long key : lines) {
            final boolean vertical = (key & 1) == 1;
            final int line = (int) (key >> 1);
            final List<int[]> lineRuns = runs.get(key);
            lineRuns.sort(Comparator.comparingInt(run -> run[0]));

            int start = lineRuns.get(0)[0];
            int end = lineRuns.get(0)[1];
            for (final int[] run : lineRuns) {
                if (run[0] > end) {
                    cutRun(vertical, line, start, end, lineRuns);
                    start = run[0];
                }
                end = Math.max(end, run[1]);
            }
            cutRun(vertical, line, start, end, lineRuns);
        }
    }

    private void cutRun(final boolean vertical, final int line, final int start, final int end,
        final List<int[]> lineRuns) {
        final IntList stops = IntArrayList.of(start, end);

        // the ends of the runs are stops too, so each part is on whole runs, and `edgeIds` of the part are the edges of
        // those runs. When the run ends aren't stops, two runs end to end are one part, and `edgeIds` of that part are
        // empty
        for (final int[] run : lineRuns) {
            if (run[0] > start && run[0] < end) stops.add(run[0]);
            if (run[1] > start && run[1] < end) stops.add(run[1]);
        }
        for (final ArrowPart.Point point : points) {
            if (point.kind() == ArrowPart.PointKind.HEAD) continue;
            final int across = vertical ? point.x() : point.y();
            final int along = vertical ? point.y() : point.x();
            if (across == line && along > start && along < end) stops.add(along);
        }
        stops.unstableSort(IntComparators.NATURAL_COMPARATOR);

        for (int k = 0; k + 1 < stops.size(); k++) {
            final int low = stops.getInt(k);
            final int high = stops.getInt(k + 1);
            if (low == high) continue;

            final IntList edges = new IntArrayList();
            for (final int[] run : lineRuns)
                if (run[0] <= low && run[1] >= high && !edges.contains(run[2])) edges.add(run[2]);
            final boolean isStartCorner = isCornerAt(vertical, line, low);
            final boolean isEndCorner = isCornerAt(vertical, line, high);
            segments.add(
                vertical ? new ArrowPart.Segment(line, low, line, high, isStartCorner, isEndCorner, edges)
                    : new ArrowPart.Segment(low, line, high, line, isStartCorner, isEndCorner, edges));
        }
    }

    private boolean isCornerAt(final boolean vertical, final int line, final int along) {
        final int x = vertical ? line : along;
        final int y = vertical ? along : line;
        for (final ArrowPart.Point point : points) {
            if (point.kind() == ArrowPart.PointKind.CORNER && point.x() == x && point.y() == y) return true;
        }
        return false;
    }

    private long pointKey(final int x, final int y) {
        return ((long) x << Integer.SIZE) | (y & 0xFFFF_FFFFL);
    }

    private long lineKey(final boolean vertical, final int coordinate) {
        return ((long) coordinate << 1) | (vertical ? 1 : 0);
    }
}
