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

    public CloseButtonWidget(final FlowchartWidget<?, ?> card) {
        name("card.close").widgetTheme(PlannhThemes.CLOSE_BUTTON)
            .overlay(GuiIcon.DELETE.asIcon())
            .size(GuiLayout.SMALL_BUTTON)
            .addTooltipLine(IKey.lang("plannh.gui.widget.delete"))
            .marginRight(2)
            .onMousePressed(_ -> {
                PlanAPI.recordEdit(
                    card.getCanvas()
                        .getGraph(),
                    () -> {
                        ((ParentWidget<?>) card.getParent()).remove(card);
                        card.removeFromGraph();
                    });
                return true;
            });
    }
}
