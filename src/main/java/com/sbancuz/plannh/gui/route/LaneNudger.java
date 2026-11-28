package com.sbancuz.plannh.gui.route;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import javax.annotation.Nullable;

import com.cleanroommc.modularui.api.GuiAxis;
import com.cleanroommc.modularui.widget.sizer.Area;

import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntList;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;

/**
 * Spreads the overlapping parallel segments of different nets into lanes {@link RouteSettings#laneSpacing} apart.
 * Segments share a channel when their spans overlap and each lies in the free gap between the nodes beside the other. A
 * channel takes a segment only when one gap has the lines of every segment of the channel. The lanes of a channel stay
 * inside the gap, closer together when the gap is narrow. The segments of one net on one line move together, so a trunk
 * stays one line.
 *
 * <p>
 * The gap of a channel is between the nodes padded by the tight clearance, so the lanes of tight routes spread too. A
 * lane is {@link RouteSettings#clearance} from the nodes when the lanes fit one spacing apart there. Otherwise a lane
 * can be in the clearance, and the spacing is smaller when the lanes don't fit in the clearance either.
 *
 * <p>
 * Vertical segments move first, then horizontal ones. The first and last segment of a route stay on the terminal, and
 * other lanes move around them. A shift leaves {@link #MIN_SOURCE_STUB} of the source stub and room for the arrow head
 * before the target terminal.
 */
public final class LaneNudger {

    public static final int MIN_SOURCE_STUB = 4;

    /** How far from a segment a node can bound the channel of the segment. */
    private static final int CHANNEL_REACH = 400;

    private final RouteSettings settings;

    public LaneNudger(final RouteSettings settings) {
        this.settings = settings;
    }

    /**
     * @param tightObstacles the nodes padded by the clearance of {@link RouteSettings#tightened}
     * @return the routes of each net in the order of {@code nets}. Blocked routes are unchanged
     */
    public List<List<Polyline>> nudge(final List<List<Polyline>> nets, final AreaIndex tightObstacles) {
        final List<Route> routes = new ArrayList<>();
        final List<List<Polyline>> nudged = new ArrayList<>();
        for (int net = 0; net < nets.size(); net++) {
            for (final Polyline polyline : nets.get(net)) routes.add(new Route(net, polyline));
            nudged.add(new ArrayList<>());
        }

        spread(routes, tightObstacles, true);
        for (final Route route : routes) route.applyMoves();
        spread(routes, tightObstacles, false);
        for (final Route route : routes) route.applyMoves();

        for (final Route route : routes) {
            final List<Polyline> net = nudged.get(route.net);
            net.add(route.polyline);
        }
        return nudged;
    }

    private void spread(final List<Route> routes, final AreaIndex obstacles, final boolean vertical) {
        final List<Piece> pieces = new ArrayList<>();
        for (final Route route : routes) collectPieces(route, vertical, pieces);
        for (final Piece piece : pieces) boundChannel(piece, obstacles, vertical);
        pieces.sort(Comparator.comparingInt(piece -> piece.segment.line()));

        // pairs of pieces that can share a channel, and the distance between the lines of the pair
        final List<int[]> pairs = new ArrayList<>();
        for (int i = 0; i < pieces.size(); i++) {
            final Piece a = pieces.get(i);
            for (int j = i + 1; j < pieces.size() && pieces.get(j).segment.line() <= a.channelHigh; j++) {
                final Piece b = pieces.get(j);
                if (a.segment.line() < b.channelLow) continue;
                final boolean sameLine = a.route.net == b.route.net && a.segment.line() == b.segment.line();
                final boolean overlaps = sameLine ? a.low <= b.high && b.low <= a.high
                    : a.low < b.high && b.low < a.high;
                if (overlaps) pairs.add(new int[] { i, j, b.segment.line() - a.segment.line() });
            }
        }

        // union-find over the pairs, nearest lines first. The gap of each root is the gap of the cluster.
        // `Gap.canJoin()` is false when the joined gap doesn't have every line of both clusters. The pairs on one line
        // join first, so the overlapping pieces on one line share a cluster
        pairs.sort(Comparator.comparingInt(pair -> pair[2]));
        final UnionFind sets = new UnionFind(pieces.size());
        final Gap[] gaps = new Gap[pieces.size()];
        for (int k = 0; k < gaps.length; k++) gaps[k] = new Gap(pieces.get(k));
        for (final int[] pair : pairs) {
            final int rootA = sets.find(pair[0]);
            final int rootB = sets.find(pair[1]);
            if (rootA == rootB || !gaps[rootA].canJoin(gaps[rootB])) continue;
            gaps[rootA].join(gaps[rootB]);
            sets.union(rootB, rootA);
        }

        final Int2ObjectMap<List<Piece>> clusters = new Int2ObjectOpenHashMap<>();
        for (int k = 0; k < pieces.size(); k++) {
            clusters.computeIfAbsent(sets.find(k), root -> new ArrayList<>())
                .add(pieces.get(k));
        }
        for (final Int2ObjectMap.Entry<List<Piece>> cluster : clusters.int2ObjectEntrySet()) {
            place(cluster.getValue(), gaps[cluster.getIntKey()], vertical);
        }
    }

