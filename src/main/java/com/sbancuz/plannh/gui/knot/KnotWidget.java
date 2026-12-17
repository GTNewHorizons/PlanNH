package com.sbancuz.plannh.gui.knot;

import java.util.List;
import java.util.SortedMap;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.item.ItemStack;

import org.jetbrains.annotations.NotNull;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.api.widget.IWidget;
import com.cleanroommc.modularui.api.widget.Interactable;
import com.cleanroommc.modularui.utils.Color;
import com.cleanroommc.modularui.widget.sizer.Area;
import com.sbancuz.plannh.data.flowchart.Edge;
import com.sbancuz.plannh.data.flowchart.Graph;
import com.sbancuz.plannh.data.flowchart.Knot;
import com.sbancuz.plannh.data.flowchart.Node;
import com.sbancuz.plannh.data.flowchart.Plan;
import com.sbancuz.plannh.data.flowchart.Port;
import com.sbancuz.plannh.data.flowchart.balancer.BalanceResult;
import com.sbancuz.plannh.data.flowchart.balancer.PortRef;
import com.sbancuz.plannh.gui.CanvasWidget;
import com.sbancuz.plannh.gui.GuiHelper;
import com.sbancuz.plannh.gui.GuiHelper.RateUnit;
import com.sbancuz.plannh.gui.LangScope;
import com.sbancuz.plannh.gui.PlannhColors;
import com.sbancuz.plannh.gui.common.DoubleClick;
import com.sbancuz.plannh.gui.common.FlowchartWidget;
import com.sbancuz.plannh.gui.edge.ArrowLayer;
import com.sbancuz.plannh.gui.group.GroupWidget;
import com.sbancuz.plannh.gui.node.NodeWidget;
import com.sbancuz.plannh.gui.node.PortWidget;
import com.sbancuz.plannh.gui.tooltips.TooltipBuilder;
import com.sbancuz.plannh.gui.tooltips.TooltipBuilder.Modifier;
import com.sbancuz.plannh.gui.tooltips.TooltipTheme;

import lombok.Getter;

/**
 * {@code KnotWidget} is the badge of a {@link Knot} on the canvas: a nail knot in a rope that has the colour and the
 * width of the arrows. {@link ArrowLayer} routes an arrow from each output port of the knot into the west end of the
 * rope, and from the east end to each input port. The player drags from the badge to draw an arrow to a port, and
 * Shift-drags the badge to move the badge.
 */
public final class KnotWidget extends FlowchartWidget<KnotWidget, Knot> {

    private static final LangScope KNOT = LangScope.ROOT.child("gui.knot");
    public static final int ROPE_WIDTH = 32;
    public static final int ROPE_HEIGHT = 24;
    public static final int ROPE_END_Y = ROPE_HEIGHT / 2;
    private static final float ONE_SIDED_ALPHA = 0.4f;

    private final RopeDrawable rope;
    @Getter
    private int ropeColor = PlannhColors.OUTLINE_DARK.getColor();
    private DropTint dropTint = DropTint.NONE;
    private final DoubleClick doubleClick = new DoubleClick();
    private boolean isDrawingArrow;
    private @Nullable PortWidget arrowTarget;

    private @Nullable Graph builtGraph;
    private long builtVersion = -1;

    public KnotWidget(final CanvasWidget canvas, final Knot knot) {
        super(canvas, knot);
        name("knot");
        size(ROPE_WIDTH, ROPE_HEIGHT);

        rope = new RopeDrawable(
            canvas.getArrows()
                .getStyle());
        background(rope);
        tooltipBuilder(TooltipBuilder.build(KNOT, this::writeTooltip)).tooltipAutoUpdate(true);
    }

    /** Take the style of the arrows, and rebuild the colour of the rope when the chart changed. */
    @Override
    public void onUpdate() {
        super.onUpdate();
        if (!(getContext().getTopHovered() == this && getContext().hasDraggable())) setDropTint(DropTint.NONE);
        rope.style(
            canvas.getArrows()
                .getStyle());
        final Graph graph = canvas.getGraph();
        if (graph == builtGraph && graph.getVersion() == builtVersion) return;

        builtGraph = graph;
        builtVersion = graph.getVersion();

        // the ports of a knot have one item
        final Port<?> first = findFirstPort();
        final int color = first == null ? PlannhColors.OUTLINE_DARK.getColor() : first.getArrowColor();
        final boolean isOneSided = countPorts(true) == 0 || countPorts(false) == 0;
        ropeColor = isOneSided ? Color.withAlpha(color, ONE_SIDED_ALPHA) : color;
        tintRope();
    }

