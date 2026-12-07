package com.sbancuz.plannh.gui.common;

import com.cleanroommc.modularui.api.drawable.IDrawable;
import com.cleanroommc.modularui.drawable.DynamicDrawable;
import com.cleanroommc.modularui.value.BoolValue;
import com.cleanroommc.modularui.widgets.ToggleButton;
import com.sbancuz.plannh.data.flowchart.GraphData;
import com.sbancuz.plannh.gui.GuiIcon;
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
            ownerFilter = GuiIcon.FILTER.texture()
                .withColorOverride(color)
                .asIcon()
                .size(10);
            return ownerFilter;
        });
        name("summary.filter").value(new BoolValue.Dynamic(data::isSummaryFiltered, data::setSummaryFiltered))
            .overlay(
                false,
                GuiIcon.FILTER.asIcon()
                    .size(10))
            .overlay(true, tintedFilter)
            .tooltipBuilder(
                TooltipBuilder.build(
                    out -> out.title(
                        data.isSummaryFiltered() ? "summary.scope.filter.remove" : "summary.scope.filter.action")))
            .tooltipAutoUpdate(true);
    }
}
