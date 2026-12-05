package com.sbancuz.plannh.gui.node;

import com.cleanroommc.modularui.api.GuiAxis;
import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.drawable.text.TextRenderer;
import com.cleanroommc.modularui.utils.Alignment;
import com.cleanroommc.modularui.value.IntValue;
import com.cleanroommc.modularui.widgets.TextWidget;
import com.cleanroommc.modularui.widgets.layout.Flow;
import com.cleanroommc.modularui.widgets.textfield.TextFieldWidget;
import com.sbancuz.plannh.data.setting.CopyCountTarget;
import com.sbancuz.plannh.gui.GuiLayout;
import com.sbancuz.plannh.gui.common.PickerContent;
import com.sbancuz.plannh.gui.common.ResetRow;
import com.sbancuz.plannh.gui.common.ResetTextFieldWidget;
import com.sbancuz.plannh.gui.common.SelectionGrid;
import com.sbancuz.plannh.gui.tooltips.TooltipBuilder;

/**
 * {@link CopiesPanel} has the grid of the node's profiles. The panel gets a row with the machine count of the node when
 * {@link NodeWidget#isCopiesTargeted} is true.
 */
public final class CopiesPanel extends Flow implements PickerContent {

    private final NodeWidget parent;
    private final int pickerWidth;
    private final int pickerHeight;

    public CopiesPanel(final NodeWidget parent, final SelectionGrid profiles) {
        super(GuiAxis.Y);
        this.parent = parent;
        name("copies.panel").childPadding(GuiLayout.GAP)
            .crossAxisAlignment(Alignment.CrossAxis.START)
            .child(profiles);

        int width = profiles.pickerWidth();
        int height = profiles.pickerHeight();
        if (parent.isCopiesTargeted()) {
            final IKey label = IKey.lang("plannh.gui.node.target.copies");
            final int labelWidth = TextRenderer.getFontRenderer()
                .getStringWidth(label.get());
            child(copiesRow(label, labelWidth));
            width = Math.max(width, labelWidth + GuiLayout.GAP + PortPanel.FIELD_WIDTH);
            height += GuiLayout.GAP + GuiLayout.ROW_HEIGHT;
        }

        pickerWidth = width;
        pickerHeight = height;
        size(width, height);
    }

    @Override
    public int pickerWidth() {
        return pickerWidth;
    }

    @Override
    public int pickerHeight() {
        return pickerHeight;
    }

    /**
     * Return the row of the machine count. The player resets the count to {@link CopyCountTarget#MIN} with a
     * middle-click on the row.
     */
    private ResetRow copiesRow(final IKey label, final int labelWidth) {
        final IntValue.Dynamic copies = new IntValue.Dynamic(parent.getData()::configuredCopies, parent::editCopies);
        final TextFieldWidget field = new ResetTextFieldWidget().name("copies.panel.field")
            .size(PortPanel.FIELD_WIDTH, GuiLayout.ROW_HEIGHT)
            .value(copies)
            .numbersInt(CopyCountTarget.MIN, CopyCountTarget.MAX);

        final ResetRow row = new ResetRow(
            null,
            () -> copies.getIntValue() != CopyCountTarget.MIN,
            () -> parent.editCopies(CopyCountTarget.MIN));
        row.name("copies.panel.row")
            .fullWidth()
            .height(GuiLayout.ROW_HEIGHT)
            .childPadding(GuiLayout.GAP)
            .child(new TextWidget<>(label).size(labelWidth, GuiLayout.ROW_HEIGHT))
            .child(field)
            .tooltipBuilder(
                tooltip -> row.addResetRows(TooltipBuilder.create(tooltip))
                    .flush())
            .tooltipAutoUpdate(true);
        return row;
    }
}
