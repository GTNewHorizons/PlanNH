package com.sbancuz.plannh.gui;

import net.minecraft.util.StatCollector;

import com.cleanroommc.modularui.api.GuiAxis;
import com.cleanroommc.modularui.api.IPanelHandler;
import com.cleanroommc.modularui.api.drawable.IDrawable;
import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.api.widget.Interactable;
import com.cleanroommc.modularui.drawable.DynamicDrawable;
import com.cleanroommc.modularui.drawable.GuiTextures;
import com.cleanroommc.modularui.utils.Alignment;
import com.cleanroommc.modularui.value.BoolValue;
import com.cleanroommc.modularui.value.EnumValue;
import com.cleanroommc.modularui.value.StringValue;
import com.cleanroommc.modularui.widgets.ButtonWidget;
import com.cleanroommc.modularui.widgets.CycleButtonWidget;
import com.cleanroommc.modularui.widgets.Dialog;
import com.cleanroommc.modularui.widgets.TextWidget;
import com.cleanroommc.modularui.widgets.ToggleButton;
import com.cleanroommc.modularui.widgets.layout.Flow;
import com.cleanroommc.modularui.widgets.textfield.TextFieldWidget;
import com.sbancuz.plannh.api.PlanAPI;
import com.sbancuz.plannh.data.flowchart.Graph;
import com.sbancuz.plannh.data.flowchart.Plan;
import com.sbancuz.plannh.data.flowchart.Summary;
import com.sbancuz.plannh.data.flowchart.balancer.BalanceMode;
import com.sbancuz.plannh.gui.theme.PlannhThemes;
import com.sbancuz.plannh.gui.tooltips.TooltipBuilder;
import com.sbancuz.plannh.gui.tooltips.TooltipTheme;
import com.sbancuz.plannh.nei.config.KeybindsConfig.Shortcut;

/** The graph controls that sit above a {@link CanvasWidget}. */
public final class FlowchartToolbar extends Flow {

    private static final LangScope TOOLBAR = LangScope.ROOT.child("gui.toolbar");

    private final CanvasWidget canvas;

    public FlowchartToolbar(final CanvasWidget canvas) {
        super(GuiAxis.X);
        this.canvas = canvas;
        name("screen.toolbar").fullWidth()
            .coverChildrenHeight()
            .wrap()
            .mainAxisAlignment(Alignment.MainAxis.SPACE_BETWEEN)
            .childPadding(6)
            .crossAxisChildPadding(2)
            .crossAxisAlignment(Alignment.CrossAxis.START)
            .child(
                Flow.row()
                    .name("screen.toolbar.edit")
                    .coverChildren()
                    .childPadding(6)
                    .child(historyGroup())
                    .child(layoutGroup())
                    .child(addGroup())
                    .child(shareGroup()))
            .child(graphGroup());
    }

    private Flow graphGroup() {
        final TextFieldWidget name = new TextFieldWidget().name("graph.name")
            .width(90)
            .height(GuiLayout.BUTTON)
            .padding(4, 2)
            .widgetTheme(PlannhThemes.TOOLBAR_FIELD)
            .value(
                new StringValue.Dynamic(
                    () -> Plan.getActiveGraph()
                        .getName(),
                    value -> Plan.getActiveGraph()
                        .setName(value)));

        // MUI2 themes have no focused state: show the field's hover box while it is being edited.
        name.background(
            new DynamicDrawable(
                () -> name.isFocused() ? name.getWidgetTheme(
                    name.getPanel()
                        .getTheme())
                    .getHoverTheme()
                    .getBackground() : IDrawable.EMPTY));

        return Flow.row()
            .name("screen.toolbar.graphs")
            .coverChildren()
            .childPadding(GuiLayout.TIGHT_GAP)
            .child(name)
            .child(graphStep(-1))
            .child(
                new TextWidget<>(
                    IKey.dynamic(
                        () -> (Plan.getInstance()
                            .getActiveIndex() + 1) + "/"
                            + Plan.getInstance()
                                .getGraphs()
                                .size())).name("graph.index")
                                    .widgetTheme(PlannhThemes.TEXT))
            .child(graphStep(1));
    }

