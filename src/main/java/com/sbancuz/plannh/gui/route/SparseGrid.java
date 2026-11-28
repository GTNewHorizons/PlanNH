package com.sbancuz.plannh.gui.route;

import java.util.Arrays;

import com.cleanroommc.modularui.widget.sizer.Area;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntComparators;
import it.unimi.dsi.fastutil.ints.IntList;

/**
 * The search graph of the router: a grid of the lines along the sides of the padded nodes, the midlines of the gaps
 * between them, the route terminals, and the border of the frame. A vertex is {@code row * columnCount() + column}. The
 * weight of a column or row on a node side is {@code 1 + hugPenalty} per pixel, and 1 elsewhere.
 *
 * <p>
 * One instance is rebuilt for each search window, and the arrays only grow. Call an instance from one thread only.
 */
public final class SparseGrid {

    private static final int MAX_VERTICES = 400_000;

    private final double hugPenalty;

    private final IntList obstacleIds = new IntArrayList();
    private final IntList sideXs = new IntArrayList();
    private final IntList sideYs = new IntArrayList();
    private final IntList lineXs = new IntArrayList();
    private final IntList lineYs = new IntArrayList();

    private int[] xs = new int[0];
    private int[] ys = new int[0];
    private double[] columnWeights = new double[0];
    private double[] rowWeights = new double[0];
    private int columnCount;
    private int rowCount;

    private boolean[] blocked = new boolean[0];
    private boolean[] eastBlocked = new boolean[0];
    private boolean[] southBlocked = new boolean[0];

    public SparseGrid(final double hugPenalty) {
        this.hugPenalty = hugPenalty;
    }

    /**
     * Rebuild the grid over {@code frame}.
     *
     * @param obstacles           the padded nodes
     * @param terminalCoordinates x, y pairs that must be vertices
     * @return false when the grid would be too large. The grid can't be searched until the next build that returns true
     */
    public boolean build(final Area frame, final AreaIndex obstacles, final IntList terminalCoordinates) {
        obstacleIds.clear();
        obstacles.findOverlapping(frame, id -> !obstacleIds.add(id));

        // obstacle sides inside the frame
        sideXs.clear();
        sideYs.clear();
        for (int k = 0; k < obstacleIds.size(); k++) {
            final Area box = obstacles.get(obstacleIds.getInt(k));
            addInside(sideXs, box.x(), frame.x(), frame.ex());
            addInside(sideXs, box.ex(), frame.x(), frame.ex());
            addInside(sideYs, box.y(), frame.y(), frame.ey());
            addInside(sideYs, box.ey(), frame.y(), frame.ey());
        }
        sortUnique(sideXs);
        sortUnique(sideYs);

        // sides, the midlines between them, terminals and the frame
        collectLines(lineXs, sideXs, frame.x(), frame.ex());
        collectLines(lineYs, sideYs, frame.y(), frame.ey());
        for (int k = 0; k + 1 < terminalCoordinates.size(); k += 2) {
            lineXs.add(terminalCoordinates.getInt(k));
            lineYs.add(terminalCoordinates.getInt(k + 1));
        }
        sortUnique(lineXs);
        sortUnique(lineYs);

        columnCount = lineXs.size();
        rowCount = lineYs.size();
        if ((long) columnCount * rowCount > MAX_VERTICES) return false;

        xs = lineXs.toArray(xs);
        ys = lineYs.toArray(ys);
        columnWeights = weighLines(columnWeights, xs, columnCount, sideXs);
        rowWeights = weighLines(rowWeights, ys, rowCount, sideYs);
        rasterize(obstacles);
        return true;
    }

    public int columnCount() {
        return columnCount;
    }

    public int rowCount() {
        return rowCount;
    }

    public int vertexCount() {
        return columnCount * rowCount;
    }

    /** @return the vertex at (x, y), or -1 when x or y isn't a grid line */
    public int vertexAt(final int x, final int y) {
        final int column = Arrays.binarySearch(xs, 0, columnCount, x);
        final int row = Arrays.binarySearch(ys, 0, rowCount, y);
        return column < 0 || row < 0 ? -1 : row * columnCount + column;
    }

    public int columnX(final int column) {
        return xs[column];
    }

