package com.sbancuz.plannh.gui.route;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import org.junit.jupiter.api.Test;

import com.cleanroommc.modularui.widget.sizer.Area;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntList;

/** Routes from {@link GridSearch} over a {@link SparseGrid}. The scenes are seeded random scenes and boundary cases. */
public final class GridSearchTest {

    private static final double TURN = 30;
    private static final int SCENES = 300;

    @Test
    public void routeStaysOutOfEveryObstacle() {
        final Random random = new Random(7);
        for (int scene = 0; scene < SCENES; scene++) {
            final Scene generated = randomScene(random);
            final List<int[]> route = generated.route();
            if (route == null) continue;

            assertEquals(generated.startX, route.get(0)[0], "scene " + scene);
            assertEquals(generated.goalX, route.get(route.size() - 1)[0], "scene " + scene);
            for (int k = 0; k + 1 < route.size(); k++) {
                final int[] a = route.get(k);
                final int[] b = route.get(k + 1);
                assertTrue(a[0] == b[0] || a[1] == b[1], "scene " + scene + " has a diagonal step");
                assertTrue(generated.index.isSegmentClear(a[0], a[1], b[0], b[1]), "scene " + scene);
            }
        }
    }

    @Test
    public void routeCostsNoMoreThanAnyClearZigzag() {
        final Random random = new Random(11);
        for (int scene = 0; scene < SCENES; scene++) {
            final Scene generated = randomScene(random);
            final List<int[]> route = generated.route();

            // zigzag east, then south or north, then east. The vertical leg is a grid column between the terminals
            for (int column = 0; column < generated.grid.columnCount(); column++) {
                final int x = generated.grid.columnX(column);
                if (x < generated.startX || x > generated.goalX) continue;

                final List<int[]> zigzag = List.of(
                    new int[] { generated.startX, generated.startY },
                    new int[] { x, generated.startY },
                    new int[] { x, generated.goalY },
                    new int[] { generated.goalX, generated.goalY });
                if (!generated.isClear(zigzag)) continue;

                assertNotNull(route, "scene " + scene + " has a clear zigzag but no route");
                assertTrue(cost(route) <= cost(zigzag) + 1e-6, "scene " + scene + " beats the search at x=" + x);
            }
        }
    }

    @Test
    public void alignedTerminalsGetAStraightRoute() {
        final Scene scene = new Scene(List.of(), 0, 0, 200, 0);
        final List<int[]> route = scene.route();

        assertNotNull(route);
        assertEquals(0, bends(route));
    }

    @Test
    public void goalBehindTheStartNeedsFourBends() {
        final Scene scene = new Scene(List.of(), 200, 0, 0, 0);
        final List<int[]> route = scene.route();

        assertNotNull(route);
        assertEquals(4, bends(route));
    }

    @Test
    public void enclosedGoalIsUnreachable() {
        final List<Area> walls = List.of(
            new Area(80, -60, 120, 20),
            new Area(80, 40, 120, 20),
            new Area(80, -60, 20, 120),
            new Area(180, -60, 20, 120));
        final Scene scene = new Scene(walls, 0, 0, 140, 0);

        assertNull(scene.route());
    }

    private Scene randomScene(final Random random) {
        final List<Area> obstacles = new ArrayList<>();
        for (int k = 0; k < 2 + random.nextInt(10); k++) {
            final Area candidate = new Area(
                random.nextInt(600),
                random.nextInt(400),
                20 + random.nextInt(120),
                20 + random.nextInt(100));
            if (obstacles.stream()
                .noneMatch(other -> other.intersects(candidate))) obstacles.add(candidate);
        }

        // terminals stay outside every obstacle
        while (true) {
            final int startX = random.nextInt(700);
            final int startY = random.nextInt(500);
            final int goalX = random.nextInt(700);
            final int goalY = random.nextInt(500);
            final AreaIndex index = new AreaIndex(obstacles, 0);
            if (index.isSegmentClear(startX, startY, startX, startY)
                && index.isSegmentClear(goalX, goalY, goalX, goalY)) {
                return new Scene(obstacles, startX, startY, goalX, goalY);
            }
        }
    }

    /** Route length, plus a bend penalty for each bend and for each quarter turn off east at the goal. */
    private double cost(final List<int[]> route) {
        double total = 0;
        for (int k = 0; k + 1 < route.size(); k++) {
            total += Math.abs(route.get(k + 1)[0] - route.get(k)[0]) + Math.abs(route.get(k + 1)[1] - route.get(k)[1]);
        }
        return total + TURN * bends(route);
    }

    /** Bends of a route that leaves and arrives heading east. */
    private int bends(final List<int[]> route) {
        final List<int[]> headings = new ArrayList<>();
        headings.add(new int[] { 1, 0 });
        for (int k = 0; k + 1 < route.size(); k++) {
            final int dx = Integer.signum(route.get(k + 1)[0] - route.get(k)[0]);
            final int dy = Integer.signum(route.get(k + 1)[1] - route.get(k)[1]);
            if (dx != 0 || dy != 0) headings.add(new int[] { dx, dy });
        }
        headings.add(new int[] { 1, 0 });

        int count = 0;
        for (int k = 0; k + 1 < headings.size(); k++) {
            final int[] a = headings.get(k);
            final int[] b = headings.get(k + 1);
            if (a[0] == b[0] && a[1] == b[1]) continue;
            count += a[0] == -b[0] && a[1] == -b[1] ? 2 : 1;
        }
        return count;
    }

    /** One search from a start heading east to a goal arriving east. The frame covers both terminals and a margin. */
    private static final class Scene {

        private final AreaIndex index;
        private final SparseGrid grid = new SparseGrid(0);
        private final int startX;
        private final int startY;
        private final int goalX;
        private final int goalY;

        private Scene(final List<Area> obstacles, final int startX, final int startY, final int goalX,
            final int goalY) {
            this.index = new AreaIndex(obstacles, 0);
            this.startX = startX;
            this.startY = startY;
            this.goalX = goalX;
            this.goalY = goalY;

            final int MARGIN = 200;
            final Area frame = new Area(-MARGIN, -MARGIN, 700 + 2 * MARGIN, 500 + 2 * MARGIN);
            assertTrue(grid.build(frame, index, IntArrayList.of(startX, startY, goalX, goalY)));
        }

        private List<int[]> route() {
            final int start = grid.vertexAt(startX, startY);
            final int goal = grid.vertexAt(goalX, goalY);
            final IntList seeds = IntArrayList.of(start * GridSearch.HEADINGS + Direction.EAST.ordinal());
            final IntList vertices = new GridSearch(TURN).search(grid, seeds, goal, Direction.EAST);
            if (vertices == null) return null;

            final List<int[]> points = new ArrayList<>();
            for (int k = 0; k < vertices.size(); k++) {
                final int vertex = vertices.getInt(k);
                points.add(
                    new int[] { grid.columnX(vertex % grid.columnCount()), grid.rowY(vertex / grid.columnCount()) });
            }
            return points;
        }

        private boolean isClear(final List<int[]> route) {
            for (int k = 0; k + 1 < route.size(); k++) {
                final int[] a = route.get(k);
                final int[] b = route.get(k + 1);
                if (!index.isSegmentClear(a[0], a[1], b[0], b[1])) return false;
            }
            return true;
        }
    }
}