    public void setDropTint(final DropTint dropTint) {
        if (this.dropTint == dropTint) return;

        this.dropTint = dropTint;
        tintRope();
    }

    private void tintRope() {
        final int color = switch (dropTint) {
            case NONE -> ropeColor;
            case FITS -> PlannhColors.TEXT.getColor();
            case REFUSED -> PlannhColors.WARNING.getColor();
        };
        final int outline = PlannhColors.outlineFor(color);
        rope.colors(color, Color.withAlpha(outline, Color.getAlpha(color)));
    }

    /**
     * Return whether the knot can take {@code port}. The knot takes a port only when a port of the knot has a widget.
     */
    public boolean accepts(final PortWidget port) {
        final Port<?> first = findFirstPort();
        return first != null && port.canTie(first);
    }

    private @Nullable Port<?> findFirstPort() {
        for (final PortRef ref : data.getPorts()) {
            final Port<?> port = findPort(ref);
            if (port != null) return port;
        }
        return null;
    }

    private @Nullable Port<?> findPort(final PortRef ref) {
        final NodeWidget node = canvas.getNodeWidgets()
            .get(ref.nodeId());
        if (node == null) return null;

        final Node data = node.getData();
        final List<Port<?>> ports = ref.input() ? data.getInputs() : data.getOutputs();
        return ref.portIndex() < ports.size() ? ports.get(ref.portIndex()) : null;
    }

    private int countPorts(final boolean input) {
        int count = 0;
        for (final PortRef ref : data.getPorts()) {
            if (ref.input() == input) count++;
        }
        return count;
    }

    /**
     * Write the item, rate, and count of links. While Alt is down the tooltip has the controls, while Ctrl is down the
     * Ctrl controls, and while Shift is down the machines.
     */
    private void writeTooltip(final TooltipBuilder out) {
        final Port<?> first = findFirstPort();
        if (first == null) return;

        final ItemStack item = first.getAllStacks()
            .getFirst().item;
        if (item != null && item.getItem() != null) out.item(item);
        else out.title(IKey.str(first.getDisplayName()));
        out.detailWhileDown(Modifier.ALT, alt -> alt.hint("hints"));
        out.detailWhileDown(Modifier.CTRL, ctrl -> ctrl.hint("ctrl_hints"));

        final Graph graph = canvas.getGraph();
        final RateUnit unit = Plan.getInstance()
            .getSummary()
            .getRateUnit();
        out.separator();
        if (graph.balance() instanceof BalanceResult.Solved solved) {
            final double perSecond = sumFlowPerSecond(graph, solved);
            out.entry("rate", TooltipTheme.RATE, formatRate(first, perSecond, unit));
            out.ratesInEveryUnit(each -> formatRate(first, perSecond, each));
        } else {
            final String perCraft = first.getType()
                .formatAmount(sumAmountPerCraft());
            out.entry("per_craft", TooltipTheme.RATE, perCraft);
        }
        final int links = graph.listKnotEdges(data)
            .size();
        out.entry("links", TooltipTheme.VALUE, String.valueOf(links));
        out.detailWhileDown(Modifier.SHIFT, shift -> {
            shift.group("inputs", rows -> writeMachines(rows, false));
            shift.group("outputs", rows -> writeMachines(rows, true));
        });
    }

    private double sumFlowPerSecond(final Graph graph, final BalanceResult.Solved solved) {
        double perSecond = 0;
        for (final Edge edge : graph.listKnotEdges(data)) {
            perSecond += solved.auto().edgeFlowsPerSecond.getOrDefault(edge.getId(), 0.0);
        }
        return perSecond;
    }

    private String formatRate(final Port<?> first, final double perSecond, final RateUnit unit) {
        final String amount = first.getType()
            .formatAmount(perSecond * unit.secondsPerUnit);
        return GuiHelper.formatRate(amount, unit);
    }

