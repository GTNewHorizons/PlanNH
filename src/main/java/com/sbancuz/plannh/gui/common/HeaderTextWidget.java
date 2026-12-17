package com.sbancuz.plannh.gui.common;

import java.util.function.IntSupplier;

import net.minecraft.client.Minecraft;

import org.jetbrains.annotations.NotNull;

import com.cleanroommc.modularui.api.GuiAxis;
import com.cleanroommc.modularui.api.drawable.IDrawable;
import com.cleanroommc.modularui.api.widget.Interactable;
import com.cleanroommc.modularui.drawable.DynamicDrawable;
import com.cleanroommc.modularui.drawable.Rectangle;
import com.sbancuz.plannh.gui.GuiLayout;
import com.sbancuz.plannh.gui.theme.PlannhThemes;

public class HeaderTextWidget extends FlowchartTextFieldWidget {

    // keeps an empty title wide enough to double-click
    private static final int MIN_WIDTH = 20;
    private static final int CURSOR_WIDTH = 2;

    public HeaderTextWidget(FlowchartWidget<?, ?> parent) {
        super(parent);
        name("card.header");
        widgetTheme(PlannhThemes.TEXT_FIELD);

        height(GuiLayout.ROW_HEIGHT);
        margin(1);
        setScale(1f);

        handler.getText()
            .add(
                parent.getData()
                    .getHeader());
    }

    /** A title that is highlighted in {@code editingColor} while it is being edited. */
    public HeaderTextWidget(FlowchartWidget<?, ?> parent, IntSupplier editingColor) {
        this(parent);
        background(
            new DynamicDrawable(() -> isEditing ? new Rectangle().color(editingColor.getAsInt()) : IDrawable.EMPTY));
    }

    @Override
    public @NotNull Result onMousePressed(final int mouseButton) {
        if (mouseButton == 0 && Interactable.hasControlDown() && !isFocused()) return Result.IGNORE;
        return super.onMousePressed(mouseButton);
    }

    /** As wide as the title, so the pencil after it sits at the end of the text. */
    @Override
    public int getDefaultWidth() {
        final String title = handler.getText()
            .get(0);
        final float textWidth = Minecraft.getMinecraft().fontRenderer.getStringWidth(title) * getScale();
        final int padding = getArea().getPadding()
            .getTotal(GuiAxis.X);
        return Math.max(MIN_WIDTH, (int) Math.ceil(textWidth) + padding + CURSOR_WIDTH);
    }

    @Override
    public boolean canScrollHorizontally() {
        return false;
    }

    @Override
    protected void onTextChanged() {
        scheduleResize();
        parent.getData()
            .setHeader(
                handler.getText()
                    .get(0));
    }
}
