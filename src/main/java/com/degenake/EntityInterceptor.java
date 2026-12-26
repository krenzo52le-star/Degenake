package com.degenake;

import com.degenake.client.InterceptorRig;
import net.minecraft.block.Block;
import net.minecraft.block.BlockDoor;
import net.minecraft.block.BlockPane;
import net.minecraft.block.BlockTrapDoor;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.MoverType;
import net.minecraft.entity.SharedMonsterAttributes;
import net.minecraft.entity.monster.EntityMob;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.SoundEvent;
import net.minecraft.util.DamageSource;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The interceptor. Runs you down over floors, walls and ceilings and tears through whatever is in the way. */
public class EntityInterceptor extends EntityMob {
    private static final double SPEED = 0.38;

    // client animation
    public InterceptorRig rig;
    public final Map<String, float[]> prevPose = new HashMap<>(), pose = new HashMap<>();

    private List<int[]> path;
    private int step, timer, stuck, breakTime;
    private BlockPos breaking;
    private Vec3d stuckAt = Vec3d.ZERO;

    public EntityInterceptor(World world) {
        super(world);
        setSize(0.9F, 0.9F);
        setNoGravity(true);
        ignoreFrustumCheck = true;
        experienceValue = 50;
        enablePersistence();
    }

    @Override
    protected void initEntityAI() {
    }

