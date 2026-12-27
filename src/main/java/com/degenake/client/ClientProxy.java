package com.degenake.client;

import com.degenake.CommonProxy;
import com.degenake.Degenake;
import com.degenake.EntityIkiris;
import com.degenake.EntityInterceptor;
import com.degenake.EntityShade;
import com.degenake.ModSounds;
import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraftforge.client.ClientCommandHandler;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.client.registry.RenderingRegistry;

import java.io.IOException;
import java.io.InputStream;
import java.util.Map;

public class ClientProxy extends CommonProxy {
    private final ChaseClient chase = new ChaseClient();

    @Override
    public void preInit() {
        MinecraftForge.EVENT_BUS.register(chase);
        new IndexClient().register();
        RotClient rot = new RotClient();
        MinecraftForge.EVENT_BUS.register(rot);
        ClientCommandHandler.instance.registerCommand(rot.new Test());
        RenderingRegistry.registerEntityRenderingHandler(EntityIkiris.class, RenderIkiris::new);
        RenderingRegistry.registerEntityRenderingHandler(EntityShade.class, RenderShade::new);
        RenderingRegistry.registerEntityRenderingHandler(EntityInterceptor.class, RenderInterceptor::new);
    }

    @Override
    public void animate(EntityIkiris e) {
        if (e.rig == null) e.rig = new IkirisRig();
        int state = e.getState();
        e.stateTicks = state == e.lastState ? e.stateTicks + 1 : 0;
        e.lastState = state;
        double dx = e.posX - e.prevPosX, dz = e.posZ - e.prevPosZ;
        double moved = Math.sqrt(dx * dx + dz * dz) * 16 / RenderIkiris.SCALE;

        int kind = IkirisRig.STAND;
        if (state == EntityIkiris.TREE) kind = IkirisRig.TREE;
        else if (moved > 3.2 && state != EntityIkiris.STALK) kind = IkirisRig.RUN;
        else if (moved > 0.3) kind = IkirisRig.WALK;
        double rate = 0.14, shiver = state == EntityIkiris.TREE || e.isFrozen() ? 0 : 0.22;
        if (state == EntityIkiris.WAKE) {                     // cracks, shudders, then the arms come down
            kind = e.stateTicks < 28 ? IkirisRig.TREE : IkirisRig.STAND;
            rate = 0.09;
            shiver = e.stateTicks < 45 ? 0.1 + e.stateTicks * 0.028 : 0.3;
        }
        if (state == EntityIkiris.BURROW) {
            kind = IkirisRig.STAND;
            rate = 0.2;
        }
        e.rig.tick(kind, moved, rate, shiver, state == EntityIkiris.ATTACK ? e.stateTicks : -1,
                state == EntityIkiris.BURROW ? e.stateTicks : -1);
        e.prevPose.clear();
        e.prevPose.putAll(e.pose);
        e.pose.clear();
        e.pose.putAll(e.rig.pose);

        if (e.rig.stepped && state != EntityIkiris.STALK && state != EntityIkiris.BURROW) {
            e.world.playSound(e.posX, e.posY, e.posZ, ModSounds.IKIRIS_STEP, SoundCategory.HOSTILE, 2.0F,
                    0.85F + e.world.rand.nextFloat() * 0.2F, false);
            if (e.world.rand.nextInt(4) == 0) {
                e.world.playSound(e.posX, e.posY + 3, e.posZ, ModSounds.IKIRIS_CREAK, SoundCategory.HOSTILE, 1.5F,
                        0.8F + e.world.rand.nextFloat() * 0.4F, false);
            }
        }
    }

