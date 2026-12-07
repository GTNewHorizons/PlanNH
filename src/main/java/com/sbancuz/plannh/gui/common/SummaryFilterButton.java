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

    private int filterColor;
    private IDrawable ownerFilter;

    public SummaryFilterButton(final FlowchartWidget<?, ?> owner) {
        final GraphData data = owner.getData();
        final IDrawable tintedFilter = new DynamicDrawable(() -> {
            final int color = owner.getSummaryFilterColor();
            if (ownerFilter != null && color == filterColor) return ownerFilter;
            filterColor = color;
            ownerFilter = GuiTextures.FILTER.withColorOverride(color)
                .asIcon()
                .size(10);
            return ownerFilter;
        });
        name("summary.filter").value(new BoolValue.Dynamic(data::isSummaryFiltered, data::setSummaryFiltered))
            .overlay(
                false,
                GuiTextures.FILTER.asIcon()
                    .size(10))
            .overlay(true, tintedFilter)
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
