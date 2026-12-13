package com.sbancuz.plannh.gui.node;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.SortedMap;
import java.util.UUID;
import java.util.function.IntSupplier;

import net.minecraft.client.settings.KeyBinding;
import net.minecraft.item.ItemStack;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import com.cleanroommc.modularui.api.drawable.IDrawable;
import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.api.widget.IDraggable;
import com.cleanroommc.modularui.api.widget.IWidget;
import com.cleanroommc.modularui.api.widget.Interactable;
import com.cleanroommc.modularui.drawable.DynamicDrawable;
import com.cleanroommc.modularui.drawable.Rectangle;
import com.cleanroommc.modularui.screen.RichTooltip;
import com.cleanroommc.modularui.screen.viewport.ModularGuiContext;
import com.cleanroommc.modularui.utils.Alignment;
import com.cleanroommc.modularui.utils.Color;
import com.cleanroommc.modularui.widget.Widget;
import com.cleanroommc.modularui.widget.sizer.Area;
import com.sbancuz.plannh.PlanNH;
import com.sbancuz.plannh.api.PlanAPI;
import com.sbancuz.plannh.data.effect.EffectResult;
import com.sbancuz.plannh.data.flowchart.CellForm;
import com.sbancuz.plannh.data.flowchart.CellPort;
import com.sbancuz.plannh.data.flowchart.Edge;
import com.sbancuz.plannh.data.flowchart.FluidPort;
import com.sbancuz.plannh.data.flowchart.Graph;
import com.sbancuz.plannh.data.flowchart.Knot;
import com.sbancuz.plannh.data.flowchart.Node;
import com.sbancuz.plannh.data.flowchart.Plan;
import com.sbancuz.plannh.data.flowchart.Port;
import com.sbancuz.plannh.data.flowchart.balancer.Balancer;
import com.sbancuz.plannh.data.flowchart.balancer.Numerics;
import com.sbancuz.plannh.data.flowchart.balancer.PortRef;
import com.sbancuz.plannh.data.setting.RateTarget;
import com.sbancuz.plannh.gui.CanvasWidget;
import com.sbancuz.plannh.gui.FlowchartScreen;
import com.sbancuz.plannh.gui.GuiHelper;
import com.sbancuz.plannh.gui.GuiHelper.RateUnit;
import com.sbancuz.plannh.gui.GuiIcon;
import com.sbancuz.plannh.gui.LangScope;
import com.sbancuz.plannh.gui.PlannhColors;
import com.sbancuz.plannh.gui.common.ItemSelectionGrid;
import com.sbancuz.plannh.gui.common.PickerContent;
import com.sbancuz.plannh.gui.edge.PartWidget;
import com.sbancuz.plannh.gui.knot.KnotWidget;
import com.sbancuz.plannh.gui.tooltips.TooltipBuilder;
import com.sbancuz.plannh.gui.tooltips.TooltipBuilder.Modifier;
import com.sbancuz.plannh.gui.tooltips.TooltipTheme;
import com.sbancuz.plannh.mixins.PositionedStackAccessor;

import codechicken.nei.KeyManager;
import codechicken.nei.NEIClientUtils;
import codechicken.nei.PositionedStack;
import codechicken.nei.recipe.GuiCraftingRecipe;
import codechicken.nei.recipe.GuiUsageRecipe;
import it.unimi.dsi.fastutil.ints.IntIntPair;
import lombok.Getter;

public class PortWidget extends Widget<PortWidget> implements Interactable, IDraggable {

    private static final KeyBinding RECIPE_KEY = KeyManager.getKeyBinding("recipe.recipe");
    private static final KeyBinding USAGE_KEY = KeyManager.getKeyBinding("recipe.usage");

    private static final LangScope PORT = LangScope.ROOT.child("gui.node.port");

    // needed for proper positioning of ports
    static final int PORT_OFFSET_X = 1;
    static final int PORT_OFFSET_Y = -1;
    static final int PORT_BORDER = 2;

    private final CanvasWidget canvas;

    private static boolean isCreatingEdge = false;

    // saved, so we can toggle permutation
    private final PositionedStack stack;
    @Getter
    private final PortType portType;
    @Getter
    private final Port<?> port;
    @Getter
    private final IntIntPair index;
    @Getter
    private final Node node;
    /**
     * Which side of the machine this port is on. A {@link PortType} cannot answer it: a catalyst is
     * the same type either way, and the balance keeps inputs and outputs in separate maps.
     */
    @Getter
    private final boolean input;
    @Getter
    private final PortRef ref;

