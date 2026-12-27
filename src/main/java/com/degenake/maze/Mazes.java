package com.degenake.maze;

import com.degenake.Degenake;
import net.minecraft.command.CommandBase;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.DimensionType;
import net.minecraft.world.World;
import net.minecraftforge.common.DimensionManager;
import net.minecraftforge.common.util.ITeleporter;
import net.minecraftforge.event.entity.player.PlayerWakeUpEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** Ways in and out of the labyrinth. */
@Mod.EventBusSubscriber(modid = Degenake.ID)
public final class Mazes {
    public static final int DIMENSION = 667;
    static DimensionType type;
    private static final Set<UUID> TAKEN = new HashSet<>();   // asleep people about to wake up elsewhere

    public static void register() {
        type = DimensionType.register("degenake_maze", "_maze", DIMENSION, MazeProvider.class, false);
        DimensionManager.registerDimension(DIMENSION, type);
    }

    /** one night in eight you do not wake up where you lay down */
    @SubscribeEvent
    public static void onWake(PlayerWakeUpEvent e) {
        EntityPlayer p = e.getEntityPlayer();
        if (!p.world.isRemote && p.dimension == 0 && p.isPlayerFullyAsleep() && p.world.rand.nextInt(8) == 0) {
            TAKEN.add(p.getUniqueID());
        }
    }

    @SubscribeEvent
    public static void onTick(TickEvent.PlayerTickEvent e) {
        if (e.phase != TickEvent.Phase.END || !(e.player instanceof EntityPlayerMP)) return;
        EntityPlayerMP p = (EntityPlayerMP) e.player;
        if (!p.isPlayerSleeping() && TAKEN.remove(p.getUniqueID())) {
            enter(p);
        } else if (p.dimension == DIMENSION && p.ticksExisted % 10 == 0
                && p.world.getBlockState(new BlockPos(p.posX, p.posY - 0.2, p.posZ)).getBlock()
                == Blocks.MOSSY_COBBLESTONE) {
            com.degenake.Journal.done(p, com.degenake.Journal.Q_EXIT);
            leave(p);
        }
    }

    static void enter(EntityPlayerMP p) {
        NBTTagCompound saved = p.getEntityData();
        saved.setDouble("mazeX", p.posX);
        saved.setDouble("mazeY", p.posY);
        saved.setDouble("mazeZ", p.posZ);
        Maze maze = new Maze(p.getServer().getWorld(DIMENSION).getSeed());
        int cx = Math.floorDiv((int) Math.floor(p.posX), Maze.PITCH);
        int cz = Math.floorDiv((int) Math.floor(p.posZ), Maze.PITCH);
        while (maze.exit(cx, cz)) cx++;
        p.changeDimension(DIMENSION, to(Maze.middle(cx) + 0.5, MazeGenerator.FLOOR + 1, Maze.middle(cz) + 0.5));
    }

    static void leave(EntityPlayerMP p) {
        NBTTagCompound saved = p.getEntityData();
        double x = saved.getDouble("mazeX"), y = saved.getDouble("mazeY"), z = saved.getDouble("mazeZ");
        if (!saved.hasKey("mazeY")) {
            BlockPos spawn = p.getServer().getWorld(0).getTopSolidOrLiquidBlock(p.getServer().getWorld(0).getSpawnPoint());
            x = spawn.getX() + 0.5;
            y = spawn.getY();
            z = spawn.getZ() + 0.5;
        }
        p.changeDimension(0, to(x, y + 0.2, z));
    }

    private static ITeleporter to(double x, double y, double z) {
        return new ITeleporter() {
            @Override
            public void placeEntity(World world, Entity entity, float yaw) {
                entity.motionX = entity.motionY = entity.motionZ = 0;
                entity.fallDistance = 0;
                entity.setLocationAndAngles(x, y, z, yaw, entity.rotationPitch);
            }
        };
    }

    /** /maze takes you in, and out again; for testing */
    public static final class Command extends CommandBase {
        @Override
        public String getName() {
            return "maze";
        }

        @Override
        public String getUsage(ICommandSender sender) {
            return "/maze";
        }

        @Override
        public int getRequiredPermissionLevel() {
            return 2;
        }

        @Override
        public void execute(MinecraftServer server, ICommandSender sender, String[] args) throws CommandException {
            EntityPlayerMP p = getCommandSenderAsPlayer(sender);
            if (p.dimension == DIMENSION) leave(p);
            else enter(p);
        }
    }
}
