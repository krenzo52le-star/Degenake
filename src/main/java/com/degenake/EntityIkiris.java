package com.degenake;

import com.degenake.client.IkirisRig;
import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.SharedMonsterAttributes;
import net.minecraft.entity.ai.EntityAISwimming;
import net.minecraft.entity.monster.EntityMob;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.network.datasync.DataParameter;
import net.minecraft.network.datasync.DataSerializers;
import net.minecraft.network.datasync.EntityDataManager;
import net.minecraft.util.DamageSource;
import net.minecraft.util.EnumParticleTypes;
import net.minecraft.util.SoundEvent;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;

import java.util.HashMap;
import java.util.Map;

public class EntityIkiris extends EntityMob {
    public static final int IDLE = 0, STALK = 1, HUNT = 2, ATTACK = 3, FLEE = 4, TREE = 5, WAKE = 6, BURROW = 7;
    public static final int BURROW_TICKS = 100;
    public static final int WAKE_TICKS = 55;

    private static final DataParameter<Integer> STATE =
            EntityDataManager.createKey(EntityIkiris.class, DataSerializers.VARINT);
    private static final DataParameter<Boolean> FROZEN =
            EntityDataManager.createKey(EntityIkiris.class, DataSerializers.BOOLEAN);

    private IkirisBrain brain;

    // animation state, client side only
    public IkirisRig rig;
    public final Map<String, float[]> prevPose = new HashMap<>(), pose = new HashMap<>();
    public int stateTicks, lastState = -1;

    public EntityIkiris(World world) {
        super(world);
        setSize(0.6F, 2.9F);              // the body that collides; what you see is far taller and slips past leaves
        stepHeight = 1.0F;
        experienceValue = 40;
        ignoreFrustumCheck = true;
        enablePersistence();
    }

    @Override
    protected void entityInit() {
        super.entityInit();
        dataManager.register(STATE, TREE);
        dataManager.register(FROZEN, false);
    }

    @Override
    protected void initEntityAI() {
        brain = new IkirisBrain(this);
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

    public boolean isFrozen() {
        return dataManager.get(FROZEN);
    }

    void setFrozen(boolean value) {
        dataManager.set(FROZEN, value);
    }

    public void hear(EntityPlayer player) {
        if (brain != null) brain.hear(player);
    }

    @Override
    public float getEyeHeight() {
        return 2.7F;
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
        super.onUpdate();
        if (world.isRemote) Degenake.proxy.animate(this);
        else if (ticksExisted % 20 == 0 && getHealth() < getMaxHealth()) heal(1);
    }

    boolean goTo(double x, double y, double z, double speedFactor) {
        return getNavigator().tryMoveToXYZ(x, y, z, speedFactor);
    }

    @Override
    public boolean attackEntityFrom(DamageSource source, float amount) {
        if (getState() == BURROW && source != DamageSource.OUT_OF_WORLD) return false;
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
    protected SoundEvent getHurtSound(DamageSource source) {
        return ModSounds.IKIRIS_CREAK;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return ModSounds.IKIRIS_WAKE;
    }

    @Override
    protected void playStepSound(BlockPos pos, Block block) {
    }
}