    private final NodeWidget parent;
    @Getter
    private final PortSlot slot;
    private final Map<IntIntPair, PortWidget> siblingPortWidgets;
    private final List<ItemStack> alternatives;
    private boolean inactiveDemand;

    /** The widget over stack {@code index.secondInt()} of port {@code index.firstInt()} of {@code parent}. */
    public PortWidget(NodeWidget parent, IntIntPair index, boolean isInput, PortType portType, int yShift,
        Map<IntIntPair, PortWidget> siblingPortWidgets) {
        this.parent = parent;
        this.index = index;
        this.portType = portType;
        this.input = isInput;
        this.siblingPortWidgets = siblingPortWidgets;

        // One name per port per node, so the debug overlay can say which stack of which port is
        // under the mouse instead of just "port".
        name((isInput ? "port.in." : "port.out.") + index.leftInt() + "." + index.secondInt());

        canvas = parent.getCanvas();
        node = parent.getData();
        port = (isInput ? node.getInputs() : node.getOutputs()).get(index.firstInt());
        ref = new PortRef(node.getId(), index.firstInt(), isInput);
        stack = port.getAllStacks()
            .get(index.secondInt());
        slot = new PortSlot(parent, this, stack);
        alternatives = port.listAlternatives(index.secondInt());

        refreshInactiveState();

        final int INACTIVE_OVERLAY_ALPHA = 0x80;
        final Rectangle inactiveFill = new Rectangle();
        final Rectangle frame = new Rectangle().hollow();
        final Rectangle highlight = new Rectangle();
        final IntSupplier pinColor = () -> portType == PortType.CATALYST ? PlannhColors.OUTLINE_DARK.getColor()
            : port.getPinColor(input);
        background(
            new DynamicDrawable(
                () -> inactiveDemand
                    ? inactiveFill.color(Color.withAlpha(PlannhColors.PORT_INACTIVE.getColor(), INACTIVE_OVERLAY_ALPHA))
                    : IDrawable.EMPTY),
            new DynamicDrawable(
                () -> frame.color(inactiveDemand ? PlannhColors.PORT_INACTIVE.getColor() : pinColor.getAsInt())));
        hoverOverlay(new DynamicDrawable(() -> highlight.color(PlannhColors.HIGHLIGHT.getColor())));
        pos(stack.relx + PORT_OFFSET_X, stack.rely + PORT_OFFSET_Y + yShift);
        size(stack.width + PORT_BORDER, stack.height + PORT_BORDER);

        tooltipBuilder(TooltipBuilder.build(this::writeTooltip));
        tooltipAutoUpdate(true);

        // `Badge.draw()` draws the chance badge in the top left corner. The badge is at half scale when the GUI scale
        // is 2 or more. A gear of 6 pixels in the top right corner then leaves room for a badge of four characters
        if (configurable()) overlay(
            GuiIcon.SETTINGS.asIcon()
                .size(6)
                .alignment(Alignment.TopRight));

        onUpdateListener(w -> {
            refreshInactiveState();
            slot.refresh();
        }, true);
    }

    private void selectConfiguration(@Nullable final ItemStack itemStack) {
        // `canvas.setGraph()` below takes this widget off the screen, and `getScreen()` then throws
        final FlowchartScreen screen = (FlowchartScreen) getScreen();
        screen.getPicker()
            .closePanel();
        parent.commitEdit(() -> {
            // an edge on this port can have an ingredient that the new configuration doesn't accept
            final Graph graph = canvas.getGraph();
            final int portIndex = index.leftInt();
            graph.removeEdges(node.getId(), input, edgeIndex -> edgeIndex == portIndex);

            node.configurePort(input, portIndex, itemStack);

            // `configurePort()` can remove a port that `Port.expand()` added on the other side
            final int otherSideSize = (input ? node.getOutputs() : node.getInputs()).size();
            graph.removeEdges(node.getId(), !input, edgeIndex -> edgeIndex >= otherSideSize);
            // `configurePort()` replaces the port of each `PortWidget` of the node
            canvas.setGraph(graph);
        });
    }