    private ButtonWidget<?> graphStep(final int direction) {
        final IPanelHandler deleteConfirmation = direction < 0
            ? IPanelHandler.simple(canvas.getPanel(), (_, _) -> deleteGraphDialog(), true)
            : null;

        return leftButton(direction < 0 ? "graph.prev" : "graph.next", IKey.EMPTY, () -> {
            canvas.getContext()
                .removeFocus();
            if (!Interactable.hasShiftDown()) cycleGraphs(direction);
            else if (direction < 0) {
                if (Plan.getInstance()
                    .getGraphs()
                    .size() <= 1 || deleteConfirmation.isPanelOpen()) return;
                deleteConfirmation.deleteCachedPanel();
                deleteConfirmation.openPanel();
            } else addGraph();
        }).overlay(IKey.dynamicKey(() -> {
            if (!Interactable.hasShiftDown()) {
                return IKey.str(direction < 0 ? "<" : ">");
            }
            return IKey.str(direction < 0 ? "-" : "+")
                .color(direction < 0 ? PlannhColors.NEGATIVE::getColor : PlannhColors.POSITIVE::getColor);
        }))
            .tooltipBuilder(TooltipBuilder.build(TOOLBAR, out -> {
                final boolean shift = Interactable.hasShiftDown();
                final String action = shift ? (direction < 0 ? "delete" : "add")
                    : (direction < 0 ? "previous" : "next");
                out.title("graph." + action + ".title")
                    .hint(direction < 0 ? "graph.delete.shift" : "graph.add.shift");
                if (!(shift && direction < 0)) return;

                final boolean last = Plan.getInstance()
                    .getGraphs()
                    .size() <= 1;
                out.line(TooltipTheme.WARNING, TOOLBAR.lang(last ? "graph.delete.last" : "graph.delete.warning"));
            }))
            .tooltipAutoUpdate(true);
    }

    /** The undo and redo buttons. A button's tooltip has the NEI bindings of the button that have a key. */
    private Flow historyGroup() {
        return Flow.row()
            .name("screen.toolbar.history")
            .coverChildren()
            .childPadding(GuiLayout.TIGHT_GAP)
            .child(
                leftButton("edit.undo", GuiIcon.UNDO, canvas::undoGraph)
                    .tooltipBuilder(TooltipBuilder.build(TOOLBAR, out -> {
                        out.title("undo.title");
                        final String binding = Shortcut.UNDO.keyName();
                        if (binding != null) out.hint("shortcut", binding);
                    })))
            .child(
                leftButton("edit.redo", GuiIcon.REDO, canvas::redoGraph)
                    .tooltipBuilder(TooltipBuilder.build(TOOLBAR, out -> {
                        out.title("redo.title");
                        final String binding = Shortcut.REDO.keyName();
                        if (binding != null) out.hint("shortcut", binding);
                        final String alternate = Shortcut.REDO_ALT.keyName();
                        if (alternate != null) out.hint("alternate", alternate);
                    })));
    }

    /** Auto layout, snap to grid, the arrows under the nodes, the port display and the balance mode. */
    private Flow layoutGroup() {
        final BoolValue.Dynamic snapValue = new BoolValue.Dynamic(
            () -> canvas.getGraph()
                .isSnapToGrid(),
            value -> canvas.getGraph()
                .setSnapToGrid(value));
        final ToggleButton snap = toggleButton("edit.snapToGrid", GuiIcon.GRID, snapValue)
            .addTooltipLine(IKey.lang("plannh.gui.toolbar.snap.title"));

        final BoolValue.Dynamic coveredValue = new BoolValue.Dynamic(
            () -> canvas.getGraph()
                .isShowCoveredArrows(),
            value -> canvas.getGraph()
                .setShowCoveredArrows(value));
        final ToggleButton covered = toggleButton("edit.coveredArrows", GuiIcon.COVERED_ARROWS, coveredValue)
            .tooltipBuilder(TooltipBuilder.build(TOOLBAR, out -> {
                out.title("covered.title");
                final String binding = Shortcut.COVERED_ARROWS.keyName();
                if (binding != null) out.hint("shortcut", binding);
            }));

        final CycleButtonWidget balance = new CycleButtonWidget().name("edit.balanceMode")
            .size(78, GuiLayout.BUTTON)
            .value(
                new EnumValue.Dynamic<>(
                    BalanceMode.class,
                    () -> canvas.getGraph()
                        .getBalanceMode(),
                    value -> canvas.getGraph()
                        .setBalanceMode(value)))
            .tooltipBuilder(TooltipBuilder.build(TOOLBAR, out -> {
                final BalanceMode active = canvas.getGraph()
                    .getBalanceMode();
                out.title("balance.title");
                for (final BalanceMode mode : BalanceMode.values()) {
                    out.marker(IKey.str(mode.displayName()), active == mode);
                }

                out.separator()
                    .scoped(
                        LangScope.ROOT.child("gui.balancer_mode." + active.getLangName()),
                        mode -> mode.texts("explanation", "pins"))
                    .separator()
                    .hint("balance.cycle");
            }))
            .tooltipAutoUpdate(true);
        for (final BalanceMode mode : BalanceMode.values()) {
            final IKey shortName = IKey.lang("plannh.gui.balancer_mode." + mode.getLangName() + ".short");
            balance.stateOverlay(mode, IKey.lang("plannh.gui.toolbar.balance.label", shortName));
        }

        return Flow.row()
            .name("screen.toolbar.layout")
            .coverChildren()
            .childPadding(GuiLayout.TIGHT_GAP)
            .child(
                leftButton("edit.autoLayout", GuiIcon.AUTO_LAYOUT, canvas::autoLayout)
                    .addTooltipLine(IKey.lang("plannh.gui.toolbar.layout.title")))
            .child(snap)
            .child(covered)
            .child(portDisplayToggle())
            .child(balance);
    }

