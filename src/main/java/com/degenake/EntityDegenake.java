package com.degenake;

import com.degenake.client.Rig;
import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.SharedMonsterAttributes;
import net.minecraft.entity.ai.EntityAISwimming;
import net.minecraft.entity.monster.EntityMob;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.init.SoundEvents;
import net.minecraft.network.datasync.DataParameter;
import net.minecraft.network.datasync.DataSerializers;
import net.minecraft.network.datasync.EntityDataManager;
import net.minecraft.pathfinding.Path;
import net.minecraft.util.DamageSource;
import net.minecraft.util.EnumParticleTypes;
import net.minecraft.util.SoundEvent;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;

public class EntityDegenake extends EntityMob {
    public static final int IDLE = 0, STALK = 1, HUNT = 2, ATTACK = 3, FLEE = 4;
    private static final float WIDTH = 0.6F, TALL = 2.9F, LOW = 0.8F;

    private static final DataParameter<Integer> STATE =
            EntityDataManager.createKey(EntityDegenake.class, DataSerializers.VARINT);
    private static final DataParameter<Boolean> CRAWL =
            EntityDataManager.createKey(EntityDegenake.class, DataSerializers.BOOLEAN);
    private static final DataParameter<Boolean> CLIMB =
            EntityDataManager.createKey(EntityDegenake.class, DataSerializers.BOOLEAN);
    private static final DataParameter<Boolean> FROZEN =
            EntityDataManager.createKey(EntityDegenake.class, DataSerializers.BOOLEAN);

    private DegenakeBrain brain;
    private int crawlHold;

    // animation state, client side only
    public float dist, prevDist, speed, prevSpeed, wall, prevWall;
    public final float[] weight = new float[Rig.KINDS];
    public final float[] prevWeight = new float[Rig.KINDS];
    public int attackTicks;

    public EntityDegenake(World world) {
        super(world);
        setSize(WIDTH, TALL);
        stepHeight = 1.0F;
        experienceValue = 40;
        ignoreFrustumCheck = true;
        weight[Rig.WALK] = prevWeight[Rig.WALK] = 1;
        enablePersistence();
    }

    @Override
    protected void entityInit() {
        super.entityInit();
        dataManager.register(STATE, IDLE);
        dataManager.register(CRAWL, false);
        dataManager.register(CLIMB, false);
        dataManager.register(FROZEN, false);
    }

    @Override
    protected void initEntityAI() {
        brain = new DegenakeBrain(this);
        tasks.addTask(0, new EntityAISwimming(this));
        tasks.addTask(1, brain);
    }

    @Override
    protected void applyEntityAttributes() {
        super.applyEntityAttributes();
        getEntityAttribute(SharedMonsterAttributes.MAX_HEALTH).setBaseValue(200);
        getEntityAttribute(SharedMonsterAttributes.MOVEMENT_SPEED).setBaseValue(0.29);
        getEntityAttribute(SharedMonsterAttributes.FOLLOW_RANGE).setBaseValue(64);
        getEntityAttribute(SharedMonsterAttributes.KNOCKBACK_RESISTANCE).setBaseValue(0.8);
    }

    public int getState() {
        return dataManager.get(STATE);
    }

    void setState(int state) {
        dataManager.set(STATE, state);
    }

    public boolean isCrawling() {
        return dataManager.get(CRAWL);
    }

    public boolean isClimbing() {
        return dataManager.get(CLIMB);
    }

    void setClimbing(boolean value) {
        dataManager.set(CLIMB, value);
    }

    public boolean isFrozen() {
        return dataManager.get(FROZEN);
    }

    void setFrozen(boolean value) {
        dataManager.set(FROZEN, value);
    }

    public void hear(EntityPlayer player) {
        if (brain != null) brain.hear(player);
    }

    /** Spider-like wall climbing. */
    @Override
    public boolean isOnLadder() {
        return isClimbing();
    }

    @Override
    public float getEyeHeight() {
        return height < 1.5F ? 0.5F : 2.6F;
    }

    @Override
    public void fall(float distance, float damageMultiplier) {
    }

    @Override
    protected boolean canDespawn() {
        return false;
    }

    @Override
    public void onUpdate() {
        if (!world.isRemote) updatePosture();
        float wanted = isCrawling() ? LOW : TALL;
        if (height != wanted) setSize(WIDTH, wanted);
        super.onUpdate();
        if (world.isRemote) animate();
        else if (ticksExisted % 20 == 0 && getHealth() < getMaxHealth()) heal(1);
    }

