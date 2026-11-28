package com.sbancuz.plannh.gui.route;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntPredicate;

import com.cleanroommc.modularui.widget.sizer.Area;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntList;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;

/**
 * A spatial hash of padded nodes for overlap queries. The id of an area is the position of the node in the source list.
 * The constructor copies the nodes, and the index doesn't change after construction, so threads may share the index.
 * Callers must not change an area that {@link #get} returns.
 */
public final class AreaIndex {

    private static final int CELL_SIZE = 128;

    /** The padding on each side of each node. */
    public final int clearance;
    private final List<RouteArea> areas = new ArrayList<>();
    private final Long2ObjectMap<IntList> cells = new Long2ObjectOpenHashMap<>();

    public AreaIndex(final List<Area> nodes, final int clearance) {
        this.clearance = clearance;
        for (int id = 0; id < nodes.size(); id++) {
            final RouteArea area = new RouteArea(nodes.get(id));
            area.expand(clearance);
            areas.add(area);
            for (int cx = Math.floorDiv(area.x(), CELL_SIZE); cx <= Math.floorDiv(area.ex(), CELL_SIZE); cx++) {
                for (int cy = Math.floorDiv(area.y(), CELL_SIZE); cy <= Math.floorDiv(area.ey(), CELL_SIZE); cy++) {
                    cells.computeIfAbsent(cellKey(cx, cy), key -> new IntArrayList())
                        .add(id);
                }
            }
        }
    }

    public Area get(final int id) {
        return areas.get(id);
    }

    public int size() {
        return areas.size();
    }

    /**
     * Whether {@code line} stays out of the interior of each area. The terminals are inside the padding of the nodes of
     * the terminals, so {@code isRouteClear()} skips the first and the last {@link #clearance} of the line.
     */
    public boolean isRouteClear(final Polyline line) {
        final int last = line.size() - 1;
        for (int k = 0; k < last; k++) {
            final int ax = k == 0 ? line.x(k) + clearance : line.x(k);
            final int bx = k + 1 == last ? line.x(k + 1) - clearance : line.x(k + 1);
            if (!isSegmentClear(ax, line.y(k), bx, line.y(k + 1))) return false;
        }
        return true;
    }

    /** Whether the axis-parallel segment from (ax, ay) to (bx, by) stays out of the interior of every area. */
    public boolean isSegmentClear(final int ax, final int ay, final int bx, final int by) {
        final int x = Math.min(ax, bx);
        final int y = Math.min(ay, by);
        final Area segment = new Area(x, y, Math.max(ax, bx) - x, Math.max(ay, by) - y);
        return findOverlapping(segment, id -> true) < 0;
    }

    /**
     * Visit each area whose interior overlaps {@code query} once, until {@code stop} returns true. The visit order
     * isn't fixed. {@link RouteArea#overlapsInterior} has the overlap test.
     *
     * @return the id of the area that stopped the visit, or -1 when {@code stop} returned false for each area
     */
    public int findOverlapping(final Area query, final IntPredicate stop) {
        for (int cx = Math.floorDiv(query.x(), CELL_SIZE); cx <= Math.floorDiv(query.ex(), CELL_SIZE); cx++) {
            for (int cy = Math.floorDiv(query.y(), CELL_SIZE); cy <= Math.floorDiv(query.ey(), CELL_SIZE); cy++) {
                final IntList ids = cells.get(cellKey(cx, cy));
                if (ids == null) continue;

                for (int k = 0; k < ids.size(); k++) {
                    final int id = ids.getInt(k);
                    final RouteArea area = areas.get(id);
                    if (!area.overlapsInterior(query)) continue;

                    // an area spans several cells. Visit the area only from the cell of the low corner of the overlap
                    final int ownerX = Math.floorDiv(Math.max(area.x(), query.x()), CELL_SIZE);
                    final int ownerY = Math.floorDiv(Math.max(area.y(), query.y()), CELL_SIZE);
                    if (ownerX == cx && ownerY == cy && stop.test(id)) return id;
                }
            }
        }
        return -1;
    }

    private long cellKey(final int cx, final int cy) {
        return ((long) cx << Integer.SIZE) | (cy & 0xFFFF_FFFFL);
    }
}
