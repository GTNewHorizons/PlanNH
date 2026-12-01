package com.sbancuz.plannh.gui.node;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.drawable.DynamicDrawable;
import com.cleanroommc.modularui.drawable.Rectangle;
import com.cleanroommc.modularui.screen.RichTooltip;
import com.cleanroommc.modularui.utils.Alignment;
import com.cleanroommc.modularui.widget.Widget;
import com.cleanroommc.modularui.widgets.layout.Flow;
import com.sbancuz.plannh.data.flowchart.Graph;
import com.sbancuz.plannh.data.flowchart.Node;
import com.sbancuz.plannh.data.flowchart.Plan;
import com.sbancuz.plannh.data.flowchart.Port;
import com.sbancuz.plannh.data.flowchart.balancer.BalanceResult;
import com.sbancuz.plannh.data.flowchart.balancer.Balancer;
import com.sbancuz.plannh.gui.GuiHelper;
import com.sbancuz.plannh.gui.GuiHelper.RateUnit;
import com.sbancuz.plannh.gui.PlannhColors;
import com.sbancuz.plannh.gui.common.FlowchartFlow;
import com.sbancuz.plannh.gui.common.FlowchartTextWidget;
import com.sbancuz.plannh.gui.common.FlowchartWidget;
import com.sbancuz.plannh.gui.common.IFlowchartDraggable;
import com.sbancuz.plannh.gui.theme.PlannhThemes;
import com.sbancuz.plannh.gui.tooltips.TooltipBuilder;

class ThroughputFold extends NodeFold {

    private static final String LANG = "plannh.gui.node.throughput.";

    /** The square that opens a row. Big enough to read a hue at, small enough not to crowd the name. */
    private static final int PIN = 7;

    private final Node data;

    /** The rows carrying a rate, so a change of shift can reach the tooltips they own. */
    private final List<Flow> rateRows = new ArrayList<>();

    private BalanceResult lastBalance;
    private RateUnit lastUnit;
    private boolean lastShift;

    public ThroughputFold(final NodeWidget node) {
        super(
            node,
            () -> node.getData()
                .isThroughputOpen());
        name("fold.throughput");

        data = node.getData();
        lastBalance = balance();
        lastUnit = rateUnit();
        lastShift = GuiHelper.shiftHeld();

        onUpdateListener(w -> {
            // A rate comes from the last solve of the chart. The solve finishes on a worker thread after the edit. The
            // unit is the reader's choice and changes the value of each row. Shift changes the tooltips of the rows.
            final BalanceResult current = balance();
            final RateUnit unit = rateUnit();
            final boolean shift = GuiHelper.shiftHeld();
            if (current != lastBalance || unit != lastUnit) {
                lastBalance = current;
                lastUnit = unit;
                markStale();
            }
            if (shift != lastShift) {
                lastShift = shift;
                rateRows.forEach(Flow::markTooltipDirty);
            }
        }, true);
    }

    @Override
    protected void rebuild() {
        removeAll();
        rateRows.clear();

        final Balancer.NodeBalance balance = node.balance();
        final int duration = balance == null ? 0 : balance.durationPerOp();
        if (balance != null && !hasPlannedThroughput(balance)) {
            scheduleResize();
            return;
        }
        if (duration <= 0) {
            child(hint(LANG + "unbalanced"));
            scheduleResize();
            return;
        }

        final RateUnit unit = rateUnit();
        rates(true, data.getInputs(), balance.effectiveInputs(), duration, unit);
        rates(false, data.getOutputs(), balance.effectiveOutputs(), duration, unit);

        scheduleResize();
    }

    static boolean hasPlannedThroughput(final Balancer.NodeBalance balance) {
        return balance != null && balance.operations() > 0;
    }

    /** One row per port moving this way, and nothing at all when none is. */
    private void rates(final boolean input, final List<Port<?>> ports, final Map<Integer, Double> perCycle,
        final int duration, final RateUnit unit) {
        for (int i = 0; i < ports.size(); i++) {
            final Double rate = perCycle.get(i);
            if (rate == null || rate <= 0) continue;

            final Flow row = rateRow(ports.get(i), i, input, rate, duration, unit);
            rateRows.add(row);
            child(row);
        }
    }

    private Flow rateRow(final Port<?> port, final int portIndex, final boolean input, final double perCycle,
        final int duration, final RateUnit unit) {
        // The summary's shape: the bar, the name and the value are siblings in one row. The bar is
        // pixels, so it takes what it takes, and the two texts are given caps out of the rest - a name
        // wrapped at its own cap measures to the height it is drawn at, whatever the row turns out to
        // be. Nothing is nested inside the name either: a width handed down through two rows is a
        // width that is not there yet.
        return FlowchartFlow.row(node)
            .name("throughput.rate")
            .fullWidth()
            .marginBottom(ROW_GAP)
            .coverChildrenHeight()
            .childPadding(2)
            .mainAxisAlignment(Alignment.MainAxis.SPACE_BETWEEN)
            .tooltipBuilder(tooltip -> writeTooltip(tooltip, port, portIndex, input, perCycle, duration))
            .child(
                FlowchartFlow.row(node)
                    .widthRel(LABEL_RATIO)
                    .crossAxisAlignment(Alignment.CrossAxis.START)
                    .coverChildrenHeight()
                    .childPadding(2)
                    .child(new SquareIndicator(node, port, input))
                    .child(
                        new FlowchartTextWidget(IKey.str(port.getDisplayName()), node).textAlign(Alignment.CenterLeft)))
            .child(
                new FlowchartTextWidget(IKey.str(PortWidget.rateText(port, perCycle, duration, unit)), node)
                    .widgetTheme(input ? PlannhThemes.CARD_INPUT : PlannhThemes.CARD_OUTPUT)
                    .widthRel(1 - LABEL_RATIO)
                    .textAlign(Alignment.CenterRight));
    }

    private void writeTooltip(final RichTooltip tooltip, final Port<?> port, final int portIndex, final boolean input,
        final double perCycle, final int duration) {
        tooltip.addFromItem(
            port.getAllStacks()
                .getFirst().item);

        final TooltipBuilder out = TooltipBuilder.create(tooltip);
        PortWidget.writeThroughput(out, data, port, input, portIndex, perCycle, duration);
        out.flush();
    }

    private BalanceResult balance() {
        final Graph graph = node.getCanvas()
            .getGraph();
        return graph.balance();
    }

    private static RateUnit rateUnit() {
        return Plan.getInstance()
            .getSummary()
            .getRateUnit();
    }

    private static final class SquareIndicator extends Widget<SquareIndicator> implements IFlowchartDraggable {

        private final NodeWidget node;

        private SquareIndicator(final NodeWidget node, final Port<?> port, final boolean input) {
            this.node = node;
            name("throughput.rate.pin");
            width(PIN);
            fullHeight();

            background(
                new DynamicDrawable(() -> new Rectangle().color(port.getPinColor(input))),
                new DynamicDrawable(
                    () -> new Rectangle().hollow()
                        .color(PlannhColors.PANEL_BG.getColor())));
        }

        @Override
        public FlowchartWidget<?, ?> getFlowchartParent() {
            return node;
        }
    }
}