    private boolean free(AxisAlignedBB box) {
        return world.getCollisionBoxes(this, box).isEmpty();
    }

    private AxisAlignedBB body(double x, double y, double z, double tall) {
        return new AxisAlignedBB(x - 0.29, y + 0.02, z - 0.29, x + 0.29, y + tall, z + 0.29);
    }

    /** Get down on all fours when there is no room to stand. */
    private void updatePosture() {
        boolean low = !free(body(posX, posY, posZ, TALL));
        Path path = getNavigator().getPath();
        if (!low && path != null && !path.isFinished()) {
            Vec3d next = path.getPosition(this);
            Vec3d dir = new Vec3d(next.x - posX, 0, next.z - posZ).normalize();
            double x = posX + dir.x * 0.7, z = posZ + dir.z * 0.7;
            low = !free(body(x, posY, z, TALL)) && free(body(x, posY, z, LOW))
                    && !free(body(x, posY + 1, z, TALL));
        }
        if (low) crawlHold = 15;
        else if (crawlHold > 0) crawlHold--;
        dataManager.set(CRAWL, crawlHold > 0);
    }

    /** Plans a route as if already crawling, so one-block gaps count as passable. */
    boolean goTo(double x, double y, double z, double speedFactor) {
        float real = height;
        setSize(WIDTH, LOW);
        Path path = getNavigator().getPathToXYZ(x, y, z);
        setSize(WIDTH, real);
        return path != null && getNavigator().setPath(path, speedFactor);
    }

    private void animate() {
        prevDist = dist;
        prevSpeed = speed;
        prevWall = wall;
        System.arraycopy(weight, 0, prevWeight, 0, weight.length);
        double dx = posX - prevPosX, dz = posZ - prevPosZ;
        double dy = isClimbing() ? posY - prevPosY : 0;
        float moved = (float) Math.sqrt(dx * dx + dy * dy + dz * dz) * 16F;
        dist += moved;
        speed += (moved - speed) * 0.3F;

        int state = getState();
        int kind = Rig.WALK;
        if (state == STALK) kind = Rig.STALK;
        if (state == HUNT || state == FLEE) kind = Rig.RUN;
        if (isCrawling() || isClimbing()) kind = Rig.CRAWL;
        if (state == ATTACK && !isCrawling()) kind = Rig.ATTACK;
        attackTicks = state == ATTACK ? attackTicks + 1 : 0;
        float rate = kind == Rig.ATTACK ? 0.45F : 0.18F;
        for (int k = 0; k < weight.length; k++) weight[k] += ((k == kind ? 1 : 0) - weight[k]) * rate;
        wall += ((isClimbing() ? 1 : 0) - wall) * 0.2F;
    }

    @Override
    public boolean attackEntityFrom(DamageSource source, float amount) {
        boolean hurt = super.attackEntityFrom(source, amount);
        if (hurt && !world.isRemote && source.getTrueSource() instanceof EntityPlayer && brain != null) {
            brain.onHurt((EntityPlayer) source.getTrueSource(), amount);
        }
        return hurt;
    }

    void bleed(int count) {
        if (world instanceof WorldServer) {
            ((WorldServer) world).spawnParticle(EnumParticleTypes.BLOCK_CRACK, posX, posY + height * 0.5, posZ,
                    count, 0.2, 0.3, 0.2, 0.05, Block.getStateId(Blocks.REDSTONE_BLOCK.getDefaultState()));
        }
    }

    boolean canBreak(BlockPos pos) {
        IBlockState state = world.getBlockState(pos);
        float hardness = state.getBlockHardness(world, pos);
        return world.getGameRules().getBoolean("mobGriefing")
                && state.getCollisionBoundingBox(world, pos) != Block.NULL_AABB
                && hardness >= 0 && hardness <= 5
                && state.getBlock().canEntityDestroy(state, world, pos, this);
    }

    @Override
    protected SoundEvent getAmbientSound() {
        return getState() == STALK ? null : SoundEvents.ENTITY_PLAYER_BREATH;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.ENTITY_ENDERMEN_HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.ENTITY_ENDERMEN_DEATH;
    }

    @Override
    protected float getSoundPitch() {
        return 0.55F;
    }

    @Override
    protected void playStepSound(BlockPos pos, Block block) {
        if (getState() != STALK) super.playStepSound(pos, block);
    }
}
