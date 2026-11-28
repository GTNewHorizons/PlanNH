package com.sbancuz.plannh.gui.route;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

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
 * Segments share a channel when their spans overlap and each lies in the free gap between the nodes beside the other.
 * The lanes of a channel stay inside the gap, closer together when the gap is narrow. The segments of one net on one
 * line move together, so a trunk stays one line.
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

    /** @return the routes of each net in the order of {@code nets}. Blocked routes are unchanged */
    public List<List<Polyline>> nudge(final List<List<Polyline>> nets, final AreaIndex obstacles) {
        final List<Route> routes = new ArrayList<>();
        final List<List<Polyline>> nudged = new ArrayList<>();
        for (int net = 0; net < nets.size(); net++) {
            for (final Polyline polyline : nets.get(net)) routes.add(new Route(net, polyline));
            nudged.add(new ArrayList<>());
        }

        spread(routes, obstacles, true);
        for (final Route route : routes) route.applyMoves();
        spread(routes, obstacles, false);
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

        // union-find over pieces that share a channel
        final UnionFind sets = new UnionFind(pieces.size());
        for (int i = 0; i < pieces.size(); i++) {
            final Piece a = pieces.get(i);
            for (int j = i + 1; j < pieces.size() && pieces.get(j).segment.line() <= a.channelHigh; j++) {
                final Piece b = pieces.get(j);
                if (a.segment.line() < b.channelLow) continue;
                final boolean sameLine = a.route.net == b.route.net && a.segment.line() == b.segment.line();
                final boolean overlaps = sameLine ? a.low <= b.high && b.low <= a.high
                    : a.low < b.high && b.low < a.high;
                if (overlaps) sets.union(j, i);
            }
        }

        final Int2ObjectMap<List<Piece>> clusters = new Int2ObjectOpenHashMap<>();
        for (int k = 0; k < pieces.size(); k++) {
            clusters.computeIfAbsent(sets.find(k), root -> new ArrayList<>())
                .add(pieces.get(k));
        }
        for (final List<Piece> cluster : clusters.values()) place(cluster, vertical);
    }

    private void collectPieces(final Route route, final boolean vertical, final List<Piece> pieces) {
        final Polyline polyline = route.polyline;
        if (polyline.kind != RouteKind.CLEAR) return;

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
     * piece.
     */
    private void boundChannel(final Piece piece, final AreaIndex obstacles, final boolean vertical) {
        final int line = piece.segment.line();
        final int span = piece.high - piece.low;
        final Area reach = vertical ? new Area(line - CHANNEL_REACH, piece.low, 2 * CHANNEL_REACH, span)
            : new Area(piece.low, line - CHANNEL_REACH, span, 2 * CHANNEL_REACH);
        final GuiAxis across = vertical ? GuiAxis.X : GuiAxis.Y;
        obstacles.findOverlapping(reach, id -> {
            final Area node = obstacles.get(id);
            final int low = node.getPoint(across);
            final int high = node.getEndPoint(across);
            if (high <= line) piece.channelLow = Math.max(piece.channelLow, high);
            else if (low >= line) piece.channelHigh = Math.min(piece.channelHigh, low);
            return false;
        });
    }

    private void place(final List<Piece> cluster, final boolean vertical) {
        int channelLow = Integer.MIN_VALUE;
        int channelHigh = Integer.MAX_VALUE;
        for (final Piece piece : cluster) {
            channelLow = Math.max(channelLow, piece.channelLow);
            channelHigh = Math.min(channelHigh, piece.channelHigh);
        }

        final List<Group> groups = orderGroups(groupByNetLine(cluster));
        if (groups.size() < 2) return;

        // runs of movable groups between anchors. The anchors are the fixed groups and the sides of the channel
        int runStart = 0;
        for (int k = 0; k <= groups.size(); k++) {
            if (k < groups.size() && !groups.get(k).isFixed) continue;

            // a fixed line can lie outside the channel that the cluster shares. The channel side is then the anchor
            final int low = runStart == 0 ? channelLow : Math.max(channelLow, groups.get(runStart - 1).line);
            final int high = k == groups.size() ? channelHigh : Math.min(channelHigh, groups.get(k).line);
            spreadRun(groups.subList(runStart, k), low, high, vertical);
            runStart = k + 1;
        }
    }

    /**
     * Spread a run of movable groups {@link RouteSettings#laneSpacing} apart around the mean line of the run. The lanes
     * stay inside the open interval from {@code low} to {@code high}, and the spacing shrinks when the interval is too
     * narrow.
     */
    private void spreadRun(final List<Group> run, final int low, final int high, final boolean vertical) {
        if (run.isEmpty()) return;

        final int count = run.size();
        final boolean lowBounded = low != Integer.MIN_VALUE;
        final boolean highBounded = high != Integer.MAX_VALUE;
        final double gap = lowBounded && highBounded ? Math.min(settings.laneSpacing(), (high - low) / (count + 1.0))
            : settings.laneSpacing();

        double mean = 0;
        for (final Group group : run) mean += group.line;
        mean /= count;
        double first = mean - (count - 1) / 2.0 * gap;
        if (lowBounded) first = Math.max(first, low + gap);
        if (highBounded) first = Math.min(first, high - count * gap);

        for (int k = 0; k < count; k++) {
            final Group group = run.get(k);
            int min = low;
            int max = high;
            for (final Piece piece : group.pieces) {
                min = Math.max(min, piece.min);
                max = Math.min(max, piece.max);
            }
            if (min > max) continue;

            final int lane = Math.clamp(Math.round(first + k * gap), min, max);
            for (final Piece piece : group.pieces) piece.route.moveSegment(piece.segment.index(), lane, vertical);
        }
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
                current.high = Math.max(current.high, piece.high);
                current.isFixed |= piece.segment.isOnTerminal();
                current.pieces.add(piece);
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
     * bends of the group cross the fewest placed groups.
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

            // in slot k the new group is above the first k placed groups
            int bestSlot = 0;
            int bestCrossings = crossings;
            for (int slot = 1; slot <= ordered.size(); slot++) {
                crossings += aboveGroup.getInt(slot - 1) - belowGroup.getInt(slot - 1);
                if (crossings <= bestCrossings) {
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
        private int channelLow = Integer.MIN_VALUE;
        private int channelHigh = Integer.MAX_VALUE;

        private Piece(final Route route, final Polyline.Segment segment) {
            this.route = route;
            this.segment = segment;
            this.low = Math.min(segment.start(), segment.end());
            this.high = Math.max(segment.start(), segment.end());
        }
    }

    /** The pieces of one net on one line that overlap, and move as one lane. */
    private static final class Group {

        private final int line;
        private final int low;
        private int high;
        private boolean isFixed;
        private final List<Piece> pieces = new ArrayList<>();

        private Group(final Piece first) {
            line = first.segment.line();
            low = first.low;
            high = first.high;
            isFixed = first.segment.isOnTerminal();
            pieces.add(first);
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
}
