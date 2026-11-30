package com.sbancuz.plannh.gui.route;

import java.util.Arrays;

import javax.annotation.Nullable;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntList;

/**
 * A* over the states of a {@link SparseGrid}. A state is a vertex and the {@link Direction} the route arrived with,
 * packed as {@code vertex * HEADINGS + direction.ordinal()}, so the search can add {@link RouteSettings#turnPenalty}
 * for each bend. The heuristic is the Manhattan distance plus a lower bound on the remaining bends. Call an instance
 * from one thread.
 */
public final class GridSearch {

    public static final int HEADINGS = Direction.ALL.size();

    private final double turnPenalty;
    private final StateHeap heap = new StateHeap();

    // the cheapest cost of each state, and the state the cheapest route came from
    private double[] cost = new double[0];
    private int[] cameFrom = new int[0];

    // the grid and goal of the running search
    private SparseGrid grid = new SparseGrid(0);
    private int goalVertex;
    private int goalX;
    private int goalY;
    private Direction goalHeading = Direction.EAST;

    public GridSearch(final double turnPenalty) {
        this.turnPenalty = turnPenalty;
    }

    /**
     * Find the cheapest route from any of {@code seeds} to the vertex {@code goal}. The search adds one turn penalty
     * for each quarter turn between the heading of the last step and {@code arrival}.
     *
     * @param seeds packed states, each with a cost of zero
     * @return the vertices from a seed to the goal, or null when the goal is unreachable
     */
    public @Nullable IntList search(final SparseGrid searched, final IntList seeds, final int goal,
        final Direction arrival) {
        // grow the buffers, and reset the costs of the states of this grid
        final int states = searched.vertexCount() * HEADINGS;
        if (cost.length < states) {
            cost = new double[states];
            cameFrom = new int[states];
        }
        Arrays.fill(cost, 0, states, Double.POSITIVE_INFINITY);

        grid = searched;
        goalVertex = goal;
        goalHeading = arrival;
        goalX = grid.columnX(goal % grid.columnCount());
        goalY = grid.rowY(goal / grid.columnCount());

        // push each seed once with a cost of zero
        heap.size = 0;
        for (int k = 0; k < seeds.size(); k++) {
            final int state = seeds.getInt(k);
            if (cost[state] <= 0) continue;
            cost[state] = 0;
            cameFrom[state] = -1;
            heap.push(estimate(state), state);
        }

        // pop states while the cheapest state in the heap can still lead to a route cheaper than the best route
        final double EPSILON = 1e-9;
        double best = Double.POSITIVE_INFINITY;
        int bestState = -1;
        while (heap.size > 0 && heap.keys[0] < best) {
            final double key = heap.keys[0];
            final int state = heap.pop();
            final double reached = cost[state];

            // `expand()` pushes a state again on each cost decrease. Skip an entry with an outdated cost
            if (key > reached + estimate(state) + EPSILON) continue;

            // the goal ends the route only after the turn into the arrival heading
            if (state / HEADINGS == goalVertex) {
                final Direction heading = Direction.ALL.get(state % HEADINGS);
                final double total = reached + turnPenalty * heading.quarterTurnsTo(goalHeading);
                if (total < best) {
                    best = total;
                    bestState = state;
                }
                continue;
            }
            expand(state, reached);
        }
        return bestState < 0 ? null : tracePath(bestState);
    }

    private double estimate(final int state) {
        final int columns = grid.columnCount();
        final int vertex = state / HEADINGS;
        final int dx = goalX - grid.columnX(vertex % columns);
        final int dy = goalY - grid.rowY(vertex / columns);
        final Direction heading = Direction.ALL.get(state % HEADINGS);
        return Math.abs(dx) + Math.abs(dy) + turnPenalty * bendsLowerBound(heading, dx, dy);
    }

