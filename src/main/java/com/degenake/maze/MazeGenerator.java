package com.degenake.maze;

import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.EnumCreatureType;
import net.minecraft.init.Biomes;
import net.minecraft.init.Blocks;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.ChunkPrimer;
import net.minecraft.world.gen.IChunkGenerator;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class MazeGenerator implements IChunkGenerator {
    public static final int FLOOR = 64, HEIGHT = 4;
    private final World world;
    private final Maze maze;

    MazeGenerator(World world) {
        this.world = world;
        maze = new Maze(world.getSeed());
    }

    @Override
    public Chunk generateChunk(int cx, int cz) {
        ChunkPrimer primer = new ChunkPrimer();
        IBlockState stone = Blocks.STONE.getDefaultState(), bedrock = Blocks.BEDROCK.getDefaultState();
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                int wx = cx * 16 + x, wz = cz * 16 + z;
                primer.setBlockState(x, FLOOR - 1, z, bedrock);
                primer.setBlockState(x, FLOOR, z, stone);
                IBlockState wall = null;
                if (maze.wall(wx, wz)) wall = maze.core(wx, wz) ? bedrock : stone;
                if (wall != null) {
                    for (int y = 1; y <= HEIGHT; y++) primer.setBlockState(x, FLOOR + y, z, wall);
                }
                primer.setBlockState(x, FLOOR + HEIGHT + 1, z, stone);
                primer.setBlockState(x, FLOOR + HEIGHT + 2, z, bedrock);
            }
        }
        Chunk chunk = new Chunk(world, primer, cx, cz);
        Arrays.fill(chunk.getBiomeArray(), (byte) Biome.getIdForBiome(Biomes.VOID));
        chunk.generateSkylightMap();
        return chunk;
    }

    /** the way out: a patch of moss with a dying red torch */
    @Override
    public void populate(int cx, int cz) {
        for (int cellX = Math.floorDiv(cx * 16 + 8, Maze.PITCH); Maze.middle(cellX) < cx * 16 + 24; cellX++) {
            for (int cellZ = Math.floorDiv(cz * 16 + 8, Maze.PITCH); Maze.middle(cellZ) < cz * 16 + 24; cellZ++) {
                int x = Maze.middle(cellX), z = Maze.middle(cellZ);
                if (x < cx * 16 + 8 || z < cz * 16 + 8 || !maze.exit(cellX, cellZ)) continue;
                for (int dx = -1; dx <= 1; dx++)
                    for (int dz = -1; dz <= 1; dz++)
                        world.setBlockState(new BlockPos(x + dx, FLOOR, z + dz),
                                Blocks.MOSSY_COBBLESTONE.getDefaultState(), 2);
                world.setBlockState(new BlockPos(x, FLOOR + 1, z), Blocks.REDSTONE_TORCH.getDefaultState(), 3);
            }
        }
    }

    @Override
    public boolean generateStructures(Chunk chunk, int x, int z) {
        return false;
    }

    @Override
    public List<Biome.SpawnListEntry> getPossibleCreatures(EnumCreatureType type, BlockPos pos) {
        return Collections.emptyList();
    }

    @Override
    public BlockPos getNearestStructurePos(World w, String name, BlockPos pos, boolean unexplored) {
        return null;
    }

    @Override
    public void recreateStructures(Chunk chunk, int x, int z) {
    }

    @Override
    public boolean isInsideStructure(World w, String name, BlockPos pos) {
        return false;
    }
}