    public int rowY(final int row) {
        return ys[row];
    }

    public double columnWeight(final int column) {
        return columnWeights[column];
    }

    public double rowWeight(final int row) {
        return rowWeights[row];
    }

    public boolean isBlocked(final int vertex) {
        return blocked[vertex];
    }

    public boolean isEastBlocked(final int vertex) {
        return eastBlocked[vertex];
    }

    public boolean isSouthBlocked(final int vertex) {
        return southBlocked[vertex];
    }

    private void addInside(final IntList lines, final int value, final int low, final int high) {
        if (value >= low && value <= high) lines.add(value);
    }

    private void collectLines(final IntList lines, final IntList sides, final int low, final int high) {
        // a narrower gap doesn't get a midline. A route along a side of the gap is close enough to the middle
        final int MIN_MIDLINE_GAP = 4;

        lines.clear();
        lines.addAll(sides);
        for (int k = 0; k + 1 < sides.size(); k++) {
            final int gap = sides.getInt(k + 1) - sides.getInt(k);
            if (gap > MIN_MIDLINE_GAP) lines.add(sides.getInt(k) + gap / 2);
        }
        lines.add(low);
        lines.add(high);
    }

    private void sortUnique(final IntList values) {
        values.unstableSort(IntComparators.NATURAL_COMPARATOR);
        int kept = 0;
        for (int k = 0; k < values.size(); k++) {
            final int value = values.getInt(k);
            if (kept == 0 || values.getInt(kept - 1) != value) values.set(kept++, value);
        }
        values.size(kept);
    }

    private double[] weighLines(final double[] reuse, final int[] lines, final int count, final IntList sides) {
        final double[] weights = reuse.length >= count ? reuse : new double[count];

        int side = 0;
        for (int k = 0; k < count; k++) {
            while (side < sides.size() && sides.getInt(side) < lines[k]) side++;
            final boolean isSide = side < sides.size() && sides.getInt(side) == lines[k];
            weights[k] = isSide ? 1 + hugPenalty : 1;
        }
        return weights;
    }

    private void rasterize(final AreaIndex obstacles) {
        final int vertices = columnCount * rowCount;
        if (blocked.length < vertices) {
            blocked = new boolean[vertices];
            eastBlocked = new boolean[vertices];
            southBlocked = new boolean[vertices];
        } else {
            Arrays.fill(blocked, 0, vertices, false);
            Arrays.fill(eastBlocked, 0, vertices, false);
            Arrays.fill(southBlocked, 0, vertices, false);
        }

        for (int k = 0; k < obstacleIds.size(); k++) {
            final Area box = obstacles.get(obstacleIds.getInt(k));
            final int firstColumn = Math.max(0, lowerBound(xs, columnCount, box.x()) - 1);
            final int lastColumn = Math.min(columnCount - 1, lowerBound(xs, columnCount, box.ex()));
            final int firstRow = Math.max(0, lowerBound(ys, rowCount, box.y()) - 1);
            final int lastRow = Math.min(rowCount - 1, lowerBound(ys, rowCount, box.ey()));

            for (int row = firstRow; row <= lastRow; row++) {
                final int y = ys[row];
                final boolean rowInside = y > box.y() && y < box.ey();
                for (int column = firstColumn; column <= lastColumn; column++) {
                    final int x = xs[column];
                    final int vertex = row * columnCount + column;
                    final boolean columnInside = x > box.x() && x < box.ex();
                    if (columnInside && rowInside) blocked[vertex] = true;

                    // a grid edge is blocked when the midpoint of the edge is inside the box
                    if (rowInside && column + 1 < columnCount) {
                        final double midX = (x + xs[column + 1]) / 2.0;
                        if (midX > box.x() && midX < box.ex()) eastBlocked[vertex] = true;
                    }
                    if (columnInside && row + 1 < rowCount) {
                        final double midY = (y + ys[row + 1]) / 2.0;
                        if (midY > box.y() && midY < box.ey()) southBlocked[vertex] = true;
                    }
                }
            }
        }
    }

    private int lowerBound(final int[] sorted, final int count, final int value) {
        final int found = Arrays.binarySearch(sorted, 0, count, value);
        return found >= 0 ? found : -found - 1;
    }
}