    @Override
    public @NotNull Result onKeyPressed(char typedChar, int keyCode) {
        if (keyCode == RECIPE_KEY.getKeyCode()) {
            GuiCraftingRecipe.openRecipeGui("item", stack.item);
            if (portType.isSupportsEdge() && !portType.isEdgeSource()) canvas.setNeiTransferSource(this);
            return Result.ACCEPT;
        }
        if (keyCode == USAGE_KEY.getKeyCode()) {
            GuiUsageRecipe.openRecipeGui("item", stack.item);
            if (portType.isSupportsEdge() && portType.isEdgeSource()) canvas.setNeiTransferSource(this);
            return Result.ACCEPT;
        }
        return Interactable.super.onKeyPressed(typedChar, keyCode);
    }

    @Override
    public @NotNull Result onMousePressed(int mouseButton) {
        if (mouseButton == 1 && (portType != PortType.CATALYST || configurable())) {
            final FlowchartScreen screen = (FlowchartScreen) getScreen();
            screen.togglePicker(this, this::createPicker);
            return Result.SUCCESS;
        }
        return Result.ACCEPT;
    }

    /** A port that is not consumed gets only the grid of alternatives: a chance and a target don't apply. */
    private PickerContent createPicker() {
        final ItemSelectionGrid grid = configurable()
            ? new ItemSelectionGrid(alternatives, this::selectConfiguration).countChoices(this::formatCellCount)
            : null;
        if (portType == PortType.CATALYST) return grid;
        return new PortPanel(parent, this, grid);
    }

    /**
     * Return the cells in one craft when {@code choice} is the cell of this port's fluid, and {@code null} otherwise.
     */
    private @Nullable String formatCellCount(final ItemStack choice) {
        final FluidPort fluid;
        if (port instanceof CellPort cells) fluid = cells.getSources()
            .getFirst();
        else if (port instanceof FluidPort fluidPort) fluid = fluidPort;
        else return null;

        final CellForm cell = fluid.findCellForm();
        if (cell == null || !choice.isItemEqual(cell.filled())) return null;
        return GuiHelper.formatSlotRate(fluid.getAmount() / (double) cell.litresPerCell());
    }

    public boolean canConnect(PortWidget other) {
        return node.isAvailable() && other.node.isAvailable()
            && portType.canConnect(other.portType)
            && port.canConnect(other.port);
    }

    private boolean configurable() {
        // an output of items has one NEI stack, and only a fluid output has the alternative of cells
        final boolean isItemOutput = portType.edgeSource && !(port instanceof FluidPort || port instanceof CellPort);
        return alternatives.size() > 1 && !isItemOutput;
    }

    /**
     * Write the tooltip of the port. The lang keys of the rows are under {@link #PORT} for any scope of {@code out}.
     */
    public void writeTooltip(final TooltipBuilder out) {
        out.scoped(PORT, rows -> {
            refreshInactiveState();
            final EffectResult tooltipEffect = currentEffect();
            if (stack.item != null && stack.item.getItem() != null) rows.item(stack.item);
            else rows.title(IKey.str(port.getDisplayName()));

            if (portType != PortType.CATALYST || configurable()) {
                rows.detailWhileDown(Modifier.ALT, alt -> alt.hint("configure_hint"));
            }
            if (portType.supportsEdge) rows.detailWhileDown(Modifier.CTRL, ctrl -> ctrl.hint("knot_hint"));
            if (inactiveDemand) rows.text("inactive");
            if (port instanceof CellPort cells && cells.isEmpty()) {
                final List<String> fluidNames = new ArrayList<>();
                for (final FluidPort source : cells.getSources()) fluidNames.add(source.getDisplayName());
                rows.text("empty_cells", String.join(", ", fluidNames));
            }

            writeThroughput(rows, parent.balance(), tooltipEffect);
            port.getType()
                .addTooltip(rows, port.getValue());
        });
    }

