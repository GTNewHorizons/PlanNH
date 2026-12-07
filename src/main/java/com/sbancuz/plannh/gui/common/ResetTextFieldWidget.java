package com.sbancuz.plannh.gui.common;

import org.jetbrains.annotations.NotNull;

import com.cleanroommc.modularui.widgets.textfield.TextFieldWidget;

/** The {@link MiddleClickReset} around a {@link ResetTextFieldWidget} gets the middle-clicks on the field. */
public final class ResetTextFieldWidget extends TextFieldWidget {

    @Override
    public @NotNull Result onMousePressed(final int mouseButton) {
        // `TextFieldWidget` handles a middle-click like a left click
        if (mouseButton == 2) return Result.IGNORE;
        return super.onMousePressed(mouseButton);
    }
}
