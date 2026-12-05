package com.sbancuz.plannh.gui.common;

import org.jetbrains.annotations.Nullable;

import com.cleanroommc.modularui.api.GuiAxis;

public class FlowchartFlow extends ContentFlow implements IFlowchartDraggable {

    @Nullable
    private final FlowchartWidget<?, ?> parent;

    public FlowchartFlow(GuiAxis axis, @Nullable FlowchartWidget<?, ?> parent) {
        super(axis);
        this.parent = parent;
    }

    public static FlowchartFlow row(FlowchartWidget<?, ?> parent) {
        return new FlowchartFlow(GuiAxis.X, parent);
    }

    public static FlowchartFlow col(FlowchartWidget<?, ?> parent) {
        return new FlowchartFlow(GuiAxis.Y, parent);
    }

    public static FlowchartFlow column(FlowchartWidget<?, ?> parent) {
        return new FlowchartFlow(GuiAxis.Y, parent);
    }

    @Override
    @Nullable
    public FlowchartWidget<?, ?> getFlowchartParent() {
        return parent;
    }
}
