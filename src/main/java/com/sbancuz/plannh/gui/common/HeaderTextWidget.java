package com.sbancuz.plannh.gui.common;

import java.util.function.IntSupplier;

import org.jetbrains.annotations.NotNull;

import com.cleanroommc.modularui.ModularUI;
import com.cleanroommc.modularui.api.drawable.IDrawable;
import com.cleanroommc.modularui.api.widget.Interactable;
import com.cleanroommc.modularui.drawable.DynamicDrawable;
import com.cleanroommc.modularui.drawable.Rectangle;
import com.cleanroommc.modularui.drawable.UITexture;
import com.cleanroommc.modularui.drawable.text.TextRenderer;
import com.cleanroommc.modularui.screen.viewport.GuiContext;
import com.cleanroommc.modularui.theme.WidgetTheme;
import com.cleanroommc.modularui.widget.scroll.HorizontalScrollData;
import com.sbancuz.plannh.gui.GuiLayout;
import com.sbancuz.plannh.gui.theme.PlannhThemes;

/** The editable title of a card fills the free width of the header, and scrolls when the title is wider. */
public class HeaderTextWidget extends FlowchartTextFieldWidget {

    private static final UITexture PENCIL = UITexture.builder()
        .location(ModularUI.ID, "textures/gui/icons.png")
        .imageSize(256, 256)
        .subAreaXYWH(83, 19, 10, 10)
        .textColorType()
        .name("plannh_pencil")
        .build();
    private static final int PENCIL_SIZE = 9;

    public HeaderTextWidget(FlowchartWidget<?, ?> parent) {
        super(parent);
        name("card.header");
        widgetTheme(PlannhThemes.TEXT_FIELD);

        height(GuiLayout.ROW_HEIGHT);
        margin(1);
        setScale(1f);
        expanded();
        getScrollArea().setScrollDataX(new TitleScrollData());
        paddingRight(GuiLayout.TIGHT_GAP + PENCIL_SIZE);
        overlay(this::drawPencil);

        handler.getText()
            .add(
                parent.getData()
                    .getHeader());
    }

    /** A title that is highlighted in {@code editingColor} while it is being edited. */
    public HeaderTextWidget(FlowchartWidget<?, ?> parent, IntSupplier editingColor) {
        this(parent);
        background(
            new DynamicDrawable(() -> isEditing ? new Rectangle().color(editingColor.getAsInt()) : IDrawable.EMPTY));
    }

    @Override
    public @NotNull Result onMousePressed(final int mouseButton) {
        if (mouseButton == 0 && Interactable.hasControlDown() && !isFocused()) return Result.IGNORE;
        return super.onMousePressed(mouseButton);
    }

    /** Draw the pencil after the last letter of the title, unless the last letter is scrolled out of the field. */
    private void drawPencil(final GuiContext context, final int x, final int y, final int width, final int height,
        final WidgetTheme theme) {
        final String title = handler.getText()
            .get(0);
        final float titleWidth = TextRenderer.getFontRenderer()
            .getStringWidth(title) * getScale();
        final int titleEnd = (int) Math.ceil(titleWidth) - getScrollX();
        if (titleEnd > width) return;

        final int pencilY = y + (height - PENCIL_SIZE) / 2;
        PENCIL.draw(context, x + titleEnd + GuiLayout.TIGHT_GAP, pencilY, PENCIL_SIZE, PENCIL_SIZE, theme);
    }

    @Override
    protected void onTextChanged() {
        parent.getData()
            .setHeader(
                handler.getText()
                    .get(0));
    }

    private final class TitleScrollData extends HorizontalScrollData {

        private static final int BAR_HEIGHT = 2;

        private TitleScrollData() {
            super(false, BAR_HEIGHT);
        }

        @Override
        public void setScrollSize(final int textWidth) {
            // MUI2 passes the width without the padding, and then the end of a long title stays hidden
            final int padding = getArea().getPadding()
                .horizontal();
            super.setScrollSize(textWidth + padding);
        }
    }
}