    /** Sum the amount of the output ports of the knot in one craft of each machine. */
    private double sumAmountPerCraft() {
        double perCraft = 0;
        for (final PortRef ref : data.getPorts()) {
            if (ref.input()) continue;

            final Port<?> port = findPort(ref);
            if (port != null) perCraft += port.getAmount() / (double) port.getAmountPerUnit();
        }
        return perCraft;
    }

    private void writeMachines(final TooltipBuilder rows, final boolean input) {
        for (final PortRef ref : data.getPorts()) {
            final NodeWidget node = ref.input() == input ? canvas.getNodeWidgets()
                .get(ref.nodeId()) : null;
            if (node != null) rows.value(
                TooltipTheme.VALUE,
                node.getData()
                    .getHeader());
        }
    }

    /** Delete the knot and the links of the knot on a Ctrl-double-click. */
    @Override
    public @NotNull Result onMousePressed(final int mouseButton) {
        final boolean isDoubleClick = mouseButton == 0 && doubleClick.completesWithPress();
        if (!(isDoubleClick && Interactable.hasControlDown())) return Result.IGNORE;

        canvas.editKnots(
            () -> canvas.getGraph()
                .deleteKnot(data));
        return Result.SUCCESS;
    }

    /** Start an arrow from the knot on a drag, and move the badge on a Shift-drag. */
    @Override
    public boolean onDragStart(final int mouseButton) {
        isDrawingArrow = !Interactable.hasShiftDown();
        if (!isDrawingArrow) return super.onDragStart(mouseButton);
        return mouseButton == 0 && canvas.isMouseInsideCanvas();
    }

    @Override
    public void onDrag(final int mouseButton, final long timeSinceLastClick) {
        if (!isDrawingArrow) {
            super.onDrag(mouseButton, timeSinceLastClick);
            return;
        }

        arrowTarget = findArrowTarget(getContext().getTopHovered());
        canvas.getArrows()
            .showKnotPreview(this, arrowTarget, canvas.getCanvasMouseX(), canvas.getCanvasMouseY());
    }

    /** Return the port under the mouse when {@link #accepts} is true for the port, and the port isn't in the knot. */
    private @Nullable PortWidget findArrowTarget(@Nullable final IWidget hovered) {
        if (!(hovered instanceof PortWidget port && accepts(port))) return null;
        return data.getPorts()
            .contains(port.getRef()) ? null : port;
    }

    /** Tie the port at the end of an arrow from the badge into the knot. Untie the knot when Ctrl is down. */
    @Override
    public void onDragEnd(final boolean successful) {
        if (!isDrawingArrow) {
            super.onDragEnd(successful);
            return;
        }

        canvas.getArrows()
            .hidePreview();
        final PortWidget target = arrowTarget;
        arrowTarget = null;
        if (!successful) return;

        final Graph graph = canvas.getGraph();
        if (target != null) canvas.tieKnot(data, List.of(target.getRef()), data.getX(), data.getY());
        else if (Interactable.hasControlDown()) canvas.editKnots(() -> graph.untieKnot(data));
    }

    /** A moved badge can overlap a group. An arrow from the badge ends on a port, or anywhere when Ctrl is down. */
    @Override
    public boolean canDropHere(final int x, final int y, @Nullable final IWidget widget) {
        if (isDrawingArrow) return findArrowTarget(widget) != null || Interactable.hasControlDown();

        final Area dropArea = getPositionedArea();
        for (final FlowchartWidget<?, ?> other : canvas.getFlowchartWidgets()
            .values()) {
            final boolean isBlocking = other != this && !(other instanceof GroupWidget<?>);
            if (isBlocking && other.getArea()
                .intersects(dropArea)) return false;
        }
        return canvas.isMouseInsideCanvas();
    }

    @Override
    protected SortedMap<UUID, Knot> getDefaultContainer() {
        return canvas.getGraph()
            .getKnots();
    }

    @Override
    public boolean isObstacle() {
        return true;
    }

    /** The colour of the rope while a dragged port is over the badge. */
    public enum DropTint {
        NONE,
        FITS,
        REFUSED
    }
}
