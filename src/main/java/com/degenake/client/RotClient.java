package com.degenake.client;

import com.degenake.Degenake;
import com.degenake.ModSounds;
import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.model.ModelPlayer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.command.CommandBase;
import net.minecraft.command.ICommandSender;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import java.util.Random;

/**
 * ROT.PNG. A plain black player who leans out from behind a corner in the mines and is gone a moment
 * after he gets on your screen. He lives only on your client: no hitbox, no drops, nobody else sees him.
 */
public class RotClient {
    private static final ResourceLocation TEXTURE = new ResourceLocation(Degenake.ID, "textures/rot.png");
    private final ModelPlayer model = new ModelPlayer(0F, false);
    private final Random random = new Random();

    private World world;
    private Vec3d feet, head;
    private float yaw, lean;
    private int seen, age;
    private int nextVisit = visitDelay(), nextStatic = staticDelay();
    private boolean forced;

    private int visitDelay() {
        return 9600 + random.nextInt(14400);          // 8-20 minutes underground
    }

    private int staticDelay() {
        return 14400 + random.nextInt(21600);         // 12-30 minutes of play
    }

    @SubscribeEvent
    public void onTick(TickEvent.ClientTickEvent e) {
        Minecraft mc = Minecraft.getMinecraft();
        EntityPlayerSP player = mc.player;
        if (e.phase != TickEvent.Phase.END || mc.isGamePaused()) return;
        if (mc.world == null || player == null || mc.world != world) {
            world = mc.world;
            feet = null;
            return;
        }
        if (--nextStatic <= 0) {
            interference(player);
            nextStatic = staticDelay();
        }
        if (feet != null) {
            age++;
            if (seen > 0 && --seen == 0 || age > 1200 || player.getDistance(feet.x, feet.y, feet.z) < 4) {
                feet = null;
            }
            return;
        }
        BlockPos at = new BlockPos(player);
        boolean mine = world.provider.getDimension() == 0 && at.getY() < 56 && !world.canSeeSky(at);
        if (forced || mine && --nextVisit <= 0) {
            if (forced || nextVisit % 40 == 0) {
                if (appear(player)) {
                    forced = false;
                    nextVisit = visitDelay();
                }
            }
        }
    }

    private void interference(EntityPlayerSP player) {
        player.playSound(ModSounds.ROT_STATIC, 0.8F, 0.9F + random.nextFloat() * 0.2F);
    }

    private boolean open(BlockPos pos) {
        return world.getBlockState(pos).getCollisionBoundingBox(world, pos) == Block.NULL_AABB
                && !world.getBlockState(pos).getMaterial().isLiquid();
    }

    private boolean clear(Vec3d from, Vec3d to) {
        return world.rayTraceBlocks(from, to, false, true, false) == null;
    }

    /** Find a corner: he stands hidden in one cell and leans into the visible one beside it. */
    private boolean appear(EntityPlayerSP player) {
        Vec3d eyes = player.getPositionEyes(1);
        for (int i = 0; i < 1500; i++) {
            double a = random.nextDouble() * Math.PI * 2, r = 8 + random.nextInt(20);
            BlockPos cell = new BlockPos(player.posX + Math.cos(a) * r, player.posY + random.nextInt(9) - 4,
                    player.posZ + Math.sin(a) * r);
            if (!open(cell) || !open(cell.up()) || open(cell.down()) || world.canSeeSky(cell)) continue;
            Vec3d mid = new Vec3d(cell.getX() + 0.5, cell.getY(), cell.getZ() + 0.5);
            double dx = eyes.x - mid.x, dz = eyes.z - mid.z;
            boolean alongX = Math.abs(dx) > Math.abs(dz);
            int s = random.nextBoolean() ? 1 : -1;
            Vec3d side = alongX ? new Vec3d(0, 0, s) : new Vec3d(s, 0, 0);
            BlockPos beside = cell.add((int) side.x, 0, (int) side.z);
            if (!open(beside) || !open(beside.up())) continue;
            Vec3d peek = mid.add(side.scale(0.64)).add(new Vec3d(0, 1.66, 0));
            if (!clear(eyes, peek) || clear(eyes, mid.add(new Vec3d(0, 1.0, 0)))) continue;
            // black on black is invisible: at first only take corners with some light behind them
            if (i < 1000 && world.getLight(beside.up()) < 4) continue;

            feet = mid.add(side.scale(0.2));
            head = peek;
            yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
            double rad = Math.toRadians(yaw);
            double across = -side.x * Math.cos(rad) - side.z * Math.sin(rad);
            lean = across > 0 ? -14 : 14;
            seen = 0;
            age = 0;
            return true;
        }
        return false;
    }

