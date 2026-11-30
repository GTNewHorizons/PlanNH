package com.sbancuz.plannh.gui.route;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntList;

/**
 * The orthogonal route of one edge from the source terminal to the target terminal. The constructor drops repeated
 * points and collinear middle points, so each inner point is a bend. The first and the last of two or more points stay,
 * so a line with both ends on one point has two points.
 */
public final class Polyline {

    public final EdgeEnds edge;
    public final RouteKind kind;
    private final int[] xs;
    private final int[] ys;

    /** @param coordinates x, y pairs */
    public Polyline(final EdgeEnds edge, final RouteKind kind, final IntList coordinates) {
        this.edge = edge;
        this.kind = kind;
        final int[] keptXs = new int[coordinates.size() / 2];
        final int[] keptYs = new int[keptXs.length];
        int kept = 0;
        for (int k = 0; k + 1 < coordinates.size(); k += 2) {
            final int x = coordinates.getInt(k);
            final int y = coordinates.getInt(k + 1);

            // the constructor replaces the last point with a new point on the line of the last two points. A fold back
            // onto the point before the last point is removed
            while (kept >= 2) {
                final int before = kept - 2;
                final int last = kept - 1;
                final boolean isOnVertical = keptXs[before] == keptXs[last] && keptXs[last] == x;
                final boolean isOnHorizontal = keptYs[before] == keptYs[last] && keptYs[last] == y;
                if (!(isOnVertical || isOnHorizontal)) break;
                kept--;
            }
            if (kept > 0 && keptXs[kept - 1] == x && keptYs[kept - 1] == y) continue;

            keptXs[kept] = x;
            keptYs[kept] = y;
            kept++;
        }

        // the kept points start on the first point and end on the last point. Both ends stay when they're equal
        if (kept == 1 && keptXs.length > 1) {
            keptXs[1] = keptXs[0];
            keptYs[1] = keptYs[0];
            kept = 2;
        }
        xs = Arrays.copyOf(keptXs, kept);
        ys = Arrays.copyOf(keptYs, kept);
    }

    /** Make a line of the edge {@code edgeId} from the first point to the last. The terminals aren't on a node. */
    public Polyline(final int edgeId, final RouteKind kind, final IntList coordinates) {
        this(
            new EdgeEnds(
                edgeId,
                terminalAt(coordinates, 0, Terminal.Side.OUTPUT),
                terminalAt(coordinates, coordinates.size() - 2, Terminal.Side.INPUT)),
            kind,
            coordinates);
    }

    private static Terminal terminalAt(final IntList coordinates, final int index, final Terminal.Side side) {
        final int NO_NODE = -1;
        return new Terminal(coordinates.getInt(index), coordinates.getInt(index + 1), side, NO_NODE);
    }

    public int size() {
        return xs.length;
    }

    public int x(final int index) {
        return xs[index];
    }

    public int y(final int index) {
        return ys[index];
    }

    /** @return the segments in route order. Consecutive segments run along different axes */
    public List<Segment> segments() {
        final int last = xs.length - 1;
        final List<Segment> segments = new ArrayList<>(Math.max(0, last));
        for (int k = 0; k < last; k++) {
            final boolean isVertical = xs[k] == xs[k + 1];
            final int[] along = isVertical ? ys : xs;
            final int[] across = isVertical ? xs : ys;

            // the route turns toward the side of the segment that the segment before and the segment after run to
            final int startBend = k == 0 ? 0 : Integer.signum(across[k - 1] - across[k]);
            final int endBend = k + 1 == last ? 0 : Integer.signum(across[k + 2] - across[k]);
            final boolean isOnTerminal = k == 0 || k + 1 == last;
            final int line = across[k];
            final int start = along[k];
            final int end = along[k + 1];
            segments.add(new Segment(k, isVertical, line, start, end, startBend, endBend, isOnTerminal));
        }
        return segments;
    }

    /** @return a new list of the x, y pairs of the points */
    public IntList coordinates() {
        final IntList coordinates = new IntArrayList(2 * xs.length);
        for (int k = 0; k < xs.length; k++) {
            coordinates.add(xs[k]);
            coordinates.add(ys[k]);
        }
        return coordinates;
    }

    @Override
    public boolean equals(final Object other) {
        return other instanceof Polyline line && edge.equals(line.edge)
            && kind == line.kind
            && Arrays.equals(xs, line.xs)
            && Arrays.equals(ys, line.ys);
    }

    @Override
    public int hashCode() {
        return Objects.hash(edge, kind, Arrays.hashCode(xs), Arrays.hashCode(ys));
    }

    @Override
    public String toString() {
        final StringBuilder text = new StringBuilder("Polyline[edge " + edge.id() + " " + kind + ": ");
        for (int k = 0; k < xs.length; k++) text.append(k == 0 ? "" : " ")
            .append(xs[k])
            .append(',')
            .append(ys[k]);
        return text.append(']')
            .toString();
    }

    /**
     * The segment from the point {@code index} to the next point. {@code line} is the x of a vertical segment and the y
     * of a horizontal one. {@code start} and {@code end} are the coordinates of the two points along the segment.
     *
     * @param startBend    the side of {@code line} the route turns to at {@code start}: -1, +1, or 0 at a terminal
     * @param endBend      the side of {@code line} the route turns to at {@code end}: -1, +1, or 0 at a terminal
     * @param isOnTerminal true for the first and the last segment
     */
    public record Segment(int index, boolean isVertical, int line, int start, int end, int startBend, int endBend,
        boolean isOnTerminal) {}
}
