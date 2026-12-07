package com.sbancuz.plannh.gui;

import com.cleanroommc.modularui.api.drawable.IDrawable;
import com.cleanroommc.modularui.drawable.ColorType;
import com.cleanroommc.modularui.drawable.UITexture;
import com.cleanroommc.modularui.screen.viewport.GuiContext;
import com.cleanroommc.modularui.theme.WidgetTheme;
import com.sbancuz.plannh.PlanNH;

/** UI sprites; source attribution and licenses are in assets/plannh/licenses/. */
public enum GuiIcon implements IDrawable {

    UNDO("undo"),
    REDO("redo"),
    AUTO_LAYOUT("compact/align-center", 9),
    GRID("grid-3x3"),
    GROUP("folder"),
    NOTE("note"),
    SHARE("share"),
    COPY("copy"),
    IMPORT("clipboard"),
    MACHINE("cpu"),
    FILTER("filter"),
    LOCK("lock", 10),
    RATE("graph", 10),
    PROPERTIES("properties", 10),
    SETTINGS("settings", 10),
    COVER_CHILDREN("fit-children", 10),
    DELETE("delete", 10),
    FLOWCHART("flowchart", 16),
    FOLDED("chevron-down"),
    UNFOLDED("chevron-up"),
    CYCLES("repeat"),
    THROUGHPUT("hourglass"),
    SECTIONS("eye"),
    COVERED_ARROWS("eye"),
    CHECKBOX("checkbox"),
    CHECKBOX_ON("checkbox-on"),
    CHECK("check");

    private final UITexture texture;
    private final int size;

    private GuiIcon(final String asset) {
        this(asset, 12);
    }

    private GuiIcon(final String asset, final int size) {
        texture = UITexture.fullImage(PlanNH.MODID, "gui/" + asset, ColorType.ICON);
        this.size = size;
    }

    // `asIcon()` sizes the icon from the default width and height
    @Override
    public int getDefaultWidth() {
        return size;
    }

    @Override
    public int getDefaultHeight() {
        return size;
    }

    public UITexture texture() {
        return texture;
    }

    @Override
    public void draw(final GuiContext context, final int x, final int y, final int width, final int height,
        final WidgetTheme widgetTheme) {
        texture.draw(context, x, y, width, height, widgetTheme);
    }
}
