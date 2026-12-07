package com.sbancuz.plannh.gui.common;

import org.jetbrains.annotations.NotNull;

import com.cleanroommc.modularui.api.widget.Interactable;
import com.cleanroommc.modularui.screen.viewport.ModularGuiContext;
import com.sbancuz.plannh.gui.tooltips.TooltipBuilder;

/**
 * A widget that a middle-click resets. When the player didn't set the value of the widget under the mouse, the
 * middle-click stops at that widget, and the player doesn't reset the values of a {@link MiddleClickReset} around the
 * widget.
 */
public interface MiddleClickReset extends Interactable {

    @Override
    default @NotNull Result onMousePressed(final int mouseButton) {
        if (mouseButton != 2) return Result.IGNORE;
        return resetSelection() ? Result.SUCCESS : Result.STOP;
    }

    default boolean resetSelection() {
        if (!(isValid() && isExplicit())) return false;
        // `ModularPanel` drops the focus after the click, and `onRemoveFocus()` would write the field's text over the
        // reset value
        getContext().removeFocus();
        reset();
        return true;
    }

    boolean isValid();

    ModularGuiContext getContext();

    /** Whether the player set the value. */
    boolean isExplicit();

    void reset();

    default TooltipBuilder addResetRows(final TooltipBuilder out) {
        return out.langRow(isExplicit() ? "plannh.settings.choice_manual" : "plannh.settings.choice_auto")
            .langRow("plannh.settings.middle_reset_hint");
    }
}
