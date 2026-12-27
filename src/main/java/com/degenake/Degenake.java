package com.degenake;

import com.degenake.maze.Mazes;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.SidedProxy;
import net.minecraftforge.fml.common.event.FMLPreInitializationEvent;
import net.minecraftforge.fml.common.event.FMLServerStartingEvent;
import net.minecraftforge.fml.common.registry.EntityRegistry;

@Mod(modid = Degenake.ID, name = "Degenake", version = "1.3", acceptedMinecraftVersions = "[1.12.2]")
public class Degenake {
    public static final String ID = "degenake";

    @SidedProxy(clientSide = "com.degenake.client.ClientProxy", serverSide = "com.degenake.CommonProxy")
    public static CommonProxy proxy;

    @Mod.EventHandler
    public void preInit(FMLPreInitializationEvent event) {
        EntityRegistry.registerModEntity(new ResourceLocation(ID, "ikiris"), EntityIkiris.class,
                ID + ".ikiris", 1, this, 96, 1, true, 0x050505, 0x2E3A22);
        EntityRegistry.registerModEntity(new ResourceLocation(ID, "cave_dweller"), EntityShade.class,
                ID + ".cave_dweller", 2, this, 96, 1, true, 0x050505, 0xFFFFFF);
        EntityRegistry.registerModEntity(new ResourceLocation(ID, "interceptor"), EntityInterceptor.class,
                ID + ".interceptor", 3, this, 96, 1, true, 0x050505, 0x00AFAF);
        Mazes.register();
        Journal.register();
        proxy.preInit();
    }

    @Mod.EventHandler
    public void serverStarting(FMLServerStartingEvent event) {
        event.registerServerCommand(new Mazes.Command());
    }
}
