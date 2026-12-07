package com.sbancuz.plannh.gui.summary;

import net.minecraft.util.StatCollector;

import com.cleanroommc.modularui.api.GuiAxis;
import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.screen.RichTooltip;
import com.cleanroommc.modularui.utils.Alignment;
import com.cleanroommc.modularui.widgets.TextWidget;
import com.sbancuz.plannh.data.flowchart.Summary;
import com.sbancuz.plannh.data.flowchart.balancer.Numerics;
import com.sbancuz.plannh.gui.GuiHelper;
import com.sbancuz.plannh.gui.theme.PlannhThemes;
import com.sbancuz.plannh.gui.tooltips.TooltipBuilder;
import com.sbancuz.plannh.gui.tooltips.TooltipTheme;

/** {@code TotalsRow} has the combined workload of the selected recipes and the duration of one cycle. */
public final class TotalsRow extends SummaryFlow {

    public TotalsRow(final Summary.Line.Totals totals, final Summary.Mode mode) {
        super(GuiAxis.X);
        final String ops = GuiHelper.formatCount(totals.operations());
        final String cycle = GuiHelper.formatDuration(totals.durationTicks());
        final double seconds = totals.durationTicks() / (double) Numerics.TICKS_PER_SECOND;
        final String ticks = GuiHelper.formatInUnit(seconds, GuiHelper.RateUnit.TICKS);
        final IKey text = mode == Summary.Mode.THROUGHPUT ? IKey.lang("plannh.summary.totals.throughput", ops, cycle)
            : IKey.lang("plannh.summary.totals.cycles", ops, ticks, cycle);
        fullWidth().coverChildrenHeight(SummaryBody.LINE_H)
            .paddingLeft(SummaryBody.TEXT_X)
            .widgetTheme(PlannhThemes.ROW)
            .child(
                new TextWidget<>(text).name("summary.totals.text")
                    .widgetTheme(PlannhThemes.TEXT_INFO)
                    .textAlign(Alignment.CenterLeft)
                    .fullWidth())
            .tooltipPos(RichTooltip.Pos.NEXT_TO_MOUSE)
            .tooltipBuilder(
                tooltip -> TooltipBuilder.create(tooltip)
                    .row(
                        IKey.lang("plannh.summary.tooltip.totals.title")
                            .style(TooltipTheme.Role.LABEL.code()))
                    .separator()
                    .entry(IKey.lang("plannh.summary.tooltip.totals.operations"), TooltipTheme.Role.IDENTITY, ops)
                    .duration(
                        StatCollector.translateToLocal("plannh.summary.tooltip.totals.duration"),
                        totals.durationTicks(),
                        GuiHelper.RateUnit.SECONDS,
                        false)
                    .flush())
            .tooltipAutoUpdate(true);
    }
}
