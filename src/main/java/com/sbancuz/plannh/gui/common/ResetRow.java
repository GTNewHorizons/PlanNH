package com.sbancuz.plannh.gui.common;

import java.util.function.BooleanSupplier;

import org.jetbrains.annotations.Nullable;

import com.cleanroommc.modularui.api.GuiAxis;

/** A row that a middle-click resets. A drag of a row on a card moves the card. */
public final class ResetRow extends FlowchartFlow implements MiddleClickReset {

    private final BooleanSupplier explicit;
    private final Runnable resetAction;

    public ResetRow(@Nullable final FlowchartWidget<?, ?> card, final BooleanSupplier explicit,
        final Runnable resetAction) {
        super(GuiAxis.X, card);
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
