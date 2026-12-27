package com.degenake;

import com.degenake.maze.Mazes;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.util.text.TextFormatting;
import net.minecraftforge.fml.common.FMLCommonHandler;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.PlayerEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.common.network.NetworkRegistry;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.IMessageHandler;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;
import net.minecraftforge.fml.common.network.simpleimpl.SimpleNetworkWrapper;
import net.minecraftforge.fml.relauncher.Side;
import io.netty.buffer.ByteBuf;

/** The index: which creatures a player has met and which tasks are done. The server keeps it. */
public final class Journal {
    public static final String[] CREATURES = {"cave_dweller", "interceptor", "ikiris", "rot"};
    public static final String[] QUESTS = {"night", "deep", "rot", "cave", "wake", "survive", "tree", "burrow",
            "bed", "exit"};
    public static final int CAVE = 0, INTERCEPTOR = 1, IKIRIS = 2, ROT = 3;
    public static final int Q_NIGHT = 0, Q_DEEP = 1, Q_ROT = 2, Q_CAVE = 3, Q_WAKE = 4, Q_SURVIVE = 5,
            Q_TREE = 6, Q_BURROW = 7, Q_BED = 8, Q_EXIT = 9;
    private static final String MET = "degenakeMet", DONE = "degenakeDone", NIGHT = "degenakeNight";

    /** what the client was last told */
    public static volatile int clientMet, clientDone;

    private static SimpleNetworkWrapper network;

    public static void register() {
        network = NetworkRegistry.INSTANCE.newSimpleChannel(Degenake.ID);
        network.registerMessage(SyncHandler.class, Sync.class, 0, Side.CLIENT);
        network.registerMessage(SawRotHandler.class, SawRot.class, 1, Side.SERVER);
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(new Journal());
    }

    /** ROT.PNG only exists on the client, so the client has to report it. */
    public static void reportRot() {
        network.sendToServer(new SawRot());
    }

    private static NBTTagCompound saved(EntityPlayer p) {
        NBTTagCompound all = p.getEntityData();
        NBTTagCompound kept = all.getCompoundTag(EntityPlayer.PERSISTED_NBT_TAG);   // survives death
        all.setTag(EntityPlayer.PERSISTED_NBT_TAG, kept);
        return kept;
    }

    public static void met(EntityPlayerMP p, int creature) {
        add(p, MET, creature, "degenake.index.new", "degenake.creature." + CREATURES[creature] + ".name");
    }

    public static void done(EntityPlayerMP p, int quest) {
        add(p, DONE, quest, "degenake.index.done", "degenake.quest." + QUESTS[quest] + ".name");
    }

    private static void add(EntityPlayerMP p, String key, int bit, String message, String name) {
        NBTTagCompound tag = saved(p);
        int bits = tag.getInteger(key);
        if ((bits & 1 << bit) != 0) return;
        tag.setInteger(key, bits | 1 << bit);
        TextComponentTranslation text = new TextComponentTranslation(message, new TextComponentTranslation(name));
        text.getStyle().setColor(TextFormatting.DARK_AQUA);
        p.sendMessage(text);
        sync(p);
    }

    private static void sync(EntityPlayerMP p) {
        NBTTagCompound tag = saved(p);
        network.sendTo(new Sync(tag.getInteger(MET), tag.getInteger(DONE)), p);
    }

    @SubscribeEvent
    public void onLogin(PlayerEvent.PlayerLoggedInEvent e) {
        if (e.player instanceof EntityPlayerMP) sync((EntityPlayerMP) e.player);
    }

    @SubscribeEvent
    public void onTick(TickEvent.PlayerTickEvent e) {
        if (e.phase != TickEvent.Phase.END || !(e.player instanceof EntityPlayerMP)) return;
        EntityPlayerMP p = (EntityPlayerMP) e.player;
        if (p.ticksExisted % 10 != 0 || p.isSpectator() || !p.isEntityAlive()) return;

        for (Entity mob : p.world.getEntitiesWithinAABBExcludingEntity(p, p.getEntityBoundingBox().grow(32))) {
            if (mob instanceof EntityShade && sees(p, mob)) {
                met(p, CAVE);
                done(p, Q_CAVE);
            } else if (mob instanceof EntityInterceptor
                    && ((EntityInterceptor) mob).getPhase() != EntityInterceptor.STEVE && sees(p, mob)) {
                met(p, INTERCEPTOR);                        // as Steve it gives nothing away
                done(p, Q_WAKE);
            } else if (mob instanceof EntityIkiris && ((EntityIkiris) mob).getState() != EntityIkiris.TREE
                    && sees(p, mob)) {
                met(p, IKIRIS);
                done(p, Q_TREE);
                if (((EntityIkiris) mob).getState() == EntityIkiris.BURROW) done(p, Q_BURROW);
            }
        }

        BlockPos pos = new BlockPos(p.posX, p.posY + 0.5, p.posZ);
        if (p.dimension == Mazes.DIMENSION) done(p, Q_BED);
        if (p.dimension != 0) return;
        if (p.posY < 30 && !p.world.canSeeSky(pos)) done(p, Q_DEEP);
        long time = p.world.getWorldTime() % 24000;
        boolean night = time > 13000 && time < 23000;
        // not persisted: dying loses it
        if (night) p.getEntityData().setBoolean(NIGHT, true);
        else if (p.getEntityData().getBoolean(NIGHT)) done(p, Q_NIGHT);
    }

    private static boolean sees(EntityPlayerMP p, Entity mob) {
        if (!p.canEntityBeSeen(mob)) return false;
        Vec3d to = new Vec3d(mob.posX - p.posX, mob.posY + mob.height * 0.5 - p.posY - p.getEyeHeight(),
                mob.posZ - p.posZ);
        return to.lengthVector() < 6 || to.normalize().dotProduct(p.getLookVec()) > 0.6;
    }

    public static final class Sync implements IMessage {
        private int met, done;

        public Sync() {
        }

        Sync(int met, int done) {
            this.met = met;
            this.done = done;
        }

        @Override
        public void fromBytes(ByteBuf buf) {
            met = buf.readInt();
            done = buf.readInt();
        }

        @Override
        public void toBytes(ByteBuf buf) {
            buf.writeInt(met);
            buf.writeInt(done);
        }
    }

    public static final class SyncHandler implements IMessageHandler<Sync, IMessage> {
        @Override
        public IMessage onMessage(Sync message, MessageContext ctx) {
            clientMet = message.met;
            clientDone = message.done;
            return null;
        }
    }

    public static final class SawRot implements IMessage {
        @Override
        public void fromBytes(ByteBuf buf) {
        }

        @Override
        public void toBytes(ByteBuf buf) {
        }
    }

    public static final class SawRotHandler implements IMessageHandler<SawRot, IMessage> {
        @Override
        public IMessage onMessage(SawRot message, MessageContext ctx) {
            EntityPlayerMP p = ctx.getServerHandler().player;
            FMLCommonHandler.instance().getWorldThread(ctx.netHandler).addScheduledTask(() -> {
                met(p, ROT);
                done(p, Q_ROT);
            });
            return null;
        }
    }
}
