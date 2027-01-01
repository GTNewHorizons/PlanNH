package com.sbancuz.plannh;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import cpw.mods.fml.common.Mod;
import cpw.mods.fml.common.SidedProxy;
import cpw.mods.fml.common.event.FMLInitializationEvent;
import cpw.mods.fml.common.event.FMLPostInitializationEvent;
import cpw.mods.fml.common.event.FMLPreInitializationEvent;
import cpw.mods.fml.common.event.FMLServerStartingEvent;

// +spotless:off
@Mod(
    modid = PlanNH.MODID,
    version = Tags.VERSION,
    name = "PlanNH",
    acceptedMinecraftVersions = "[1.7.10]",
    dependencies = "required-after:NotEnoughItems@[2.8.148-GTNH,);"
            + "required-after:modularui2@[2.3.55,);"
            + "required-after:gtnhlib@[0.11.5,);"
            + "after:gregtech@[5.09.54.192,);")
//+spotless:on
public class PlanNH {

    public static final String MODID = "plannh";
    public static final Logger LOG = LogManager.getLogger(MODID);

    public static final Background BACKGROUND = new Background();

    @SidedProxy(clientSide = "com.sbancuz.plannh.ClientProxy", serverSide = "com.sbancuz.plannh.CommonProxy")
    public static CommonProxy proxy;

    @Mod.EventHandler
    // preInit "Run before anything else. Read your config, create blocks, items, etc, and register them with the
    // GameRegistry." (Remove if not needed)
    public void preInit(final FMLPreInitializationEvent event) {
        proxy.preInit(event);
    }

    @Mod.EventHandler
    // load "Do your mod setup. Build whatever data structures you care about. Register recipes." (Remove if not needed)
    public void init(final FMLInitializationEvent event) {
        proxy.init(event);
    }

    @Mod.EventHandler
    // postInit "Handle interaction with other mods, complete your setup based on this." (Remove if not needed)
    public void postInit(final FMLPostInitializationEvent event) {
        proxy.postInit(event);
    }

    @Mod.EventHandler
    // register server commands in this event handler (Remove if not needed)
    public void serverStarting(final FMLServerStartingEvent event) {
        proxy.serverStarting(event);
    }
}
