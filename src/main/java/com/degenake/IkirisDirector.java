package com.degenake;

import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import net.minecraftforge.common.BiomeDictionary;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/** At most once a night, a tree that was not there before stands in the forest near you. */
@Mod.EventBusSubscriber(modid = Degenake.ID)
public final class IkirisDirector {
    private static final Map<UUID, Long> LAST_NIGHT = new HashMap<>();

    @SubscribeEvent
    public static void onTick(TickEvent.PlayerTickEvent e) {
        EntityPlayer p = e.player;
        World world = p.world;
        if (e.phase != TickEvent.Phase.END || world.isRemote || p.ticksExisted % 200 != 0) return;
        if (world.provider.getDimension() != 0 || p.isCreative() || p.isSpectator()) return;
        long clock = world.getWorldTime() % 24000, night = world.getWorldTime() / 24000;
        BlockPos at = new BlockPos(p);
        if (clock < 13000 || clock > 22000 || at.getY() < 55
                || !BiomeDictionary.hasType(world.getBiome(at), BiomeDictionary.Type.FOREST)) return;
        if (Long.valueOf(night).equals(LAST_NIGHT.get(p.getUniqueID())) || world.rand.nextInt(6) != 0) return;
        if (!world.getEntitiesWithinAABB(EntityIkiris.class, new AxisAlignedBB(at).grow(128)).isEmpty()) return;
        if (place(world, p)) LAST_NIGHT.put(p.getUniqueID(), night);
    }

    private static boolean place(World world, EntityPlayer p) {
        Random r = world.rand;
        for (int i = 0; i < 80; i++) {
            double a = r.nextDouble() * Math.PI * 2, d = 20 + r.nextInt(20);
            BlockPos top = world.getHeight(new BlockPos(p.posX + Math.cos(a) * d, 0, p.posZ + Math.sin(a) * d));
            if (!world.isBlockLoaded(top)) continue;
            BlockPos pos = top;
            while (pos.getY() > 1) {                          // down through leaves and trunks to the ground
                IBlockState below = world.getBlockState(pos.down());
                Material m = below.getMaterial();
                if (m == Material.GRASS || m == Material.GROUND) break;
                pos = pos.down();
            }
            if (!world.isAirBlock(pos) && world.getBlockState(pos).getMaterial().blocksMovement()) continue;
            EntityIkiris mob = new EntityIkiris(world);
            mob.setPosition(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
            if (!world.getCollisionBoxes(mob, mob.getEntityBoundingBox()).isEmpty()) continue;
            Vec3d to = mob.getPositionVector().subtract(p.getPositionVector()).normalize();
            if (p.getLook(1).dotProduct(to) > 0.3 && p.canEntityBeSeen(mob)) continue;    // never in plain view
            float yaw = r.nextFloat() * 360;
            mob.rotationYaw = mob.rotationYawHead = mob.renderYawOffset = yaw;
            world.spawnEntity(mob);
            return true;
        }
        return false;
    }
}
