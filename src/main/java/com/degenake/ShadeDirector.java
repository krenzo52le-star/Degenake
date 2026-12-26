package com.degenake;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.SoundEvents;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.SoundEvent;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.EnumDifficulty;
import net.minecraft.world.World;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/**
 * Keeps the dweller rare. After a long while underground: a vanilla cave noise, then a hum,
 * scratching somewhere to one side, claws closer, and only then the thing itself, out of sight.
 */
@Mod.EventBusSubscriber(modid = Degenake.ID)
public final class ShadeDirector {
    private static final class Fear {
        int left = -1, omen = -1;
        double angle;
    }

    private static final Map<UUID, Fear> FEAR = new HashMap<>();
    private static final Random RANDOM = new Random();

    @SubscribeEvent
    public static void onPlayer(TickEvent.PlayerTickEvent e) {
        EntityPlayer p = e.player;
        World world = p.world;
        if (e.phase != TickEvent.Phase.END || world.isRemote) return;
        if (p.isCreative() || p.isSpectator() || world.getDifficulty() == EnumDifficulty.PEACEFUL
                || world.provider.getDimension() != 0) return;
        BlockPos at = new BlockPos(p);
        if (at.getY() > 55 || world.canSeeSky(at)) return;

        Fear f = FEAR.computeIfAbsent(p.getUniqueID(), id -> new Fear());
        if (f.left < 0) f.left = 12000 + RANDOM.nextInt(18000);          // 10-25 minutes underground
        if (f.omen < 0) {
            if (--f.left > 0) return;
            if (!world.getEntitiesWithinAABB(EntityShade.class, new AxisAlignedBB(at).grow(96)).isEmpty()) {
                f.left = 2400;
                return;
            }
            f.omen = 0;
            f.angle = RANDOM.nextDouble() * Math.PI * 2;
        }
        int t = f.omen++;
        if (t == 0) sound(p, f, SoundEvents.AMBIENT_CAVE, 10, 0.8F, 0.8F);
        else if (t == 160) sound(p, f, ModSounds.HUM, 6, 0.8F, 1.0F);
        else if (t == 420) sound(p, f, ModSounds.SCRAPE, 14, 0.7F, 0.8F);
        else if (t == 560) sound(p, f, ModSounds.SCRAPE, 9, 0.9F, 0.9F);
        else if (t == 660 || t == 675) sound(p, f, ModSounds.CLAW, 8, 1.0F, 0.9F);
        else if (t >= 800 && t % 40 == 0) {
            if (spawn(world, p) || t > 2000) {
                f.omen = -1;
                f.left = -1;
            }
        }
    }

    private static void sound(EntityPlayer p, Fear f, SoundEvent s, double away, float volume, float pitch) {
        p.world.playSound(null, p.posX + Math.cos(f.angle) * away, p.posY + 1, p.posZ + Math.sin(f.angle) * away,
                s, SoundCategory.HOSTILE, volume, pitch);
    }

    private static boolean open(World world, BlockPos pos) {
        return world.getBlockState(pos).getCollisionBoundingBox(world, pos) == Block.NULL_AABB
                && !world.getBlockState(pos).getMaterial().isLiquid();
    }

    /** An open cell on rock, 14-28 blocks off, that the player cannot see. */
    private static boolean spawn(World world, EntityPlayer p) {
        Vec3d eyes = new Vec3d(p.posX, p.posY + p.getEyeHeight(), p.posZ);
        for (int i = 0; i < 300; i++) {
            double a = RANDOM.nextDouble() * Math.PI * 2, r = 14 + RANDOM.nextInt(15);
            BlockPos pos = new BlockPos(p.posX + Math.cos(a) * r, p.posY + RANDOM.nextInt(15) - 7,
                    p.posZ + Math.sin(a) * r);
            if (pos.getY() < 2 || !world.isBlockLoaded(pos) || !open(world, pos) || world.canSeeSky(pos)) continue;
            boolean held = !open(world, pos.down()) || !open(world, pos.up()) || !open(world, pos.north())
                    || !open(world, pos.south()) || !open(world, pos.east()) || !open(world, pos.west());
            Vec3d there = new Vec3d(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
            if (!held || world.rayTraceBlocks(eyes, there, false, true, false) == null) continue;
            EntityShade shade = new EntityShade(world);
            shade.setPosition(there.x, pos.getY() + 0.05, there.z);
            world.spawnEntity(shade);
            return true;
        }
        return false;
    }
}
