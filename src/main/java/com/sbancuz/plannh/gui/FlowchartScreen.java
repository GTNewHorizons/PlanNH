package com.sbancuz.plannh.gui;

import java.util.function.Supplier;

import org.lwjgl.input.Keyboard;

import com.cleanroommc.modularui.api.IPanelHandler;
import com.cleanroommc.modularui.api.UpOrDown;
import com.cleanroommc.modularui.api.drawable.IDrawable;
import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.api.widget.IWidget;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.screen.ModularScreen;
import com.cleanroommc.modularui.screen.PanelManager;
import com.cleanroommc.modularui.screen.UISettings;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widgets.ButtonWidget;
import com.cleanroommc.modularui.widgets.ListWidget;
import com.cleanroommc.modularui.widgets.layout.Flow;
import com.cleanroommc.modularui.widgets.menu.Menu;
import com.sbancuz.plannh.PlanNH;
import com.sbancuz.plannh.api.PlanAPI;
import com.sbancuz.plannh.data.flowchart.Graph;
import com.sbancuz.plannh.data.flowchart.Plan;
import com.sbancuz.plannh.data.flowchart.Summary;
import com.sbancuz.plannh.gui.common.PickerContent;
import com.sbancuz.plannh.gui.common.SelectionPicker;
import com.sbancuz.plannh.gui.summary.SummaryWidget;
import com.sbancuz.plannh.gui.theme.PlannhThemes;
import com.sbancuz.plannh.nei.config.AppearanceConfig;
import com.sbancuz.plannh.nei.config.KeybindsConfig;

import codechicken.nei.NEIClientConfig;
import lombok.Getter;

public class FlowchartScreen extends ModularScreen {

    @Getter
    private final CanvasWidget canvas;

    private final ParentWidget<?> messages;

    /** One picker handler serves every widget, opening a panel built for the widget that asked. */
    @Getter
    private final IPanelHandler picker;
    private SelectionPicker pickerPanel;

    private FlowchartScreen(final ModularPanel panel, final CanvasWidget canvas, final ParentWidget<?> messages) {
        super(PlanNH.MODID, panel);
        useTheme(PlannhThemes.FLOWCHART);
        getContext().setSettings(new UISettings());
        getContext().getUISettings()
            .getRecipeViewerSettings()
            .enable();
        this.messages = messages;
        this.canvas = canvas;
        picker = IPanelHandler.simple(panel, (_, _) -> pickerPanel, true);
    }

    public static FlowchartScreen create() {
        final ModularPanel panel = ModularPanel.defaultPanel("flowchart_main")
            .fullScreenInvisible();
        final Menu<?> contextMenu = new Menu<>();
        final CanvasWidget canvas = new CanvasWidget(contextMenu, panel);

        final var actions = new ListWidget<>().name("context.menu")
            .coverChildrenHeight()
            .width(GuiLayout.MENU_WIDTH);
        actions.child(
            contextAction(
                "context.addNote",
                "plannh.gui.toolbar.add.note.title",
                () -> { canvas.addNote(canvas.getCanvasMouseX(), canvas.getCanvasMouseY()); }));
        actions.child(
            contextAction(
                "context.addGroup",
                "plannh.gui.toolbar.add.group.title",
                () -> { canvas.addGroup(canvas.getCanvasMouseX(), canvas.getCanvasMouseY()); }));
        actions.child(
            contextAction(
                "context.addMachineGroup",
                "plannh.gui.group.add_machine_group",
                () -> { canvas.addMachineGroup(canvas.getCanvasMouseX(), canvas.getCanvasMouseY()); }));
        contextMenu.setEnabledIf(_ -> canvas.isMenuOpen())
            .coverChildren()
            .background()
            .relativeToScreen()
            .excludeAreaInRecipeViewer()
            .child(actions);

        final ParentWidget<?> messages = new ParentWidget<>().name("screen.messages")
            .relativeToScreen()
            .background(IDrawable.EMPTY)
            .hoverBackground(IDrawable.EMPTY);

        panel.child(
            Flow.column()
                .name("screen.column")
                .full()
                .childPadding(GuiLayout.TIGHT_GAP)
                .child(new FlowchartToolbar(canvas))
                .child(canvas));
        final SummaryWidget summary = new SummaryWidget(canvas);
        panel.child(summary);
        panel.child(summary.getSectionsMenu());
        panel.child(contextMenu);
        panel.child(messages);
        return new FlowchartScreen(panel, canvas, messages);
    }

