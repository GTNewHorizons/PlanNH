package com.sbancuz.plannh.gui.node;

import java.util.List;
import java.util.regex.Pattern;

import net.minecraft.client.Minecraft;

import com.cleanroommc.modularui.screen.viewport.ModularGuiContext;
import com.sbancuz.plannh.data.MachineConfig;
import com.sbancuz.plannh.data.flowchart.balancer.Pin;
import com.sbancuz.plannh.data.setting.CopyCountTarget;
import com.sbancuz.plannh.gui.common.FlowchartTextFieldWidget;
import com.sbancuz.plannh.gui.theme.PlannhThemes;

/**
 * {@link CopyCountField} is the machine count in the copies line of a node, as text that the player can edit. When the
 * player types a count, {@link #onRemoveFocus} pins the machine to the count. The field doesn't have a box, so the
 * copies line has the height of a text line.
 */
public final class CopyCountField extends FlowchartTextFieldWidget {

    /** One line of text and the padding. */
    public static final int HEIGHT = 11;

    private static final Pattern DIGITS = Pattern.compile("[0-9]*");

    private final NodeWidget node;
    /** The count in the text while the field isn't focused. -1 until the first update. */
    private int shown = -1;

    public CopyCountField(final NodeWidget node) {
        super(node);
        this.node = node;
        name("node.info.copies.field");
        widgetTheme(PlannhThemes.CARD_FIELD);
        height(HEIGHT);
        padding(1);
        pencil();

        handler.setPattern(DIGITS);
        handler.setMaxCharacters(
            String.valueOf(CopyCountTarget.MAX)
                .length());
    }

    /** Show the count that the machine runs at, unless the player is typing. */
    @Override
    public void onUpdate() {
        super.onUpdate();
        if (isFocused()) return;

        final int copies = node.getData()
            .configuredCopies();
        if (copies == shown) return;
        shown = copies;
        final List<String> lines = handler.getText();
        lines.clear();
        lines.add(String.valueOf(copies));
        fitWidth();
    }

    @Override
    protected void onTextChanged() {
        fitWidth();
    }

    /** Pin the machine to the typed count. The count doesn't change when the field is empty. */
    @Override
    public void onRemoveFocus(final ModularGuiContext context) {
        super.onRemoveFocus(context);
        final String typed = firstLine();
        shown = -1;
        if (typed.isEmpty() || !isValid()) return;

        final int copies = Integer.parseInt(typed);
        node.commitEdit(() -> {
            final MachineConfig config = node.getData()
                .getMachineConfig();
            config.getCopies()
                .setCopies(copies);
            config.setTargetKind(Pin.FIXED_COPIES);
        });
    }

    private void fitWidth() {
        final int PADDING_AND_CURSOR = 3;
        final int textWidth = Minecraft.getMinecraft().fontRenderer.getStringWidth(firstLine());
        width(textWidth + PADDING_AND_CURSOR + PENCIL_SPACE);
        scheduleResize();
    }
}
