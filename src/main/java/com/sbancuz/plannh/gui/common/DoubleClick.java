package com.sbancuz.plannh.gui.common;

import net.minecraft.client.Minecraft;

/** {@code DoubleClick} pairs the presses of one widget into double clicks. MUI2 doesn't have a double-click event. */
public final class DoubleClick {

    private static final long DOUBLE_CLICK_MILLIS = 300;

    private long lastPressMillis;

    public boolean completesWithPress() {
        final long now = Minecraft.getSystemTime();
        final boolean isDoubleClick = now - lastPressMillis < DOUBLE_CLICK_MILLIS;
        lastPressMillis = isDoubleClick ? 0 : now;
        return isDoubleClick;
    }
}