    private static ButtonWidget<?> contextAction(final String name, final String key, final Runnable action) {
        return new ButtonWidget<>().name(name)
            .fullWidth()
            .widgetTheme(PlannhThemes.MENU_ITEM)
            .overlay(IKey.lang(key))
            .onMousePressed(button -> {
                if (button != 0) return false;
                action.run();
                return true;
            });
    }

    /** Closes the open picker, or opens one with {@code choices} under the mouse for {@code owner}. */
    public void togglePicker(final IWidget owner, final Supplier<? extends PickerContent> choices) {
        if (picker.isPanelOpen()) {
            picker.closePanel();
            return;
        }
        pickerPanel = new SelectionPicker(owner, choices.get());
        picker.deleteCachedPanel();
        picker.openPanel();
    }

    @Override
    public void onResize(final int width, final int height) {
        final FlowchartBounds bounds = bounds(width, height);
        updateLayout(bounds);
        super.onResize(width, height);
    }

    @Override
    public void onFrameUpdate() {
        // NEI does not run its layout while hidden or disabled.
        if (!NEIClientConfig.isEnabled() || NEIClientConfig.isHidden()) {
            final FlowchartBounds bounds = bounds(getScreenArea().width, getScreenArea().height);
            updateLayout(bounds);
        }
        super.onFrameUpdate();
    }

    private static FlowchartBounds bounds(final int width, final int height) {
        return FlowchartBounds.calculate(
            width,
            height,
            AppearanceConfig.itemColumns(),
            NEIClientConfig.isEnabled() && !NEIClientConfig.isHidden());
    }

    /** Receives NEI's final bounds, including user-configured item-panel padding. */
    public void updateLayout(final FlowchartBounds bounds) {
        final ModularPanel panel = getMainPanel();
        if (panel.getArea().x == bounds.x() && panel.getArea().y == bounds.y()
            && panel.getArea().width == bounds.width()
            && panel.getArea().height == bounds.height()) return;
        panel.pos(bounds.x(), bounds.y())
            .size(bounds.width(), bounds.height());
        panel.scheduleResize();
    }

    @Override
    public void onClose() {
        PlanAPI.save();
        super.onClose();
    }

    public void showMessage(final String message) {
        messages.child(
            new CursorMessageWidget(
                IKey.str(message),
                getContext().getAbsMouseX(),
                getContext().getAbsMouseY(),
                Math.clamp(getScreenArea().width - 18, 10, 280)));
        messages.scheduleResize();
    }

    @Override
    public boolean onMouseScroll(final UpOrDown direction, final int amount) {
        super.onFrameUpdate();
        return super.onMouseScroll(direction, amount);
    }

    @Override
    public boolean onKeyPressed(final char typedChar, final int keyCode) {
        // a shortcut would edit the graph while the player types in a text field
        if (getContext().isFocused()) return super.onKeyPressed(typedChar, keyCode);

        if (KeybindsConfig.isUndo(keyCode)) {
            canvas.undoGraph();
            return true;
        }
        if (KeybindsConfig.isRedo(keyCode)) {
            canvas.redoGraph();
            return true;
        }

        if (KeybindsConfig.isPortDisplayToggle(keyCode)) {
            final Summary summary = Plan.getInstance()
                .getSummary();
            final boolean showsRecipe = summary.getPortDisplay() == Summary.PortDisplay.RECIPE;
            summary.setPortDisplay(showsRecipe ? Summary.PortDisplay.RATE : Summary.PortDisplay.RECIPE);
            return true;
        }

        // the hovered widget takes the key next, such as a port with NEI's recipe and usage keys
        if (super.onKeyPressed(typedChar, keyCode)) return true;

        final PanelManager panels = getPanelManager();
        if (keyCode == Keyboard.KEY_ESCAPE && !panels.getTopMostPanel()
            .isMainPanel()) {
            panels.closeTopPanel();
            return true;
        }
        if (!KeybindsConfig.isCoveredArrowsToggle(keyCode)) return false;

        final Graph graph = canvas.getGraph();
        graph.setShowCoveredArrows(!graph.isShowCoveredArrows());
        return true;
    }
}