    @Override
    protected void applyEntityAttributes() {
        super.applyEntityAttributes();
        getEntityAttribute(SharedMonsterAttributes.MAX_HEALTH).setBaseValue(150);
        getEntityAttribute(SharedMonsterAttributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
    }

    @Override
    public void onUpdate() {
        super.onUpdate();
        if (world.isRemote) Degenake.proxy.animate(this);
    }

    @Override
    public void travel(float strafe, float vertical, float forward) {
        move(MoverType.SELF, motionX, motionY, motionZ);
        motionX *= 0.5;
        motionY *= 0.5;
        motionZ *= 0.5;
    }

    private boolean solid(int x, int y, int z) {
        BlockPos pos = new BlockPos(x, y, z);
        return !world.isBlockLoaded(pos)
                || world.getBlockState(pos).getCollisionBoundingBox(world, pos) != Block.NULL_AABB;
    }

    @Override
    protected void updateAITasks() {
        super.updateAITasks();
        timer++;
        EntityPlayer target = world.getClosestPlayerToEntity(this, 64);
        if (target == null || target.isSpectator()) {
            stopBreaking();
            return;
        }
        float yaw = (float) (MathHelper.atan2(target.posZ - posZ, target.posX - posX) * 180 / Math.PI) - 90;
        rotationYaw = renderYawOffset = rotationYawHead = yaw;
        boolean sees = canEntityBeSeen(target);
        smashFragile();
        if (getDistance(target) < 3.2 && sees) {
            stopBreaking();
            motionX = motionY = motionZ = 0;
            path = null;
            return;
        }
        if (path == null || timer % 10 == 1 || step >= path.size()) {
            path = ShadeNav.find(this::solid, new int[]{MathHelper.floor(posX), MathHelper.floor(posY + 0.45),
                            MathHelper.floor(posZ)}, new int[]{MathHelper.floor(target.posX),
                            MathHelper.floor(target.posY + 1.5), MathHelper.floor(target.posZ)}, 3000);
            step = 0;
        }
        if (timer % 10 == 0) {
            stuck = getPositionVector().distanceTo(stuckAt) < 0.8 ? stuck + 1 : 0;
            stuckAt = getPositionVector();
        }
        // no way in, a long way round, or simply a wall between us: go straight through
        boolean sealed = path.isEmpty() || far(path.get(path.size() - 1), target) > 3;
        boolean roundabout = path.size() > getDistance(target) * 2 + 6;
        if (breaking == null && (stuck > 0 || !sees && (sealed || roundabout || getDistance(target) < 6))) {
            pick(target);
        }
        if (breaking != null) {
            motionX = motionY = motionZ = 0;
            dig();
            return;
        }
        if (step >= path.size()) return;
        int[] n = path.get(step);
        Vec3d to = new Vec3d(n[0] + 0.5 - posX, n[1] + 0.05 - posY, n[2] + 0.5 - posZ);
        double d = Math.sqrt(to.dotProduct(to));
        if (d < 0.45) {
            step++;
            if (step >= path.size()) return;
        }
        Vec3d v = to.scale(Math.min(SPEED, d) / Math.max(d, 1e-4));
        motionX = v.x;
        motionY = v.y;
        motionZ = v.z;
    }

    private static double far(int[] cell, EntityPlayer p) {
        return Math.abs(cell[0] + 0.5 - p.posX) + Math.abs(cell[1] - p.posY - 1) + Math.abs(cell[2] + 0.5 - p.posZ);
    }

    private boolean canBreak(BlockPos pos) {
        IBlockState state = world.getBlockState(pos);
        float hardness = state.getBlockHardness(world, pos);
        return world.getGameRules().getBoolean("mobGriefing")
                && state.getCollisionBoundingBox(world, pos) != Block.NULL_AABB
                && hardness >= 0 && hardness <= 5                    // obsidian holds
                && state.getBlock().canEntityDestroy(state, world, pos, this);
    }

    /** Glass and doors do not even slow it down. */
    private void smashFragile() {
        if (timer % 4 != 0) return;
        BlockPos here = new BlockPos(posX, posY + 0.45, posZ);
        for (BlockPos pos : BlockPos.getAllInBox(here.add(-2, -1, -2), here.add(2, 2, 2))) {
            IBlockState state = world.getBlockState(pos);
            Block block = state.getBlock();
            boolean fragile = state.getMaterial() == Material.GLASS || block instanceof BlockPane
                    && state.getMaterial() != Material.IRON || block instanceof BlockDoor
                    || block instanceof BlockTrapDoor;
            if (fragile && canBreak(pos)) world.destroyBlock(pos, true);
        }
    }

    /** The first breakable block between it and the player. */
    private void pick(EntityPlayer target) {
        Vec3d middle = new Vec3d(posX, posY + 0.45, posZ);
        Vec3d dir = new Vec3d(target.posX, target.posY + 1, target.posZ).subtract(middle).normalize();
        for (double d = 0.5; d <= 3.2 && breaking == null; d += 0.3) {
            BlockPos at = new BlockPos(middle.add(dir.scale(d)));
            if (canBreak(at)) breaking = at;
        }
        breakTime = 0;
    }

    private void dig() {
        if (!canBreak(breaking)) {
            stopBreaking();
            return;
        }
        float hardness = world.getBlockState(breaking).getBlockHardness(world, breaking);
        int need = MathHelper.clamp((int) (hardness * 8), 4, 40);    // stone about half a second
        if (++breakTime % 6 == 1) playSound(ModSounds.CLAW, 2.5F, 0.55F);
        world.sendBlockBreakProgress(getEntityId(), breaking, breakTime * 10 / need);
        if (breakTime >= need) {
            world.destroyBlock(breaking, true);
            stopBreaking();
            path = null;
            stuck = 0;
        }
    }

    private void stopBreaking() {
        if (breaking != null) world.sendBlockBreakProgress(getEntityId(), breaking, -1);
        breaking = null;
    }

    @Override
    public void setDead() {
        if (!world.isRemote) stopBreaking();
        super.setDead();
    }

    @Override
    public boolean isEntityInvulnerable(DamageSource source) {
        return source == DamageSource.IN_WALL || super.isEntityInvulnerable(source);
    }

    @Override
    public void fall(float distance, float damageMultiplier) {
    }

    @Override
    protected boolean canDespawn() {
        return false;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return ModSounds.CRACK;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return ModSounds.SCRAPE;
    }
}
