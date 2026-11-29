package com.sbancuz.plannh.gui.edge;

import javax.annotation.Nullable;

import org.jetbrains.annotations.NotNull;

import com.cleanroommc.modularui.api.drawable.IDrawable;
import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.api.widget.Interactable;
import com.cleanroommc.modularui.screen.RichTooltip;
import com.cleanroommc.modularui.widget.Widget;
import com.cleanroommc.modularui.widget.sizer.Area;
import com.sbancuz.plannh.api.PlanAPI;
import com.sbancuz.plannh.gui.node.PortWidget;
import com.sbancuz.plannh.gui.route.ArrowPart;

import it.unimi.dsi.fastutil.ints.IntList;
import lombok.Getter;

/**
 * The widget of one {@link ArrowPart}. A left click on a part of one edge removes the edge. A trunk belongs to more
 * than one edge, so a left click on a trunk doesn't remove an edge. The player gets a message with the number of edges
 * on the trunk instead.
 *
 * <p>
 * A widget that isn't interactive is drawn over the nodes. Such a widget is a part of the edges under the mouse or of
 * the preview, and the mouse passes through the widget to the widgets below.
 */
public final class PartWidget extends Widget<PartWidget> implements Interactable {

    private final ArrowLayer layer;
    private final boolean isInteractive;
    @Getter
    private @Nullable ArrowPart part;
    private final Area placed = new Area();

    public PartWidget(final ArrowLayer layer, final boolean isInteractive) {
        this.layer = layer;
        this.isInteractive = isInteractive;
        name("arrow.part");
        if (isInteractive) tooltipBuilder(this::writeTooltip).tooltipAutoUpdate(true);
    }

    /**
     * Show {@code shownPart} in {@code box}. {@code layers} are drawn from the bottom up. {@code shownPart} is null for
     * a widget that isn't a part of a net, such as the light over the slot of an icon.
     */
    public void show(@Nullable final ArrowPart shownPart, final Area box, final IDrawable... layers) {
        part = shownPart;
        placed.set(box.x, box.y, box.w(), box.h());
        // `drawTree()` of MUI2 calls `drawBackground()` on each child before the layout of any child, and
        // `drawOverlay()` after the layout. Draw the part as an overlay
        overlay(layers);
        pos(box.x, box.y);
        size(box.w(), box.h());
        markTooltipDirty();
    }

    public boolean isPlacedAt(final Area box) {
        return placed.x == box.x && placed.y == box.y && placed.w() == box.w() && placed.h() == box.h();
    }

    /** The tooltip of the output port of the arrow, then the click hint. The edges of a net share the output. */
    private void writeTooltip(final RichTooltip tooltip) {
        if (part == null) return;

        final IntList edgeIds = part.edgeIds();
        final PortWidget source = layer.sourcePortOf(edgeIds.getInt(0));
        if (source != null) source.writeTooltip(tooltip);

        final int edgeCount = edgeIds.size();
        tooltip.addLine(
            part.isTrunk() ? IKey.lang("plannh.gui.arrow.shared", edgeCount) : IKey.lang("plannh.gui.arrow.remove"));
    }

    @Override
    public @NotNull Result onMousePressed(final int mouseButton) {
        if (!(mouseButton == 0 && isInteractive && part != null)) return Result.IGNORE;

        if (part.isTrunk()) PlanAPI.showMessage(
            "plannh.gui.arrow.shared",
            part.edgeIds()
                .size());
        else layer.removeEdge(
            part.edgeIds()
                .getInt(0));
        return Result.SUCCESS;
    }

    @Override
    public boolean canHover() {
        return isInteractive && !getContext().hasDraggable();
    }
}
