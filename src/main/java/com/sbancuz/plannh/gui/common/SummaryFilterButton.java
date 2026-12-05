package com.sbancuz.plannh.gui.common;

import com.cleanroommc.modularui.api.drawable.IDrawable;
import com.cleanroommc.modularui.drawable.DynamicDrawable;
import com.cleanroommc.modularui.drawable.GuiTextures;
import com.cleanroommc.modularui.value.BoolValue;
import com.cleanroommc.modularui.widgets.ToggleButton;
import com.sbancuz.plannh.data.flowchart.GraphData;
import com.sbancuz.plannh.gui.tooltips.TooltipBuilder;

/** Header action for scoping the summary to a flowchart widget. */
public class SummaryFilterButton extends ToggleButton {

    public SummaryFilterButton(final FlowchartWidget<?, ?> owner) {
        final GraphData data = owner.getData();
        final IDrawable ownerFilter = new DynamicDrawable(
            () -> GuiTextures.FILTER.withColorOverride(owner.getSummaryFilterColor())
                .asIcon()
                .size(10));
        name("summary.filter").value(new BoolValue.Dynamic(data::isSummaryFiltered, data::setSummaryFiltered))
            .overlay(
                false,
                GuiTextures.FILTER.asIcon()
                    .size(10))
            .overlay(true, ownerFilter)
            .tooltipBuilder(
                tooltip -> TooltipBuilder.create(tooltip)
                    .langRow(
                        data.isSummaryFiltered() ? "plannh.summary.scope.filter.remove"
                            : "plannh.summary.scope.filter.action")
                    .langRow("plannh.summary.scope.filter.ctrl_hint")
                    .flush())
            .tooltipAutoUpdate(true);
    }
}
