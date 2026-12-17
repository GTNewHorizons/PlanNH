package com.sbancuz.plannh.gui.common;

import com.cleanroommc.modularui.ModularUI;
import com.cleanroommc.modularui.drawable.UITexture;
import com.cleanroommc.modularui.theme.WidgetThemeKey;
import com.cleanroommc.modularui.widget.Widget;

/** A pencil that marks the text next to it as editable, in the text colour of {@code theme}. */
public class PencilWidget extends Widget<PencilWidget> implements IFlowchartDraggable {

    private static final UITexture PENCIL_TEXTURE = UITexture.builder()
        .location(ModularUI.ID, "textures/gui/icons.png")
        .imageSize(256, 256)
        .subAreaXYWH(83, 19, 10, 10)
        .textColorType()
        .name("plannh_pencil")
        .build();
    private static final int PENCIL_SIZE = 9;

    private final FlowchartWidget<?, ?> parent;

    public PencilWidget(final FlowchartWidget<?, ?> parent, final WidgetThemeKey<?> theme) {
        this.parent = parent;
        name("pencil");
        widgetTheme(theme);
        size(PENCIL_SIZE);
        overlay(PENCIL_TEXTURE);
    }

    @Override
    public FlowchartWidget<?, ?> getFlowchartParent() {
        return parent;
    }
}
