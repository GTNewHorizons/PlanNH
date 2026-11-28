package com.sbancuz.plannh.gui.route;

import it.unimi.dsi.fastutil.ints.IntList;

/**
 * One drawn piece of a net. {@link #edgeIds} has the ids of the edges whose routes pass through the part. A part with
 * more than one edge is a trunk.
 */
public sealed interface ArrowPart permits ArrowPart.Segment,ArrowPart.Point {

    default boolean isTrunk() {
        return edgeIds().size() > 1;
    }

    IntList edgeIds();

    /**
     * A straight run from (x0, y0) to (x1, y1). x0 <= x1 and y0 <= y1.
     *
     * @param isStartCorner true when the low end is a {@link PointKind#CORNER}
     * @param isEndCorner   true when the high end is a {@link PointKind#CORNER}
     */
    record Segment(int x0, int y0, int x1, int y1, boolean isStartCorner, boolean isEndCorner, IntList edgeIds)
        implements ArrowPart {

        public Segment {
            edgeIds = IntList.of(edgeIds.toIntArray());
        }

        public boolean isVertical() {
            return x0 == x1;
        }
    }

    /**
     * A corner, a junction or a head at (x, y).
     *
     * @param directions the directions the net leaves the point in, as a mask of {@link Direction#bit}. A head points
     *                   east, so the mask of a head is the bit of {@link Direction#WEST}
     */
    record Point(PointKind kind, int x, int y, int directions, IntList edgeIds) implements ArrowPart {

        public Point {
            edgeIds = IntList.of(edgeIds.toIntArray());
        }
    }

    enum PointKind {
        /** Two perpendicular directions meet. */
        CORNER,
        /** Three or four directions meet. A branch leaves a trunk at a junction. */
        JUNCTION,
        /** The arrow head on an input terminal. */
        HEAD
    }
}