    /** The toggle between the recipe amount and the rate in every port slot. */
    private CycleButtonWidget portDisplayToggle() {
        final Summary summary = Plan.getInstance()
            .getSummary();
        return new CycleButtonWidget().name("edit.portDisplay")
            .size(GuiLayout.BUTTON, GuiLayout.BUTTON)
            .value(new EnumValue.Dynamic<>(Summary.PortDisplay.class, summary::getPortDisplay, summary::setPortDisplay))
            .stateOverlay(Summary.PortDisplay.RECIPE, GuiIcon.CYCLES.asIcon())
            .stateOverlay(Summary.PortDisplay.RATE, GuiIcon.THROUGHPUT.asIcon())
            .tooltipBuilder(TooltipBuilder.build(TOOLBAR, out -> {
                final Summary.PortDisplay active = summary.getPortDisplay();
                out.title("port_display.title");
                for (final Summary.PortDisplay display : Summary.PortDisplay.values()) {
                    out.marker(TOOLBAR.lang("port_display." + display.name()), active == display);
                }
                final String binding = Shortcut.PORT_DISPLAY.keyName();
                if (binding != null) out.separator()
                    .hint("shortcut", binding);
            }))
            .tooltipAutoUpdate(true);
    }

    private ToggleButton toggleButton(final String name, final GuiIcon icon, final BoolValue.Dynamic value) {
        return new ToggleButton().name(name)
            .size(GuiLayout.BUTTON, GuiLayout.BUTTON)
            .value(value)
            .overlay(icon.asIcon());
    }

    private Flow addGroup() {
        return Flow.row()
            .name("screen.toolbar.add")
            .coverChildren()
            .childPadding(GuiLayout.TIGHT_GAP)
            .child(
                leftButton(
                    "add.group",
                    GuiIcon.GROUP,
                    () -> canvas.addGroup(canvas.getCanvasScreenCenterX(), canvas.getCanvasScreenCenterY()))
                        .addTooltipLine(IKey.lang("plannh.gui.toolbar.add.group.title")))
            .child(
                leftButton(
                    "add.note",
                    GuiIcon.NOTE,
                    () -> canvas.addNote(canvas.getCanvasScreenCenterX(), canvas.getCanvasScreenCenterY()))
                        .addTooltipLine(IKey.lang("plannh.gui.toolbar.add.note.title")));
    }

    private Flow shareGroup() {
        final ButtonWidget<?> share = leftButton("share.link", GuiIcon.SHARE, () -> {
            if (!Interactable.hasShiftDown()) PlanAPI.shareGraph(canvas.getGraph());
            else if (PlanAPI.copyGuideNHToClipboard(canvas.getGraph())) {
                PlanAPI.showMessage("plannh.share.guidenh_to_clipboard");
            }
        });

        // Shift switches the action to the GuideNH export, so the title follows it
        share.tooltipAutoUpdate(true);
        share.tooltipBuilder(
            TooltipBuilder.build(
                TOOLBAR,
                out -> out.title(Interactable.hasShiftDown() ? "share.guidenh.title" : "share.title")
                    .hint("share.shift")));

        return Flow.row()
            .name("screen.toolbar.share")
            .coverChildren()
            .childPadding(GuiLayout.TIGHT_GAP)
            .child(share)
            .child(leftButton("share.copy", GuiIcon.COPY, () -> {
                if (PlanAPI.copyToClipboard(canvas.getGraph())) {
                    PlanAPI.showMessage("plannh.share.copy_to_clipboard");
                }
            }).addTooltipLine(IKey.lang("plannh.gui.toolbar.copy.title")))
            .child(leftButton("share.import", GuiIcon.IMPORT, () -> {
                final Graph graph = PlanAPI.importFromClipboard();
                if (graph == null) return;
                PlanAPI.importGraph(graph);
                canvas.setGraph(graph);
                PlanAPI.showMessage("plannh.share.copy_from_clipboard");
            }).addTooltipLine(IKey.lang("plannh.gui.toolbar.import.title")));
    }