    @Override
    public void animate(EntityInterceptor e) {
        World world = e.world;
        int phase = e.getPhase();
        if (phase == EntityInterceptor.STEVE) return;
        double time = -1;
        if (phase == EntityInterceptor.HATCH) {
            if (e.husk == null) {
                e.husk = new double[]{e.posX, e.posY, e.posZ};
                e.huskYaw = e.rotationYaw;
                e.hatchAge = 0;
            }
            int age = e.hatchAge++;
            time = age / 20.0;
            if (age == 0 || age == 56 || age == 104) {
                world.playSound(e.posX, e.posY + 1, e.posZ, ModSounds.CRACK, SoundCategory.HOSTILE, 3.0F,
                        age == 0 ? 0.9F : 0.6F, false);
            }
            if (age % 9 == 3 && age < 100) {
                world.playSound(e.posX, e.posY + 1, e.posZ, ModSounds.CLAW, SoundCategory.HOSTILE, 2.0F,
                        0.45F + world.rand.nextFloat() * 0.3F, false);
            }
        }
        if (phase == EntityInterceptor.CHASE) chase.start(e);
        if (e.rig == null) e.rig = new InterceptorRig();
        InterceptorRig.Rock rock = (x, y, z) -> {
            BlockPos pos = new BlockPos(x, y, z);
            return world.getBlockState(pos).getCollisionBoundingBox(world, pos) != Block.NULL_AABB;
        };
        EntityPlayer viewer = world.getClosestPlayerToEntity(e, 64);
        double[] look = viewer == null ? null : new double[]{viewer.posX * 16, viewer.posY * 16, viewer.posZ * 16};
        if (time >= 0) {                                     // it comes out facing the way Steve did
            double rad = Math.toRadians(e.huskYaw);
            look = new double[]{(e.posX - Math.sin(rad) * 8) * 16, e.posY * 16, (e.posZ + Math.cos(rad) * 8) * 16};
        }
        double[] strike = null;
        if (e.strike > 0) {
            e.strike--;
            if (viewer != null) {
                strike = new double[]{viewer.posX * 16, (viewer.posY + 1.1) * 16, viewer.posZ * 16};
            }
        }
        e.prevPose.clear();
        e.prevPose.putAll(e.pose);
        e.rig.tick(rock, new double[]{e.posX * 16, e.posY * 16, e.posZ * 16}, look, time, strike);
        e.pose.clear();
        e.pose.putAll(e.rig.pose);
        for (double[] p : e.rig.landings) {
            world.playSound(p[0] / 16, p[1] / 16, p[2] / 16, ModSounds.CLAW, SoundCategory.HOSTILE,
                    2.0F, 0.6F + world.rand.nextFloat() * 0.25F, false);
        }
    }

    @Override
    public void animate(EntityShade e) {
        if (e.rig == null) {
            try (InputStream in = Minecraft.getMinecraft().getResourceManager()
                    .getResource(new ResourceLocation(Degenake.ID, "models/shade.rig")).getInputStream()) {
                e.rig = new ShadeRig(in);
            } catch (IOException ex) {
                throw new RuntimeException("Cannot load shade.rig", ex);
            }
        }
        World world = e.world;
        ShadeRig.Rock rock = (x, y, z) -> {
            BlockPos pos = new BlockPos(x, y, z);
            return world.getBlockState(pos).getCollisionBoundingBox(world, pos) != Block.NULL_AABB;
        };
        EntityPlayer viewer = world.getClosestPlayerToEntity(e, 64);
        double[] look = viewer == null ? null
                : new double[]{viewer.posX * 16, (viewer.posY + viewer.getEyeHeight()) * 16, viewer.posZ * 16};
        Entity victim = e.getVictim();
        double[] grab = victim == null ? null
                : new double[]{victim.posX * 16, (victim.posY + victim.height * 0.65) * 16, victim.posZ * 16};

        e.prevPose.clear();
        e.prevPose.putAll(e.pose);
        e.rig.tick(rock, new double[]{e.posX * 16, e.posY * 16, e.posZ * 16}, look, grab,
                e.getState() == EntityShade.LEAP, e.isStill());
        e.pose.clear();
        for (Map.Entry<String, float[]> part : e.rig.pose.entrySet()) e.pose.put(part.getKey(), part.getValue());

        for (double[] p : e.rig.landings) {
            world.playSound(p[0] / 16, p[1] / 16, p[2] / 16, ModSounds.CLAW, SoundCategory.HOSTILE,
                    2.0F, 0.85F + world.rand.nextFloat() * 0.3F, false);
        }
        if (e.rig.cracked) {
            world.playSound(e.posX, e.posY + 1, e.posZ, ModSounds.CRACK, SoundCategory.HOSTILE, 2.0F, 1F, false);
        }
    }
}