    /** Anywhere on the screen counts, even the very edge. */
    private boolean onScreen(EntityPlayerSP player, float pt) {
        Minecraft mc = Minecraft.getMinecraft();
        Vec3d eyes = player.getPositionEyes(pt);
        Vec3d to = head.subtract(eyes);
        Vec3d forward = player.getLook(pt);
        double f = to.dotProduct(forward);
        if (f <= 0) return false;
        double rad = Math.toRadians(player.rotationYaw);
        Vec3d right = new Vec3d(-Math.cos(rad), 0, -Math.sin(rad));
        Vec3d up = right.crossProduct(forward);
        double vertical = Math.tan(Math.toRadians(mc.gameSettings.fovSetting * player.getFovModifier()) / 2);
        double horizontal = vertical * mc.displayWidth / Math.max(1, mc.displayHeight);
        return Math.abs(to.dotProduct(right)) / f < horizontal && Math.abs(to.dotProduct(up)) / f < vertical
                && clear(eyes, head);
    }

    @SubscribeEvent
    public void onRender(RenderWorldLastEvent e) {
        Minecraft mc = Minecraft.getMinecraft();
        EntityPlayerSP player = mc.player;
        if (feet == null || player == null || mc.world != world) return;
        float pt = e.getPartialTicks();
        if (seen == 0 && onScreen(player, pt)) {
            seen = 7 + random.nextInt(4);     // about 0.4 seconds
            com.degenake.Journal.reportRot();
        }

        net.minecraft.entity.Entity view = mc.getRenderViewEntity();
        if (view == null) return;
        double x = view.lastTickPosX + (view.posX - view.lastTickPosX) * pt;
        double y = view.lastTickPosY + (view.posY - view.lastTickPosY) * pt;
        double z = view.lastTickPosZ + (view.posZ - view.lastTickPosZ) * pt;

        mc.getTextureManager().bindTexture(TEXTURE);
        GlStateManager.pushMatrix();
        GlStateManager.translate(feet.x - x, feet.y - y, feet.z - z);
        GlStateManager.rotate(180 - yaw, 0, 1, 0);
        GlStateManager.rotate(lean, 0, 0, 1);
        GlStateManager.scale(-0.9375F, -0.9375F, 0.9375F);
        GlStateManager.translate(0, -1.501F, 0);
        GlStateManager.disableLighting();
        GlStateManager.enableDepth();
        GlStateManager.color(0, 0, 0, 1);
        float unit = 0.0625F;
        model.bipedHead.render(unit);
        model.bipedBody.render(unit);
        model.bipedRightArm.render(unit);
        model.bipedLeftArm.render(unit);
        model.bipedRightLeg.render(unit);
        model.bipedLeftLeg.render(unit);
        GlStateManager.color(1, 1, 1, 1);
        GlStateManager.popMatrix();
    }

    /** /rot shows him at the nearest fitting corner, /rot sound plays the interference. For testing. */
    public final class Test extends CommandBase {
        @Override
        public String getName() {
            return "rot";
        }

        @Override
        public String getUsage(ICommandSender sender) {
            return "/rot [sound]";
        }

        @Override
        public int getRequiredPermissionLevel() {
            return 0;
        }

        @Override
        public boolean checkPermission(MinecraftServer server, ICommandSender sender) {
            return true;
        }

        @Override
        public void execute(MinecraftServer server, ICommandSender sender, String[] args) {
            EntityPlayerSP player = Minecraft.getMinecraft().player;
            if (player == null) return;
            if (args.length > 0) {
                interference(player);
            } else {
                feet = null;
                forced = true;
            }
        }
    }
}
