package com.sbancuz.plannh.gui.common;

import java.util.function.IntSupplier;

import org.jetbrains.annotations.NotNull;

import com.cleanroommc.modularui.api.drawable.IDrawable;
import com.cleanroommc.modularui.api.widget.Interactable;
import com.cleanroommc.modularui.drawable.DynamicDrawable;
import com.cleanroommc.modularui.drawable.Rectangle;
import com.sbancuz.plannh.gui.GuiLayout;
import com.sbancuz.plannh.gui.theme.PlannhThemes;

public class HeaderTextWidget extends FlowchartTextFieldWidget {

    public HeaderTextWidget(FlowchartWidget<?, ?> parent) {
        super(parent);
        name("card.header");
        widgetTheme(PlannhThemes.TEXT_FIELD);

        height(GuiLayout.ROW_HEIGHT);
        margin(1);
        setScale(1f);
        expanded();
        pencil();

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

    @Override
    public boolean canScrollHorizontally() {
        return false;
    }

    @Override
    protected void onTextChanged() {
        parent.getData()
            .setHeader(
                handler.getText()
                    .get(0));
    }
}