    /** The rate, chance and target rows of the tooltip, and with shift the rate in every unit. */
    private void writeThroughput(final TooltipBuilder out, final @Nullable Balancer.NodeBalance balance,
        final @Nullable EffectResult effect) {
        if (effect == null || portType == PortType.CATALYST) return;
        final int portIndex = index.leftInt();
        final double perCycle = perCycle(balance);
        final RateUnit unit = Plan.getInstance()
            .getSummary()
            .getRateUnit();

        out.separator();
        if (perCycle > 0) out.entry("rate", TooltipTheme.RATE, rateText(perCycle, balance.durationPerOp(), unit));
        if (perCycle > 0 && port instanceof CellPort cells && !cells.isEmpty()) {
            final double cellsPerSecond = perCycle * Numerics.TICKS_PER_SECOND / balance.durationPerOp();
            final double tanks = cellsPerSecond / CellForm.TANK_CELLS_PER_SECOND;
            final IKey load = PORT
                .lang("tank_load.cells", GuiHelper.formatCount(cellsPerSecond), CellForm.TANK_CELLS_PER_SECOND);
            out.entry("tank_load", tanks > 1 ? TooltipTheme.CAUTION : TooltipTheme.RATE, load);
            if (tanks > 1) out.line(TooltipTheme.CAUTION, PORT.lang("tank_load.tanks", (long) Math.ceil(tanks)));
        }
        final float chance = (float) effect.multiplier(input, portIndex);
        out.entry(
            input ? "chance.consume" : "chance.produce",
            TooltipTheme.TUNABLE,
            NEIClientUtils.formatChance(chance));

        // the rate target of the port, marked met or overshot
        final RateTarget rates = node.getMachineConfig()
            .getRates();
        final double target = input || !parent.isRateTargeted() ? 0 : rates.rate(portIndex);
        if (target > 0) {
            final String amount = port.getType()
                .formatAmount(target * unit.secondsPerUnit);
            out.entry("target", TooltipTheme.RATE, GuiHelper.formatRate(amount, unit));
        }
        final TargetMark mark = slot.getRateTarget();
        if (mark != null) out.line(mark.getRole(), IKey.lang(mark.getLangKey()));

        if (perCycle > 0) out.ratesInEveryUnit(each -> rateText(perCycle, balance.durationPerOp(), each));
    }

    public double perCycle(final @Nullable Balancer.NodeBalance balance) {
        if (balance == null || balance.durationPerOp() <= 0) return 0;

        final Double perCycle = (input ? balance.effectiveInputs() : balance.effectiveOutputs()).get(index.leftInt());
        return perCycle == null ? 0 : perCycle;
    }

    private String rateText(final double perCycle, final int duration, final RateUnit unit) {
        final String amount = port.getType()
            .formatAmount(unit.convertCycleAmount(perCycle, duration));
        return GuiHelper.formatRate(amount, unit);
    }

    private boolean configuredInactiveDemand() {
        if (!input || portType != PortType.INPUT) return false;
        final EffectResult current = currentEffect();
        return current != null && current.multiplier(true, index.leftInt()) == 0d;
    }

    private @Nullable EffectResult currentEffect() {
        return parent.effectSnapshot();
    }

    private void refreshInactiveState() {
        final boolean next = configuredInactiveDemand();
        if (next == inactiveDemand) return;
        inactiveDemand = next;
        markTooltipDirty();
    }

    public static int portRight(final PositionedStack stack) {
        return stack.relx + PORT_OFFSET_X + stack.width + PORT_BORDER;
    }

    public static int portBottom(final PositionedStack stack, final int yShift) {
        return stack.rely + PORT_OFFSET_Y + yShift + stack.height + PORT_BORDER;
    }

    @Override
    public boolean onDragStart(int button) {
        if (button != 0 || !portType.supportsEdge) return false;
        final FlowchartScreen screen = (FlowchartScreen) getScreen();
        if (screen.getPicker()
            .isPanelOpen()) return false;
        return true;
    }

    @Override
    public void onDragEnd(boolean successful) {
        canvas.getArrows()
            .hidePreview();
        final Knot knot = successful ? findTieKnot(getContext().getTopHovered()) : null;
        if (knot != null) {
            canvas.tieKnot(knot, List.of(getRef()), canvas.getCanvasMouseX(), canvas.getCanvasMouseY());
            return;
        }

        if (successful) {
            PortWidget source;
            PortWidget target;
            if (portType.edgeSource) {
                source = this;
                target = (PortWidget) getContext().getTopHovered();
            } else {
                source = (PortWidget) getContext().getTopHovered();
                target = this;
            }

            if (source == null || target == null) {
                PlanNH.LOG.warn("Edge creation unsuccessful: ports were null");
                return;
            }

            PlanAPI.recordEdit(canvas.getGraph(), () -> addArrow(canvas, source, target));
            PlanAPI.save();
        }
    }

