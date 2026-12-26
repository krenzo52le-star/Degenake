package com.degenake;

import com.degenake.client.InterceptorRig;
import net.minecraft.block.Block;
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

/** The interceptor. For now it only runs you down over floors, walls and ceilings. */
public class EntityInterceptor extends EntityMob {
    private static final double SPEED = 0.38;

    // client animation
    public InterceptorRig rig;
    public final Map<String, float[]> prevPose = new HashMap<>(), pose = new HashMap<>();

    private List<int[]> path;
    private int step, timer;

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
        if (target == null || target.isCreative() && getDistance(target) < 4 || target.isSpectator()) return;
        float yaw = (float) (MathHelper.atan2(target.posZ - posZ, target.posX - posX) * 180 / Math.PI) - 90;
        rotationYaw = renderYawOffset = rotationYawHead = yaw;
        if (getDistance(target) < 3.2) {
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
