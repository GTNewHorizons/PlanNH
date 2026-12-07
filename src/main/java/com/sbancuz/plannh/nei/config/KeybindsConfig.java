package com.sbancuz.plannh.nei.config;

import net.minecraft.client.gui.GuiScreen;

import org.lwjgl.input.Keyboard;

import codechicken.nei.KeyManager;
import codechicken.nei.api.API;
import codechicken.nei.util.NEIKeyboardUtils;

/** NEI key bindings used by the flowchart. */
public final class KeybindsConfig {

    public static final String UNDO_KEY = "plannh.undo";
    public static final String REDO_KEY = "plannh.redo";
    public static final String REDO_ALT_KEY = "plannh.redo_alt";
    public static final String COVERED_ARROWS_KEY = "plannh.covered_arrows";
    public static final String PORT_DISPLAY_KEY = "plannh.port_display";

    private KeybindsConfig() {}

    public static void register() {
        API.addKeyBind(UNDO_KEY, Keyboard.KEY_Z);
        API.addKeyBind(REDO_KEY, Keyboard.KEY_Z);
        API.addKeyBind(REDO_ALT_KEY, Keyboard.KEY_Y);
        API.addKeyBind(COVERED_ARROWS_KEY, Keyboard.KEY_H);
        API.addKeyBind(PORT_DISPLAY_KEY, Keyboard.KEY_T);
    }

    public static boolean isPortDisplayToggle(final int eventKeyCode) {
        return matches(eventKeyCode, KeyManager.getKeyCode(PORT_DISPLAY_KEY), false);
    }

    public static boolean isUndo(final int eventKeyCode) {
        return matches(eventKeyCode, KeyManager.getKeyCode(UNDO_KEY), false);
    }

    public static boolean isRedo(final int eventKeyCode) {
        return matches(eventKeyCode, KeyManager.getKeyCode(REDO_KEY), true)
            || matches(eventKeyCode, KeyManager.getKeyCode(REDO_ALT_KEY), false);
    }

    /** The toggle of the arrows under the nodes is the key without Ctrl, Shift or Alt. */
    public static boolean isCoveredArrowsToggle(final int eventKeyCode) {
        final int bindingKeyCode = KeyManager.getKeyCode(COVERED_ARROWS_KEY);
        final boolean isAltDown = Keyboard.isKeyDown(Keyboard.KEY_LMENU) || Keyboard.isKeyDown(Keyboard.KEY_RMENU);
        final boolean isModified = GuiScreen.isCtrlKeyDown() || GuiScreen.isShiftKeyDown() || isAltDown;
        return bindingKeyCode > Keyboard.KEY_NONE && eventKeyCode == bindingKeyCode && !isModified;
    }

    static boolean matches(final int eventKeyCode, final int bindingKeyCode, final boolean ctrlDown,
        final boolean shiftDown, final boolean altDown, final boolean requiredShift) {
        return bindingKeyCode > Keyboard.KEY_NONE && eventKeyCode == bindingKeyCode
            && ctrlDown
            && shiftDown == requiredShift
            && !altDown;
    }

    private static boolean matches(final int eventKeyCode, final int bindingKeyCode, final boolean requiredShift) {
        return matches(
            eventKeyCode,
            bindingKeyCode,
            GuiScreen.isCtrlKeyDown(),
            GuiScreen.isShiftKeyDown(),
            Keyboard.isKeyDown(Keyboard.KEY_LMENU) || Keyboard.isKeyDown(Keyboard.KEY_RMENU),
            requiredShift);
    }

    public static String undoName() {
        return shortcutName(UNDO_KEY, NEIKeyboardUtils.CTRL_HASH);
    }

    public static String redoName() {
        return shortcutName(REDO_KEY, NEIKeyboardUtils.CTRL_HASH | NEIKeyboardUtils.SHIFT_HASH);
    }

    public static String redoAltName() {
        return shortcutName(REDO_ALT_KEY, NEIKeyboardUtils.CTRL_HASH);
    }

    public static String coveredArrowsName() {
        return shortcutName(COVERED_ARROWS_KEY, 0);
    }

    public static String portDisplayName() {
        return shortcutName(PORT_DISPLAY_KEY, NEIKeyboardUtils.CTRL_HASH);
    }

    private static String shortcutName(final String ident, final int modifiers) {
        final int keyCode = KeyManager.getKeyCode(ident);
        if (keyCode == Keyboard.KEY_NONE) return "";

        return NEIKeyboardUtils.getKeyName(keyCode, modifiers);
    }
}