    private ButtonWidget<?> leftButton(final String name, final IDrawable icon, final Runnable action) {
        return new ButtonWidget<>().name(name)
            .size(GuiLayout.BUTTON, GuiLayout.BUTTON)
            .overlay(icon.asIcon())
            .onMousePressed(mouseButton -> {
                if (mouseButton != 0) return false;
                action.run();
                return true;
            });
    }

    private void cycleGraphs(final int direction) {
        final Plan plan = Plan.getInstance();
        final int size = plan.getGraphs()
            .size();
        if (size <= 1) return;
        plan.setActiveIndex((plan.getActiveIndex() + direction + size) % size);
        canvas.setGraph(Plan.getActiveGraph());
    }

    private void addGraph() {
        final Plan plan = Plan.getInstance();
        final int size = plan.getGraphs()
            .size();
        plan.getGraphs()
            .add(new Graph(StatCollector.translateToLocalFormatted("plannh.gui.toolbar.graph.default_name", size + 1)));
        plan.setActiveIndex(size);
        canvas.setGraph(Plan.getActiveGraph());
    }

    private Dialog<Boolean> deleteGraphDialog() {
        final int BUTTON_WIDTH = 110;
        final int BUTTON_HEIGHT = 20;
        final Plan plan = Plan.getInstance();
        final Graph graph = Plan.getActiveGraph();
        final Dialog<Boolean> dialog = new Dialog<>("graph.delete.confirmation", confirmed -> {
            if (!confirmed || Plan.getInstance() != plan || Plan.getActiveGraph() != graph) return;
            final int size = plan.getGraphs()
                .size();
            if (size <= 1) return;
            final int active = plan.getActiveIndex();
            plan.getGraphs()
                .remove(active);
            if (active >= size - 1) plan.setActiveIndex(size - 2);
            canvas.setGraph(Plan.getActiveGraph());
        });
        dialog.width(260)
            .coverChildrenHeight()
            .padding(10)
            .background(GuiTextures.MC_BACKGROUND)
            .child(
                Flow.column()
                    .mainAxisAlignment(Alignment.MainAxis.CENTER)
                    .fullWidth()
                    .coverChildrenHeight()
                    .childPadding(8)
                    .child(
                        new TextWidget<>(IKey.lang("plannh.gui.toolbar.graph.delete.confirm", graph.getName()))
                            .widgetTheme(PlannhThemes.TEXT)
                            .fullWidth()
                            .textAlign(Alignment.CenterLeft))
                    .child(
                        new TextWidget<>(IKey.lang("plannh.gui.toolbar.graph.delete.irreversible")).fullWidth()
                            .textAlign(Alignment.CenterLeft)
                            .widgetTheme(PlannhThemes.TEXT_NEGATIVE))
                    .child(
                        Flow.row()
                            .fullWidth()
                            .coverChildrenHeight()
                            .mainAxisAlignment(Alignment.MainAxis.SPACE_BETWEEN)
                            .child(
                                leftButton("graph.delete.cancel", IKey.EMPTY, () -> dialog.closeWith(false))
                                    .size(BUTTON_WIDTH, BUTTON_HEIGHT)
                                    .overlay(IKey.lang("gui.cancel")))
                            .child(
                                leftButton("graph.delete.confirm", IKey.EMPTY, () -> dialog.closeWith(true))
                                    .size(BUTTON_WIDTH, BUTTON_HEIGHT)
                                    .widgetTheme(PlannhThemes.DANGER_BUTTON)
                                    .overlay(IKey.lang("plannh.gui.toolbar.graph.delete.button")))));
        return dialog;
    }
}
