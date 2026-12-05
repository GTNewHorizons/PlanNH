package com.sbancuz.plannh.gui.route;

import java.util.List;

/**
 * {@code Direction} names the four headings of a route on the canvas. The y axis grows to the south, and the constants
 * are in clockwise order.
 */
public enum Direction {

    EAST(1, 0),
    SOUTH(0, 1),
    WEST(-1, 0),
    NORTH(0, -1);

    public static final List<Direction> ALL = List.of(values());

    public final int dx;
    public final int dy;
    /** The bit of the direction in a mask of directions. */
    public final int bit;

    private Direction(final int dx, final int dy) {
        this.dx = dx;
        this.dy = dy;
        this.bit = 1 << ordinal();
    }

    /** @return the direction of a step by ({@code dx}, {@code dy}) along one axis */
    public static Direction findHeading(final int dx, final int dy) {
        if (dx != 0) return dx > 0 ? EAST : WEST;
        return dy > 0 ? SOUTH : NORTH;
    }

    /**
     * @return the quarter turns from this direction to {@code other}. The opposite direction is two quarter turns away
     */
    public int quarterTurnsTo(final Direction other) {
        final int clockwise = Math.floorMod(other.ordinal() - ordinal(), ALL.size());
        return Math.min(clockwise, ALL.size() - clockwise);
    }
}
