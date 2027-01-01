package com.sbancuz.plannh.gui.common;

import org.jetbrains.annotations.NotNull;

import com.cleanroommc.modularui.screen.viewport.ModularGuiContext;
import com.cleanroommc.modularui.widgets.textfield.BaseTextFieldWidget;
import com.sbancuz.plannh.api.PlanAPI;

public abstract class FlowchartTextFieldWidget extends BaseTextFieldWidget<FlowchartTextFieldWidget>
    implements IFlowchartDraggable {

    protected final FlowchartWidget<?, ?> parent;

    protected boolean isEditing = false;
    private final DoubleClick doubleClick = new DoubleClick();
    // Text mutates the model per keystroke, so the whole focus session is one undo step.
    private String editToken;

    public FlowchartTextFieldWidget(FlowchartWidget<?, ?> parent) {
        this.parent = parent;
    }

    @Override
    public @NotNull Result onMousePressed(int mouseButton) {
        if (!parent.getCanvas()
            .isMouseInsideCanvas()) return Result.STOP;

        // MUI2 clears the whole text on a right click: keep focus while editing, else leave it to the canvas
        if (mouseButton == 1) return isFocused() ? Result.SUCCESS : Result.IGNORE;
        final boolean isDoubleClick = doubleClick.completesWithPress();

        if (!(isDoubleClick || isFocused())) return Result.IGNORE;
        return super.onMousePressed(mouseButton);
    }

    @Override
    public boolean canHover() {
        return true;
    }

    @Override
    public void onFocus(ModularGuiContext context) {
        super.onFocus(context);
        isEditing = true;
        editToken = PlanAPI.undoHistory()
            .beginEdit(
                parent.getCanvas()
                    .getGraph());
    }

    @Override
    public void onRemoveFocus(ModularGuiContext context) {
        super.onRemoveFocus(context);
        isEditing = false;
        // Focus is dropped after the click that took it, so a graph swap can dispose this widget
        // first; the token then belongs to a graph that is no longer the one being edited.
        if (isValid()) {
            PlanAPI.undoHistory()
                .commitEdit(
                    editToken,
                    parent.getCanvas()
                        .getGraph());
        }
        editToken = null;
    }

    @Override
    public FlowchartWidget<?, ?> getFlowchartParent() {
        return parent;
    }
}
