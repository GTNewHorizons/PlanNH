package com.sbancuz.plannh.gui.node;

import com.cleanroommc.modularui.api.GuiAxis;
import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.drawable.text.TextRenderer;
import com.cleanroommc.modularui.value.IntValue;
import com.cleanroommc.modularui.widgets.TextWidget;
import com.cleanroommc.modularui.widgets.layout.Flow;
import com.cleanroommc.modularui.widgets.textfield.TextFieldWidget;
import com.sbancuz.plannh.data.MachineConfig;
import com.sbancuz.plannh.data.flowchart.balancer.Pin;
import com.sbancuz.plannh.data.setting.CopyCountTarget;
import com.sbancuz.plannh.gui.common.MiddleClickReset;
import com.sbancuz.plannh.gui.common.PickerContent;
import com.sbancuz.plannh.gui.common.ResetTextFieldWidget;
import com.sbancuz.plannh.gui.tooltips.TooltipBuilder;

/**
 * {@link CopiesPanel} has the machine count of a node in a text field. When the player types a count,
 * {@link #pinCopies} pins the machine to {@link Pin#FIXED_COPIES}. {@link #reset} removes the pin on a middle-click.
 */
public final class CopiesPanel extends Flow implements PickerContent, MiddleClickReset {

    private final NodeWidget parent;
    private final MachineConfig config;
    private final int pickerWidth;

    public CopiesPanel(final NodeWidget parent) {
        super(GuiAxis.X);
        this.parent = parent;
        config = parent.getData()
            .getMachineConfig();

        final IKey label = IKey.lang("plannh.gui.node.target.copies");
        final int labelWidth = TextRenderer.getFontRenderer()
            .getStringWidth(label.get());
        pickerWidth = labelWidth + PortPanel.GAP + PortPanel.FIELD_WIDTH;

        final IntValue.Dynamic copies = new IntValue.Dynamic(parent.getData()::configuredCopies, this::pinCopies);
        final TextFieldWidget field = new ResetTextFieldWidget().name("copies.panel.field")
            .size(PortPanel.FIELD_WIDTH, PortPanel.ROW_HEIGHT)
            .value(copies)
            .numbersInt(CopyCountTarget.MIN, CopyCountTarget.MAX);

        name("copies.panel").size(pickerWidth, PortPanel.ROW_HEIGHT)
            .childPadding(PortPanel.GAP)
            .child(new TextWidget<>(label).size(labelWidth, PortPanel.ROW_HEIGHT))
            .child(field)
            .tooltipBuilder(tooltip -> addResetRows(TooltipBuilder.create(tooltip)).flush())
            .tooltipAutoUpdate(true);
    }

    @Override
    public int pickerWidth() {
        return pickerWidth;
    }

    @Override
    public int pickerHeight() {
        return PortPanel.ROW_HEIGHT;
    }

    @Override
    public boolean isExplicit() {
        return config.isCopiesTargeted();
    }

    @Override
    public void reset() {
        parent.commitEdit(() -> config.setTargetKind(Pin.NONE));
    }

    private void pinCopies(final int copies) {
        parent.commitEdit(() -> {
            config.getCopies()
                .setCopies(copies);
            config.setTargetKind(Pin.FIXED_COPIES);
        });
    }
}
