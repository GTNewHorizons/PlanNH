package com.sbancuz.plannh.gui.group;

import static com.sbancuz.plannh.data.flowchart.Group.GROUP_MIN_W;

import java.util.SortedMap;
import java.util.UUID;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.api.layout.IViewportStack;
import com.cleanroommc.modularui.drawable.DynamicDrawable;
import com.cleanroommc.modularui.drawable.GuiTextures;
import com.cleanroommc.modularui.drawable.Rectangle;
import com.cleanroommc.modularui.utils.Alignment;
import com.cleanroommc.modularui.utils.Color;
import com.cleanroommc.modularui.utils.TreeUtil;
import com.cleanroommc.modularui.value.BoolValue;
import com.cleanroommc.modularui.widget.sizer.Area;
import com.cleanroommc.modularui.widgets.ButtonWidget;
import com.cleanroommc.modularui.widgets.ToggleButton;
import com.cleanroommc.modularui.widgets.layout.Flow;
import com.sbancuz.plannh.data.flowchart.Group;
import com.sbancuz.plannh.data.flowchart.MachineGroup;
import com.sbancuz.plannh.gui.CanvasWidget;
import com.sbancuz.plannh.gui.GuiIcon;
import com.sbancuz.plannh.gui.GuiLayout;
import com.sbancuz.plannh.gui.PlannhColors;
import com.sbancuz.plannh.gui.common.CloseButtonWidget;
import com.sbancuz.plannh.gui.common.FlowchartFlow;
import com.sbancuz.plannh.gui.common.FlowchartWidget;
import com.sbancuz.plannh.gui.common.HeaderTextWidget;
import com.sbancuz.plannh.gui.common.SummaryFilterButton;
import com.sbancuz.plannh.gui.knot.KnotWidget;

import lombok.Getter;

public abstract class GroupWidget<G extends Group> extends FlowchartWidget<GroupWidget<G>, G> {

    @Getter
    protected final GroupAreaWidget areaWidget;

    public static <G extends Group> GroupWidget<?> of(CanvasWidget canvas, G group) {
        if (group instanceof MachineGroup machineGroup) return new MachineGroupWidget(canvas, machineGroup);
        return new SimpleGroupWidget(canvas, group);
    }

    protected GroupWidget(CanvasWidget canvas, G data) {
        super(canvas, data);
        areaWidget = new GroupAreaWidget(this);

        coverChildren(GROUP_MIN_W, 0);

        final Rectangle groupFrame = new Rectangle().hollow(2);
        final Rectangle cardFrame = new Rectangle().hollow(1);
        background(
            new DynamicDrawable(() -> groupFrame.color(Color.withAlpha(data.getColor(), 255))),
            new DynamicDrawable(() -> cardFrame.color(PlannhColors.CARD_FRAME.getColor())));

        data.getChildren()
            .values()
            .forEach(subData -> {
                FlowchartWidget<?, ?> widget = FlowchartWidget.getFlowchartWidgetFromData(canvas, subData);
                widget.setDataContainer(data.getChildren());
                areaWidget.child(widget);
            });

        name("group");

        Flow mainColumn = Flow.col()
            .name("group.column")
            .coverChildren(GROUP_MIN_W, 0)
            .collapseDisabledChild();

        Flow topRow = getTopRow();
        Flow buttonRow = getButtonRow();

        topRow.child(buttonRow);

        mainColumn.child(topRow);
        mainColumn.child(areaWidget);

        child(mainColumn);
    }

    protected Flow getTopRow() {
        final Rectangle groupFill = new Rectangle();
        final Rectangle cardFrame = new Rectangle().hollow(1);
        return FlowchartFlow.row(this)
            .name("group.header")
            .coverChildrenHeight()
            .fullWidth()
            .childPadding(GuiLayout.TIGHT_GAP)
            .padding(2, 0)
            .background(
                new DynamicDrawable(() -> groupFill.color(data.getColor())),
                new DynamicDrawable(() -> cardFrame.color(PlannhColors.CARD_FRAME.getColor())))
            .mainAxisAlignment(Alignment.MainAxis.SPACE_BETWEEN)
            .child(getTitle());
    }

    /** The editable title and its pencil. */
    protected Flow getTitle() {
        return new HeaderTextWidget(this, data::getColor).height(20)
            .setScale(1.5f)
            .withPencil();
    }

    protected Flow getButtonRow() {
        return FlowchartFlow.row(this)
            .name("group.buttons")
            .coverChildren()
            .childPadding(GuiLayout.TIGHT_GAP)
            .reverseLayout()
            .child(
                new CloseButtonWidget(this).size(GuiLayout.BUTTON)
                    .marginRight(0))
            .child(new SummaryFilterButton(this).size(GuiLayout.BUTTON))
            .child(
                new ToggleButton().name("group.coverChildren")
                    .size(GuiLayout.BUTTON)
                    .value(new BoolValue.Dynamic(data::isCoverChildren, val -> {
                        data.setCoverChildren(val);
                        areaWidget.configureCoverChildren();
                    }))
                    .overlay(GuiIcon.COVER_CHILDREN.asIcon())
                    .addTooltipLine(IKey.lang("plannh.gui.group.cover_children")))
            .child(
                new ButtonWidget<>().name("group.color")
                    .size(GuiLayout.BUTTON)
                    .overlay(
                        GuiTextures.COLOR_WHEEL.asIcon()
                            .size(10))
                    .onMousePressed(_ -> {
                        canvas.toggleColorPicker(data);
                        return true;
                    })
                    .addTooltipLine(IKey.lang("plannh.gui.group.color")));
    }

    /** A knot badge doesn't join a group, because a knot is in the knot list of the chart. */
    public boolean canContain(FlowchartWidget<?, ?> widget) {
        return !(widget instanceof KnotWidget) && TreeUtil.findParent(this, parent -> parent == widget) == null
            && areaWidget.getArea()
                .contains(widget.getPositionedArea())
            && canAddToGroup(widget);
    }

    public abstract boolean canAddToGroup(FlowchartWidget<?, ?> widget);

    public void joinGroup(FlowchartWidget<?, ?> widget) {
        areaWidget.child(widget);
        widget.setDataContainer(data.getChildren());
    }

    public void leaveGroup(FlowchartWidget<?, ?> widget) {}

    @Override
    public void removeFromGraph() {
        areaWidget.getChildren()
            .stream()
            .filter(w -> w instanceof FlowchartWidget<?, ?>)
            .map(w -> (FlowchartWidget<?, ?>) w)
            .forEach(FlowchartWidget::removeFromGraph);
        super.removeFromGraph();
    }

    @Override
    protected SortedMap<UUID, ? super G> getDefaultContainer() {
        return canvas.getGraph()
            .getGroups();
    }

    public int contentAreaOffset() {
        return areaWidget.getArea().y - getArea().y;
    }

    @Override
    public boolean isObstacle() {
        return false;
    }

    @Override
    public boolean isInside(final IViewportStack stack, final int mx, final int my, final boolean absolute) {
        if (!super.isInside(stack, mx, my, absolute)) return false;

        // Ignore the GroupAreaWidget
        final int x = absolute ? stack.unTransformX(mx, my) : mx;
        final int y = absolute ? stack.unTransformY(mx, my) : my;
        final Area groupArea = getArea();
        final Area contentArea = areaWidget.getArea();
        final int left = contentArea.x - groupArea.x;
        final int top = contentArea.y - groupArea.y;
        final boolean isInContent = x >= left && x < left + contentArea.w() && y >= top && y < top + contentArea.h();
        return !isInContent;
    }
}
