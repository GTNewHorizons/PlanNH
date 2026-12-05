package com.sbancuz.plannh.gui.common;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widgets.ButtonWidget;
import com.sbancuz.plannh.api.PlanAPI;
import com.sbancuz.plannh.gui.GuiIcon;
import com.sbancuz.plannh.gui.GuiLayout;
import com.sbancuz.plannh.gui.theme.PlannhThemes;

/** The player deletes a card with a {@link CloseButtonWidget}, and one undo brings the card back. */
public class CloseButtonWidget extends ButtonWidget<CloseButtonWidget> {

    private boolean isHeld;

    public CloseButtonWidget(final FlowchartWidget<?, ?> card) {
        name("card.close").widgetTheme(PlannhThemes.CLOSE_BUTTON)
            .overlay(GuiIcon.DELETE.asIcon())
            .size(GuiLayout.SMALL_BUTTON)
            .addTooltipLine(IKey.lang("plannh.gui.widget.delete"))
            .marginRight(2)
            // a press that the button doesn't consume reaches the card below, and the card starts a drag
            .onMousePressed(mouseButton -> {
                isHeld = mouseButton == 0;
                return isHeld;
            })
            .onMouseReleased(mouseButton -> {
                if (!(isHeld && mouseButton == 0)) return false;
                isHeld = false;
                PlanAPI.recordEdit(
                    card.getCanvas()
                        .getGraph(),
                    () -> {
                        ((ParentWidget<?>) card.getParent()).remove(card);
                        card.removeFromGraph();
                    });
                return true;
            })
            // `ModularPanel.onMouseRelease()` calls the release handler of a widget under the mouse only
            .onUpdateListener(button -> { if (!button.isHovering()) isHeld = false; });
    }
}
