package com.sbancuz.plannh.gui.common;

import com.cleanroommc.modularui.api.widget.IWidget;
import com.cleanroommc.modularui.drawable.GuiTextures;
import com.cleanroommc.modularui.widgets.Dialog;

/** A popup of choices under the mouse, closed once the widget that opened it goes away. */
public final class SelectionPicker extends Dialog<Void> {

    private final IWidget owner;

    public SelectionPicker(final IWidget owner, final PickerContent content) {
        super("selection.picker");
        this.owner = owner;

        // Keep the whole popup on screen, to the left of and below the mouse
        final int width = content.pickerWidth() + 8;
        final int height = content.pickerHeight() + 8;
        final var context = owner.getContext();
        final var screen = context.getScreenArea();
        final int x = Math.clamp(context.getAbsMouseX() - width, 0, Math.max(0, screen.width - width));
        final int y = Math.clamp(context.getAbsMouseY(), 0, Math.max(0, screen.height - height));

        size(width, height);
        pos(x, y);
        padding(4);
        background(GuiTextures.MC_BACKGROUND);
        setCloseOnOutOfBoundsClick(true);
        child(content);
    }

    @Override
    public void onUpdate() {
        super.onUpdate();
        for (IWidget widget = owner; widget != null; widget = widget.getParent()) {
            if (widget.isValid() && widget.isEnabled()) continue;
            closeIfOpen();
            return;
        }
    }
}
