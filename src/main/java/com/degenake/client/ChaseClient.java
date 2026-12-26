package com.degenake.client;

import com.degenake.EntityInterceptor;
import com.degenake.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.MovingSound;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.text.TextComponentString;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import java.util.Random;

/** While the interceptor is after someone: it screams, and the chat fills up. Then nothing at all. */
public class ChaseClient {
    private final Random random = new Random();
    private EntityInterceptor hunter;
    private Scream scream;
    private int age, wait;

    public void start(EntityInterceptor e) {
        if (hunter != null) return;
        hunter = e;
        age = 0;
        wait = 0;
        scream = new Scream(e);
        Minecraft.getMinecraft().getSoundHandler().playSound(scream);
    }

    @SubscribeEvent
    public void onTick(TickEvent.ClientTickEvent event) {
        Minecraft mc = Minecraft.getMinecraft();
        if (event.phase != TickEvent.Phase.END || hunter == null || mc.isGamePaused()) return;
        if (mc.world == null || hunter.world != mc.world || hunter.isDead) {       // cut off mid-scream
            mc.getSoundHandler().stopSound(scream);
            mc.ingameGUI.getChatGUI().clearChatMessages(false);
            hunter = null;
            return;
        }
        age++;
        if (--wait > 0) return;
        float near = Math.min(1, age / 300F);                  // one line a second at first, then a flood
        wait = Math.max(1, Math.round(20 * (1 - near)));
        StringBuilder line = new StringBuilder("WHY");
        for (int i = (int) (near * near * random.nextInt(14)); i > 0; i--) line.append(" WHY");
        mc.ingameGUI.getChatGUI().printChatMessage(new TextComponentString(line.toString()));
    }

    /** follows the thing around, so it is louder the closer it is */
    private static final class Scream extends MovingSound {
        private final EntityInterceptor source;

        Scream(EntityInterceptor source) {
            super(ModSounds.SCREAM, SoundCategory.HOSTILE);
            this.source = source;
            repeat = true;
            repeatDelay = 0;
            volume = 5;
            update();
        }

        @Override
        public void update() {
            if (source.isDead) {
                donePlaying = true;
                return;
            }
            xPosF = (float) source.posX;
            yPosF = (float) source.posY;
            zPosF = (float) source.posZ;
        }
    }
}
