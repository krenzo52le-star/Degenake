package com.degenake.maze;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Biomes;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.DimensionType;
import net.minecraft.world.WorldProvider;
import net.minecraft.world.biome.BiomeProviderSingle;
import net.minecraft.world.gen.IChunkGenerator;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

public class MazeProvider extends WorldProvider {
    @Override
    protected void init() {
        biomeProvider = new BiomeProviderSingle(Biomes.VOID);
        hasSkyLight = false;
    }

    @Override
    public DimensionType getDimensionType() {
        return Mazes.type;
    }

    @Override
    public IChunkGenerator createChunkGenerator() {
        return new MazeGenerator(world);
    }

    @Override
    public boolean isSurfaceWorld() {
        return false;
    }

    @Override
    public boolean canRespawnHere() {
        return false;
    }

    @Override
    public int getRespawnDimension(EntityPlayerMP player) {
        return 0;
    }

    @Override
    public WorldSleepResult canSleepAt(EntityPlayer player, BlockPos pos) {
        return WorldSleepResult.DENY;
    }

    @Override
    public float calculateCelestialAngle(long worldTime, float partialTicks) {
        return 0.5F;
    }

    @Override
    @SideOnly(Side.CLIENT)
    public Vec3d getFogColor(float angle, float partialTicks) {
        return new Vec3d(0, 0, 0);
    }

    @Override
    @SideOnly(Side.CLIENT)
    public boolean doesXZShowFog(int x, int z) {
        return true;
    }

    /** Where no torch reaches there is nothing at all, whatever the brightness slider says. */
    @Override
    @SideOnly(Side.CLIENT)
    public void getLightmapColors(float partialTicks, float sunBrightness, float skyLight, float blockLight,
                                  float[] colors) {
        float lit = Math.min(1F, blockLight * 8F);
        for (int i = 0; i < 3; i++) colors[i] = colors[i] * lit - 0.06F * (1F - lit);
    }
}