    private void collectPieces(final Route route, final boolean vertical, final List<Piece> pieces) {
        final Polyline polyline = route.polyline;
        if (polyline.kind == RouteKind.BLOCKED) return;

        final int last = polyline.size() - 1;
        for (final Polyline.Segment segment : polyline.segments()) {
            if (segment.isVertical() != vertical) continue;

            // the first vertical leaves part of the source stub, and the last leaves room for the head
            final Piece piece = new Piece(route, segment);
            if (vertical && segment.index() == 1) piece.min = polyline.x(0) + MIN_SOURCE_STUB;
            if (vertical && segment.index() + 2 == last) piece.max = polyline.x(last) - settings.headLength() - 2;
            pieces.add(piece);
        }
    }

    /**
     * Find the free gap around the line of {@code piece}. The gap is between the nearest nodes beside the span of the
     * piece. A node counts when the node padded by {@link RouteSettings#clearance} is beside the span.
     */
    private void boundChannel(final Piece piece, final AreaIndex obstacles, final boolean vertical) {
        final int line = piece.segment.line();
        final int extraClearance = settings.clearance() - settings.tightened()
            .clearance();
        final int start = piece.low - extraClearance;
        final int span = piece.high - piece.low + 2 * extraClearance;
        final Area reach = vertical ? new Area(line - CHANNEL_REACH, start, 2 * CHANNEL_REACH, span)
            : new Area(start, line - CHANNEL_REACH, span, 2 * CHANNEL_REACH);
        final GuiAxis across = vertical ? GuiAxis.X : GuiAxis.Y;
        obstacles.findOverlapping(reach, id -> {
            final Area node = obstacles.get(id);
            final int low = node.getPoint(across);
            final int high = node.getEndPoint(across);
            if (high <= line) piece.channelLow = Math.max(piece.channelLow, high);
            else if (low >= line) piece.channelHigh = Math.min(piece.channelHigh, low);
            return false;
        });

        // the bounds outside the tight padding, and the bounds with the clearance. A line in the clearance is the bound
        final int low = piece.channelLow;
        final int high = piece.channelHigh;
        final int clearLow = low == Integer.MIN_VALUE ? low : Math.min(low + extraClearance, line);
        final int clearHigh = high == Integer.MAX_VALUE ? high : Math.max(high - extraClearance, line);
        piece.min = Math.max(piece.min, Math.min(low, line));
        piece.max = Math.min(piece.max, Math.max(high, line));
        piece.clearMin = Math.max(piece.min, clearLow);
        piece.clearMax = Math.min(piece.max, clearHigh);
    }