    public static void addArrow(CanvasWidget canvas, PortWidget source, PortWidget target) {
        if (!source.canConnect(target)) return;
        if (canvas.getNodeWidgets()
            .get(source.node.getId()) != source.parent
            || canvas.getNodeWidgets()
                .get(target.node.getId()) != target.parent) {
            PlanAPI.showMessage("plannh.error.connection");
            return;
        }

        final SortedMap<UUID, Edge> edges = canvas.getGraph()
            .getEdges();
        final List<Edge> replaced = edges.values()
            .stream()
            .filter(
                edge -> edge.getSourceOutputIndex()
                    .leftInt() == source.index.leftInt() && edge.getSourceNodeId()
                        .equals(source.node.getId())
                    && edge.getTargetInputIndex()
                        .leftInt() == target.index.leftInt()
                    && edge.getTargetNodeId()
                        .equals(target.node.getId()))
            .toList();
        final Edge edge = new Edge(source, target);
        final boolean picksTarget = ((PositionedStackAccessor) target.stack).getPermutated() && target.configurable();
        if (picksTarget) target.node.configurePort(true, target.index.leftInt(), source.stack.item);

        for (final Edge old : replaced) canvas.getGraph()
            .removeEdge(old.getId());
        canvas.getGraph()
            .addEdge(edge);
        // `configurePort()` replaces the port of each `PortWidget` of the target node
        if (picksTarget) canvas.setGraph(canvas.getGraph());
    }

    @Override
    public void onDrag(int mouseButton, long timeSinceLastClick) {
        final IWidget hovered = getContext().getTopHovered();
        if (hovered instanceof KnotWidget badge) {
            badge.setDropTint(badge.accepts(this) ? KnotWidget.DropTint.FITS : KnotWidget.DropTint.REFUSED);
        }
        final PortWidget target = hovered instanceof PortWidget other && canConnect(other) ? other : null;
        canvas.getArrows()
            .showPreview(this, canvas.getCanvasMouseX(), canvas.getCanvasMouseY(), target);
    }

    @Override
    public boolean canDropHere(int x, int y, @Nullable IWidget widget) {
        return findTieKnot(widget) != null || (widget instanceof PortWidget other && canConnect(other));
    }

    private @Nullable Knot findTieKnot(@Nullable final IWidget target) {
        if (target instanceof KnotWidget badge) return badge.accepts(this) ? badge.getData() : null;
        if (!Interactable.hasControlDown()) return null;

        if (target instanceof PortWidget other) {
            final boolean isTieable = other != this && canTie(other.getPort()) && other.canTie(port);
            return isTieable ? new Knot(List.of(other.getRef())) : null;
        }
        if (target instanceof PartWidget part) {
            final PortWidget end = part.findPort();
            if (end == null || !canTie(end.getPort())) return null;

            final Knot knot = canvas.getGraph()
                .findKnot(end.getRef());
            return knot != null ? knot : new Knot(List.of(end.getRef()));
        }
        return target == canvas && canvas.isMouseInsideCanvas() ? new Knot() : null;
    }

    public boolean canTie(final Port<?> other) {
        return node.isAvailable() && portType.supportsEdge && port.canConnect(other);
    }

    @Override
    public boolean isMoving() {
        return isCreatingEdge;
    }

    @Override
    public void setMoving(boolean moving) {
        isCreatingEdge = moving;
    }

    @Override
    public void drawMovingState(ModularGuiContext context, float partialTicks) {}

    @Override
    public @Nullable Area getMovingArea() {
        return null;
    }

    @Override
    public void drawForeground(ModularGuiContext context) {
        RichTooltip tooltip = getTooltip();
        if (tooltip != null && isHoveringFor(tooltip.getShowUpTimer()) && (!context.hasDraggable() || isCreatingEdge)) {
            tooltip.draw(context);
        }
    }

    @Getter
    public enum PortType {

        INPUT(true, false),
        OUTPUT(true, true),
        CATALYST(false, false);

        private final boolean supportsEdge;
        private final boolean edgeSource;

        PortType(boolean supportsEdge, boolean edgeSource) {
            this.supportsEdge = supportsEdge;
            this.edgeSource = edgeSource;
        }

        private boolean canConnect(PortType other) {
            return switch (this) {
                case CATALYST -> false;
                case INPUT -> other == OUTPUT;
                case OUTPUT -> other == INPUT;
            };
        }
    }

    @Override
    public void onMouseStartHover() {
        // this will call super in the for each
        siblingPortWidgets.forEach(
            (index, portWidget) -> { if (this.index.leftInt() == index.leftInt()) portWidget.onSiblingStartHover(); });
    }

    private void onSiblingStartHover() {
        super.onMouseStartHover();
    }

    @Override
    public void onMouseEndHover() {
        // this will call super in the for each
        siblingPortWidgets.forEach(
            (index, portWidget) -> { if (this.index.leftInt() == index.leftInt()) portWidget.onSiblingEndHover(); });
    }

    private void onSiblingEndHover() {
        super.onMouseEndHover();
    }
}
