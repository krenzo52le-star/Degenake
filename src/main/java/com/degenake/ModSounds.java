package com.degenake;

import net.minecraft.util.ResourceLocation;
import net.minecraft.util.SoundEvent;
import net.minecraftforge.event.RegistryEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

@Mod.EventBusSubscriber(modid = Degenake.ID)
public final class ModSounds {
    public static final SoundEvent CLAW = make("shade.claw"), SCRAPE = make("shade.scrape"),
            CRACK = make("shade.crack"), HUM = make("shade.hum"),
            ROT_STATIC = make("rot.static"),
            SCREAM = make("interceptor.scream"),
            IKIRIS_STEP = make("ikiris.step"), IKIRIS_CREAK = make("ikiris.creak"), IKIRIS_WAKE = make("ikiris.wake"),
            IKIRIS_BURROW = make("ikiris.burrow");

    private static SoundEvent make(String name) {
        ResourceLocation id = new ResourceLocation(Degenake.ID, name);
        return new SoundEvent(id).setRegistryName(id);
    }

    @SubscribeEvent
    public static void register(RegistryEvent.Register<SoundEvent> e) {
        e.getRegistry().registerAll(CLAW, SCRAPE, CRACK, HUM, ROT_STATIC, SCREAM, IKIRIS_STEP, IKIRIS_CREAK, IKIRIS_WAKE, IKIRIS_BURROW);
    }
}