    private void place(final List<Piece> cluster, final Gap gap, final boolean vertical) {
        final List<Group> groups = orderGroups(groupByNetLine(cluster));
        if (groups.size() < 2) return;

        // runs of movable groups between anchors. The anchors are the fixed groups and the sides of the channel
        int runStart = 0;
        for (int k = 0; k <= groups.size(); k++) {
            if (k < groups.size() && !groups.get(k).isFixed) continue;

            final int low = runStart == 0 ? gap.low : groups.get(runStart - 1).line;
            final int high = k == groups.size() ? gap.high : groups.get(k).line;
            if (runStart < k) new Run(groups.subList(runStart, k), low, high).spread(vertical);
            runStart = k + 1;
        }
    }

    /**
     * Pool adjacent violators. Each pool of adjacent values takes the mean of the pool.
     *
     * @return the non-decreasing sequence with the least sum of squared distances to {@code values}
     */
    private double[] fitNonDecreasing(final double[] values) {
        final double[] sums = new double[values.length];
        final int[] sizes = new int[values.length];
        int pools = 0;
        for (final double value : values) {
            sums[pools] = value;
            sizes[pools] = 1;
            pools++;
            while (pools > 1 && sums[pools - 2] * sizes[pools - 1] > sums[pools - 1] * sizes[pools - 2]) {
                sums[pools - 2] += sums[pools - 1];
                sizes[pools - 2] += sizes[pools - 1];
                pools--;
            }
        }

        final double[] fitted = new double[values.length];
        int k = 0;
        for (int pool = 0; pool < pools; pool++) {
            for (int member = 0; member < sizes[pool]; member++) fitted[k++] = sums[pool] / sizes[pool];
        }
        return fitted;
    }

    /** Merge the overlapping pieces of one net on one line into a group that moves together. */
    private List<Group> groupByNetLine(final List<Piece> cluster) {
        cluster.sort(Comparator.comparingInt(piece -> piece.low));
        final List<Group> groups = new ArrayList<>();
        final Long2ObjectMap<Group> open = new Long2ObjectOpenHashMap<>();
        for (final Piece piece : cluster) {
            final long key = ((long) piece.route.net << Integer.SIZE) | (piece.segment.line() & 0xFFFF_FFFFL);
            final Group current = open.get(key);
            if (current != null && piece.low <= current.high) {
                current.add(piece);
                continue;
            }

            final Group group = new Group(piece);
            groups.add(group);
            open.put(key, group);
        }
        return groups;
    }

    /**
     * Order the groups from the low side of the channel to the high side. Each group goes in at the slot where the
     * bends of the group cross the fewest placed groups. A movable group is on the side of a fixed group that has the
     * line of the movable group, so a lane doesn't move past the stub on a terminal.
     */
    private List<Group> orderGroups(final List<Group> groups) {
        groups.sort(
            Comparator.comparingInt((final Group group) -> group.line)
                .thenComparingInt(group -> group.low));
        final List<Group> ordered = new ArrayList<>();
        final IntList belowGroup = new IntArrayList();
        final IntList aboveGroup = new IntArrayList();
        for (final Group group : groups) {
            // the crossings with each placed group, when the new group goes below or above the placed group
            belowGroup.clear();
            aboveGroup.clear();
            int crossings = 0;
            for (final Group placed : ordered) {
                belowGroup.add(group.countBendsInside(placed, 1) + placed.countBendsInside(group, -1));
                aboveGroup.add(placed.countBendsInside(group, 1) + group.countBendsInside(placed, -1));
                crossings += belowGroup.getInt(belowGroup.size() - 1);
            }

            // the placed groups have lower or equal lines. A movable group goes above each placed fixed group, and a
            // fixed group goes above each placed group
            int lowestSlot = group.isFixed ? ordered.size() : 0;
            for (int k = 0; k < ordered.size(); k++) {
                if (ordered.get(k).isFixed) lowestSlot = k + 1;
            }

            // in slot k the new group is above the first k placed groups
            int bestSlot = lowestSlot;
            int bestCrossings = Integer.MAX_VALUE;
            for (int slot = 0; slot <= ordered.size(); slot++) {
                if (slot > 0) crossings += aboveGroup.getInt(slot - 1) - belowGroup.getInt(slot - 1);
                if (slot >= lowestSlot && crossings <= bestCrossings) {
                    bestCrossings = crossings;
                    bestSlot = slot;
                }
            }
            ordered.add(bestSlot, group);
        }
        return ordered;
    }

