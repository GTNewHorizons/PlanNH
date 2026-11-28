package com.sbancuz.plannh.gui.edge;

import java.util.ArrayList;
import java.util.List;

import com.cleanroommc.modularui.api.drawable.IDrawable;
import com.cleanroommc.modularui.drawable.Rectangle;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widget.sizer.Area;
import com.sbancuz.plannh.gui.PlannhColors;
import com.sbancuz.plannh.gui.route.NetParts;

/**
 * The overlay of the edges under the mouse. The overlay is a child of the canvas after the nodes, so the edges are
 * drawn over the nodes. The paths from the icons of the edges to the pins are under the nodes when the edges aren't
 * under the mouse, so these paths are dimmed in the overlay. The slots of the icons are lit.
 */
public final class FocusOverlay extends ParentWidget<FocusOverlay> {

    private final ArrowLayer layer;
    private final NetWidget escapes;
    private final NetWidget routes;
    private final List<PartWidget> slots = new ArrayList<>();

    public FocusOverlay(final ArrowLayer layer, final int headLength) {
        this.layer = layer;
        this.escapes = new NetWidget(layer, NetWidget.OVERLAY, headLength, true);
        this.routes = new NetWidget(layer, NetWidget.OVERLAY, headLength, false);
        name("arrow.focus");
        pos(0, 0);
        size(0, 0);
        child(escapes);
        child(routes);
    }

    /**
     * Show {@code routeParts} in {@code fill}. {@code escapeParts} are the paths from the icons to the pins, and are
     * shown dimmed. {@code slotBoxes} are the slots of the icons.
     */
    public void show(final NetParts routeParts, final NetParts escapeParts, final int fill,
        final List<Area> slotBoxes) {
        escapes.show(escapeParts, fill);
        routes.show(routeParts, fill);

        // one lit widget per slot, and the spare widgets are hidden
        final IDrawable light = new Rectangle().color(PlannhColors.HIGHLIGHT.getColor());
        while (slots.size() < slotBoxes.size()) {
            final PartWidget slot = new PartWidget(layer, false);
            slots.add(slot);
            child(slot);
        }
        for (int k = 0; k < slots.size(); k++) {
            final PartWidget slot = slots.get(k);
            slot.setEnabled(k < slotBoxes.size());
            if (k < slotBoxes.size()) slot.show(null, slotBoxes.get(k), light);
        }
        setEnabled(true);
    }
}
