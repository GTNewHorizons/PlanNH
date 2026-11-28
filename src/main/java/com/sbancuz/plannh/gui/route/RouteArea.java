package com.sbancuz.plannh.gui.route;

import java.util.List;

import com.cleanroommc.modularui.api.GuiAxis;
import com.cleanroommc.modularui.widget.sizer.Area;

/** {@code RouteArea} adds the overlap test of the router to {@link Area}. */
public final class RouteArea extends Area {

    private static final List<GuiAxis> AXES = List.of(GuiAxis.X, GuiAxis.Y);

    public RouteArea(final Area area) {
        super(area);
    }

    public boolean overlapsInterior(final Area query) {
        for (int k = 0; k < AXES.size(); k++) {
            final GuiAxis axis = AXES.get(k);
            final int low = query.getPoint(axis);
            final int high = query.getEndPoint(axis);

            // a query of zero width or height is a line, and overlaps when the line lies inside the area
            final boolean overlaps = low == high ? low > getPoint(axis) && low < getEndPoint(axis)
                : high > getPoint(axis) && low < getEndPoint(axis);
            if (!overlaps) return false;
        }
        return true;
    }

    public boolean isTouching(final Area other) {
        return x <= other.ex() && other.x <= ex() && y <= other.ey() && other.y <= ey();
    }
}