    /**
     * One route. {@link #moveSegment} moves a segment of {@link #coordinates}, and {@link #applyMoves} makes the moved
     * coordinates the new {@link #polyline}.
     */
    private static final class Route {

        private final int net;
        private Polyline polyline;
        private IntList coordinates;

        private Route(final int net, final Polyline polyline) {
            this.net = net;
            this.polyline = polyline;
            this.coordinates = polyline.coordinates();
        }

        private void moveSegment(final int index, final int lane, final boolean vertical) {
            final int across = vertical ? 0 : 1;
            coordinates.set(2 * index + across, lane);
            coordinates.set(2 * index + 2 + across, lane);
        }

        private void applyMoves() {
            polyline = new Polyline(polyline.edge, polyline.kind, coordinates);
            coordinates = polyline.coordinates();
        }
    }

    /**
     * A segment of a route along the axis being spread, and how far the segment can move. A segment on a terminal is
     * fixed, so the lanes of other nets move around the segment.
     */
    private static final class Piece {

        private final Route route;
        private final Polyline.Segment segment;

        // the ends of the segment in coordinate order
        private final int low;
        private final int high;

        private int min = Integer.MIN_VALUE;
        private int max = Integer.MAX_VALUE;
        private int clearMin;
        private int clearMax;
        private int channelLow = Integer.MIN_VALUE;
        private int channelHigh = Integer.MAX_VALUE;

        private Piece(final Route route, final Polyline.Segment segment) {
            this.route = route;
            this.segment = segment;
            this.low = Math.min(segment.start(), segment.end());
            this.high = Math.max(segment.start(), segment.end());
        }
    }

    /** The free gap that the pieces of one channel share, and the lowest and the highest line of the pieces. */
    private static final class Gap {

        private int low;
        private int high;
        private int lowestLine;
        private int highestLine;

        private Gap(final Piece piece) {
            final int line = piece.segment.line();
            low = piece.channelLow;
            high = piece.channelHigh;
            lowestLine = line;
            highestLine = line;
        }

        private boolean canJoin(final Gap other) {
            final boolean isLowSideClear = Math.max(low, other.low) <= Math.min(lowestLine, other.lowestLine);
            return isLowSideClear && Math.min(high, other.high) >= Math.max(highestLine, other.highestLine);
        }

        private void join(final Gap other) {
            low = Math.max(low, other.low);
            high = Math.min(high, other.high);
            lowestLine = Math.min(lowestLine, other.lowestLine);
            highestLine = Math.max(highestLine, other.highestLine);
        }
    }

    /** The pieces of one net on one line that overlap, and move as one lane. */
    private static final class Group {

        private final int line;
        private final int low;
        private int high;
        private boolean isFixed;
        private int min;
        private int max;
        private int clearMin;
        private int clearMax;
        private final List<Piece> pieces = new ArrayList<>();

        private Group(final Piece first) {
            line = first.segment.line();
            low = first.low;
            high = first.high;
            isFixed = first.segment.isOnTerminal();
            min = first.min;
            max = first.max;
            clearMin = first.clearMin;
            clearMax = first.clearMax;
            pieces.add(first);
        }

        private void add(final Piece piece) {
            high = Math.max(high, piece.high);
            isFixed |= piece.segment.isOnTerminal();
            min = Math.max(min, piece.min);
            max = Math.min(max, piece.max);
            clearMin = Math.max(clearMin, piece.clearMin);
            clearMax = Math.min(clearMax, piece.clearMax);
            pieces.add(piece);
        }

