package com.sbancuz.plannh.gui.common;

import java.util.function.BooleanSupplier;

import com.cleanroommc.modularui.api.GuiAxis;
import com.cleanroommc.modularui.widgets.layout.Flow;

/** The player resets a {@link ResetRow} with a middle-click, the same way the player resets a row of the settings. */
public final class ResetRow extends Flow implements MiddleClickReset {

    private final BooleanSupplier explicit;
    private final Runnable resetAction;

    public ResetRow(final BooleanSupplier explicit, final Runnable resetAction) {
        super(GuiAxis.X);
        this.explicit = explicit;
        this.resetAction = resetAction;
    }

    @Override
    public boolean isExplicit() {
        return explicit.getAsBoolean();
    }

    @Override
    public void reset() {
        resetAction.run();
    }
}