    /**
     * Return a lower bound on the bends from {@code heading} at an offset (dx, dy) from the goal to arrival with
     * {@link #goalHeading}. A reversal has two bends, and a reversal toward a goal behind on the line of the heading
     * has four. The turn into the arrival heading at the goal counts as bends.
     */
    private int bendsLowerBound(final Direction heading, final int dx, final int dy) {
        if (dx == 0 && dy == 0) return heading.quarterTurnsTo(goalHeading);

        // the offset along the heading and across the heading
        final boolean isGoalAhead = heading.dx * dx + heading.dy * dy >= 0;
        final int sideways = heading.dx == 0 ? dx : dy;
        final int turns = heading.quarterTurnsTo(goalHeading);
        if (turns == 0) return isGoalAhead && sideways == 0 ? 0 : 2;
        if (turns == 2) return sideways == 0 && !isGoalAhead ? 4 : 2;

        // a quarter turn takes one bend when the goal is ahead along both headings
        final boolean isGoalAheadOfArrival = goalHeading.dx * dx + goalHeading.dy * dy >= 0;
        return isGoalAhead && isGoalAheadOfArrival ? 1 : 3;
    }

    private void expand(final int state, final double reached) {
        final int columns = grid.columnCount();
        final int vertex = state / HEADINGS;
        final int column = vertex % columns;
        final int row = vertex / columns;
        final Direction heading = Direction.ALL.get(state % HEADINGS);

        for (int k = 0; k < HEADINGS; k++) {
            final Direction next = Direction.ALL.get(k);
            if (heading.quarterTurnsTo(next) == 2) continue;

            // the neighbour in the grid, and the grid edge to the neighbour
            final int nextColumn = column + next.dx;
            final int nextRow = row + next.dy;
            if (nextColumn < 0 || nextRow < 0 || nextColumn >= columns || nextRow >= grid.rowCount()) continue;
            final int nextVertex = nextRow * columns + nextColumn;
            if (grid.isBlocked(nextVertex) && nextVertex != goalVertex) continue;
            final boolean isEdgeBlocked = switch (next) {
                case EAST -> grid.isEastBlocked(vertex);
                case WEST -> grid.isEastBlocked(nextVertex);
                case SOUTH -> grid.isSouthBlocked(vertex);
                case NORTH -> grid.isSouthBlocked(nextVertex);
            };
            if (isEdgeBlocked) continue;

            // the weighted length of the step, and a turn penalty on a bend
            final double length = next.dx == 0
                ? Math.abs(grid.rowY(nextRow) - grid.rowY(row)) * grid.columnWeight(column)
                : Math.abs(grid.columnX(nextColumn) - grid.columnX(column)) * grid.rowWeight(row);
            final double nextCost = reached + length + (next == heading ? 0 : turnPenalty);
            final int nextState = nextVertex * HEADINGS + next.ordinal();
            if (nextCost >= cost[nextState]) continue;

            cost[nextState] = nextCost;
            cameFrom[nextState] = state;
            heap.push(nextCost + estimate(nextState), nextState);
        }
    }

    private IntList tracePath(final int goalState) {
        int length = 0;
        for (int state = goalState; state != -1; state = cameFrom[state]) length++;

        final int[] vertices = new int[length];
        for (int state = goalState; state != -1; state = cameFrom[state]) vertices[--length] = state / HEADINGS;
        return IntArrayList.wrap(vertices);
    }

    /** A binary min-heap of packed states keyed by estimated total cost. */
    private static final class StateHeap {

        private double[] keys = new double[256];
        private int[] states = new int[256];
        private int size;

        private void push(final double key, final int state) {
            if (size == keys.length) {
                keys = Arrays.copyOf(keys, size * 2);
                states = Arrays.copyOf(states, size * 2);
            }

            // sift the new key up from the end
            int slot = size++;
            while (slot > 0) {
                final int parent = (slot - 1) / 2;
                if (keys[parent] <= key) break;
                keys[slot] = keys[parent];
                states[slot] = states[parent];
                slot = parent;
            }
            keys[slot] = key;
            states[slot] = state;
        }

        private int pop() {
            final int top = states[0];
            final double lastKey = keys[--size];
            final int lastState = states[size];

            // sift the last key down from the top
            int slot = 0;
            while (true) {
                int child = 2 * slot + 1;
                if (child >= size) break;
                if (child + 1 < size && keys[child + 1] < keys[child]) child++;
                if (keys[child] >= lastKey) break;
                keys[slot] = keys[child];
                states[slot] = states[child];
                slot = child;
            }
            keys[slot] = lastKey;
            states[slot] = lastState;
            return top;
        }
    }
}