        /**
         * Count the bends of this group that turn to {@code side} inside the span of {@code other}. When this group is
         * on the low side of {@code other}, each bend to the high side inside {@code other} crosses {@code other}.
         */
        private int countBendsInside(final Group other, final int side) {
            int count = 0;
            for (final Piece piece : pieces) {
                final Polyline.Segment segment = piece.segment;
                if (segment.startBend() == side && segment.start() > other.low && segment.start() < other.high) count++;
                if (segment.endBend() == side && segment.end() > other.low && segment.end() < other.high) count++;
            }
            return count;
        }
    }

    /** The movable groups between two anchors. The groups are in order from the low anchor to the high anchor. */
    private final class Run {

        private final List<Group> groups;
        private final int low;
        private final int high;

        private Run(final List<Group> groups, final int low, final int high) {
            this.groups = groups;
            this.low = low;
            this.high = high;
        }

        /**
         * Spread the groups {@link RouteSettings#laneSpacing} apart. The lanes move the least sum of squared distances
         * from the lines of the groups, and stay inside the open interval from {@link #low} to {@link #high}.
         */
        private void spread(final boolean vertical) {
            final int spacing = settings.laneSpacing();
            double[] lanes = fit(spacing, true);
            if (lanes == null) lanes = fitWidest(spacing);
            if (lanes == null) return;

            for (int k = 0; k < groups.size(); k++) {
                final Group group = groups.get(k);
                // a group with crossing bounds goes on the lower bound
                final int lane = Math.clamp(Math.round(lanes[k]), group.min, Math.max(group.min, group.max));
                for (final Piece piece : group.pieces) piece.route.moveSegment(piece.segment.index(), lane, vertical);
            }
        }

        /**
         * @return the lanes of the widest spacing up to {@code spacing} that fits, or null when a spacing doesn't fit
         */
        private @Nullable double[] fitWidest(final double spacing) {
            final int SPACING_STEPS = 8;
            double[] lanes = fit(spacing, false);
            if (lanes != null) return lanes;

            lanes = fit(0, false);
            double fits = 0;
            double fails = spacing;
            for (int step = 0; lanes != null && step < SPACING_STEPS; step++) {
                final double middle = (fits + fails) / 2;
                final double[] fitted = fit(middle, false);
                if (fitted == null) {
                    fails = middle;
                    continue;
                }
                fits = middle;
                lanes = fitted;
            }
            return lanes;
        }

        /**
         * Fit the lanes {@code spacing} apart. Lane k less k spacings doesn't decrease along the run, so the fit is the
         * non-decreasing fit of the lines less k spacings. The fit is then clamped to the bounds of each lane.
         *
         * @return the lanes, or null when the bounds don't fit lanes {@code spacing} apart
         */
        private @Nullable double[] fit(final double spacing, final boolean keepsClearance) {
            final int count = groups.size();
            final double[] shifted = new double[count];
            final double[] lower = new double[count];
            final double[] upper = new double[count];
            for (int k = 0; k < count; k++) {
                final Group group = groups.get(k);
                final int groupMin = keepsClearance ? group.clearMin : group.min;
                final int groupMax = keepsClearance ? group.clearMax : group.max;
                final double min = low == Integer.MIN_VALUE ? groupMin : Math.max(groupMin, low + spacing);
                final double max = high == Integer.MAX_VALUE ? groupMax : Math.min(groupMax, high - spacing);
                shifted[k] = group.line - k * spacing;
                lower[k] = min - k * spacing;
                upper[k] = max - k * spacing;
            }

            // a lane is above the lower bounds of the lanes before the lane, and below the upper bounds of the lanes
            // after the lane
            for (int k = 1; k < count; k++) lower[k] = Math.max(lower[k], lower[k - 1]);
            for (int k = count - 2; k >= 0; k--) upper[k] = Math.min(upper[k], upper[k + 1]);
            for (int k = 0; k < count; k++) if (lower[k] > upper[k]) return null;

            final double[] lanes = fitNonDecreasing(shifted);
            for (int k = 0; k < count; k++) lanes[k] = Math.clamp(lanes[k], lower[k], upper[k]) + k * spacing;
            return lanes;
        }
    }
}
