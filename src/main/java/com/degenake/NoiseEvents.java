package com.degenake;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.world.BlockEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

/** Everything noisy the player does is heard by the monster. */
@Mod.EventBusSubscriber(modid = Degenake.ID)
public final class NoiseEvents {
    private static void noise(World world, BlockPos pos, EntityPlayer player, double radius) {
        if (world.isRemote || player == null) return;
        for (EntityDegenake d : world.getEntitiesWithinAABB(EntityDegenake.class,
                new AxisAlignedBB(pos).grow(radius))) {
            d.hear(player);
        }
    }

    @SubscribeEvent
    public static void onBreak(BlockEvent.BreakEvent e) {
        noise(e.getWorld(), e.getPos(), e.getPlayer(), 32);
    }

    @SubscribeEvent
    public static void onUse(PlayerInteractEvent.RightClickBlock e) {
        noise(e.getWorld(), e.getPos(), e.getEntityPlayer(), 16);
    }
}
