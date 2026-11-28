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
    private final int headLength;

    // the paths from the icons are under the routes, the routes under the junction dots, and the dots under the slots
    private final NetLayer escapes = new NetLayer("arrow.focus.escapes", NetWidget.Shown.DIMMED_LINES);
    private final NetLayer routes = new NetLayer("arrow.focus.routes", NetWidget.Shown.LINES);
    private final NetLayer dots = new NetLayer("arrow.focus.dots", NetWidget.Shown.DOTS);
    private final ParentWidget<?> slotLayer = new ParentWidget<>().name("arrow.focus.slots")
        .pos(0, 0)
        .size(0, 0);
    private final List<PartWidget> slots = new ArrayList<>();

    public FocusOverlay(final ArrowLayer layer, final int headLength) {
        this.layer = layer;
        this.headLength = headLength;
        name("arrow.focus");
        pos(0, 0);
        size(0, 0);
        child(escapes.parent);
        child(routes.parent);
        child(dots.parent);
        child(slotLayer);
    }

    /** Show each of {@code nets} in the colour of the net, and light {@code slotBoxes}, the slots of the icons. */
    public void show(final List<FocusedNet> nets, final List<Area> slotBoxes) {
        for (int k = 0; k < nets.size(); k++) {
            final FocusedNet net = nets.get(k);
            escapes.widgetAt(k)
                .show(net.escapeParts(), net.fill());
            routes.widgetAt(k)
                .show(net.routeParts(), net.fill());
            dots.widgetAt(k)
                .show(net.routeParts(), net.fill());
        }
        escapes.hideFrom(nets.size());
        routes.hideFrom(nets.size());
        dots.hideFrom(nets.size());

        // one lit widget per slot
        final IDrawable light = new Rectangle().color(PlannhColors.HIGHLIGHT.getColor());
        for (int k = 0; k < slotBoxes.size(); k++) {
            if (k == slots.size()) {
                final PartWidget slot = new PartWidget(layer, false);
                slots.add(slot);
                slotLayer.child(slot);
            }
            final PartWidget slot = slots.get(k);
            slot.setEnabled(true);
            slot.show(null, slotBoxes.get(k), light);
        }
        for (int k = slotBoxes.size(); k < slots.size(); k++) slots.get(k)
            .setEnabled(false);
        setEnabled(true);
    }

    /**
     * The focused edges of one net. {@code escapeParts} are the paths from the icons of the edges to the pins.
     * {@code fill} is the colour of the net.
     */
    public record FocusedNet(NetParts routeParts, NetParts escapeParts, int fill) {}

    /**
     * The widgets of one kind of the parts of the focused nets. The widget {@code k} has the parts of the net
     * {@code k}.
     */
    private final class NetLayer {

        private final ParentWidget<?> parent;
        private final NetWidget.Shown shown;
        private final List<NetWidget> widgets = new ArrayList<>();

        private NetLayer(final String name, final NetWidget.Shown shown) {
            this.parent = new ParentWidget<>().name(name)
                .pos(0, 0)
                .size(0, 0);
            this.shown = shown;
        }

        /** @return the widget {@code k}, enabled */
        private NetWidget widgetAt(final int k) {
            if (k == widgets.size()) {
                final NetWidget widget = new NetWidget(layer, NetWidget.OVERLAY, headLength, shown);
                widgets.add(widget);
                parent.child(widget);
            }
            final NetWidget widget = widgets.get(k);
            widget.setEnabled(true);
            return widget;
        }

        private void hideFrom(final int count) {
            for (int k = count; k < widgets.size(); k++) widgets.get(k)
                .setEnabled(false);
        }
    }
}
