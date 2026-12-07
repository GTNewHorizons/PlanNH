package com.sbancuz.plannh.gui.common;

import java.util.List;

import net.minecraft.client.Minecraft;

import org.jetbrains.annotations.NotNull;

import com.cleanroommc.modularui.ModularUI;
import com.cleanroommc.modularui.drawable.UITexture;
import com.cleanroommc.modularui.screen.viewport.GuiContext;
import com.cleanroommc.modularui.screen.viewport.ModularGuiContext;
import com.cleanroommc.modularui.theme.WidgetTheme;
import com.cleanroommc.modularui.widgets.textfield.BaseTextFieldWidget;
import com.sbancuz.plannh.api.PlanAPI;

public abstract class FlowchartTextFieldWidget extends BaseTextFieldWidget<FlowchartTextFieldWidget>
    implements IFlowchartDraggable {

    // the pencil of `GuiTextures.EDIT` without the empty border of the icon. `textColorType()` draws the white pencil
    // in the text colour of the field
    private static final UITexture PENCIL_TEXTURE = UITexture.builder()
        .location(ModularUI.ID, "textures/gui/icons.png")
        .imageSize(256, 256)
        .subAreaXYWH(83, 19, 10, 10)
        .textColorType()
        .name("plannh_pencil")
        .build();
    private static final int PENCIL_SIZE = 9;
    private static final int PENCIL_GAP = 2;
    private static final int PENCIL_SPACE = PENCIL_GAP + PENCIL_SIZE;

    protected final FlowchartWidget<?, ?> parent;
    // `BaseTextFieldWidget.DOUBLE_CLICK_THRESHOLD` is private
    private static final long DOUBLE_CLICK_MILLIS = 300;

    protected boolean isEditing = false;
    private long lastClickMillis;
    // Text mutates the model per keystroke, so the whole focus session is one undo step.
    private String editToken;

    public FlowchartTextFieldWidget(FlowchartWidget<?, ?> parent) {
        this.parent = parent;
    }

    @Override
    public @NotNull Result onMousePressed(int mouseButton) {
        if (!parent.getCanvas()
            .isMouseInsideCanvas()) return Result.STOP;
        final boolean isDoubleClick = completesDoubleClick();
        if (!(isDoubleClick || isFocused())) return Result.IGNORE;
        return super.onMousePressed(mouseButton);
    }

    private boolean completesDoubleClick() {
        final long now = Minecraft.getSystemTime();
        final boolean isDoubleClick = now - lastClickMillis < DOUBLE_CLICK_MILLIS;
        lastClickMillis = isDoubleClick ? 0 : now;
        return isDoubleClick;
    }

    @Override
    public boolean canHover() {
        return true;
    }

    /**
     * Draw a pencil after the end of the text, to mark the field as editable. Call after the padding of the field is
     * set, so a long text stays left of the pencil.
     */
    protected FlowchartTextFieldWidget pencil() {
        final int right = getArea().getPadding()
            .getRight();
        return overlay(this::drawPencil).paddingRight(right + PENCIL_SPACE);
    }

    /** {@code width} and {@code height} are the size of the field inside the padding. */
    private void drawPencil(final GuiContext context, final int x, final int y, final int width, final int height,
        final WidgetTheme theme) {
        final int textWidth = Minecraft.getMinecraft().fontRenderer.getStringWidth(firstLine());
        final int pencilX = x + Math.min(textWidth, width) + PENCIL_GAP;
        final int pencilY = y + (height - PENCIL_SIZE) / 2;
        PENCIL_TEXTURE.draw(context, pencilX, pencilY, PENCIL_SIZE, PENCIL_SIZE, theme);
    }

    private String firstLine() {
        final List<String> lines = handler.getText();
        return lines.isEmpty() ? "" : lines.getFirst();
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
