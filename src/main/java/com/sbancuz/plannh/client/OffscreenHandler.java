package com.sbancuz.plannh.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.KeyBinding;

import org.lwjgl.input.Keyboard;

import com.sbancuz.offscreen.api.OffscreenAPI;
import com.sbancuz.offscreen.window.Window;
import com.sbancuz.plannh.gui.FlowchartGui;

import cpw.mods.fml.client.registry.ClientRegistry;
import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.InputEvent;

/** Offscreen class references, isolated. Only initialize when the offscreen mod is loaded. */
public final class OffscreenHandler {

    // the Offscreen move key, the NEI mob overlay, and the vanilla stream pause default to F7
    private static final KeyBinding toggleSecondScreenKey = new KeyBinding(
        "key.neiflowchart.secondscreen",
        Keyboard.KEY_F10,
        "key.categories.neiflowchart");

    private Window secondScreenWindow;

    private OffscreenHandler() {}

    public static void init() {
        ClientRegistry.registerKeyBinding(toggleSecondScreenKey);
        FMLCommonHandler.instance()
            .bus()
            .register(new OffscreenHandler());
    }

    @SubscribeEvent
    public void onKeyInput(final InputEvent.KeyInputEvent event) {
        if (toggleSecondScreenKey.isPressed()) {
            if (OffscreenAPI.isOpen(secondScreenWindow)) {
                OffscreenAPI.close(secondScreenWindow);
                secondScreenWindow = null;
            } else {
                secondScreenWindow = OffscreenAPI.open(this::createHostedFlowchart);
                OffscreenAPI.setTitle(secondScreenWindow, "PlanNH Planner");
            }
        }
    }

    private FlowchartGui createHostedFlowchart() {
        final FlowchartGui flowchart = FlowchartGui.create(null);

        // Offscreen runs `Window.update()` on the client tick before the first `Window.tryRenderFrame()` calls
        // `setWorldAndResolution()`. NEI's `LayoutManager.layout()` reads `mc` of the `GuiContainer` in that
        // `Window.update()`, so set `mc` here
        flowchart.mc = Minecraft.getMinecraft();
        return flowchart;
    }
}
