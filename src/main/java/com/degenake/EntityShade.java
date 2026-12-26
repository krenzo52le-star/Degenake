package com.degenake;

import com.degenake.client.ShadeRig;
import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.MoverType;
import net.minecraft.entity.SharedMonsterAttributes;
import net.minecraft.entity.monster.EntityMob;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.SoundEvents;
import net.minecraft.network.datasync.DataParameter;
import net.minecraft.network.datasync.DataSerializers;
import net.minecraft.network.datasync.EntityDataManager;
import net.minecraft.util.DamageSource;
import net.minecraft.util.SoundEvent;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The cave dweller. It creeps up over floors, walls and ceilings, turns to stone while watched,
 * leaps across the last gap, and drags its victim up towards the dark.
 */
public class EntityShade extends EntityMob {
    public static final int CREEP = 0, LEAP = 1, GRAB = 2, FLEE = 3, RAGE = 4, LEAVE = 5;
    private static final int RAGE_TICKS = 500;               // survive 25 seconds and it goes away

    private static final DataParameter<Integer> STATE =
            EntityDataManager.createKey(EntityShade.class, DataSerializers.VARINT);
    private static final DataParameter<Boolean> STILL =
            EntityDataManager.createKey(EntityShade.class, DataSerializers.BOOLEAN);
    private static final DataParameter<Integer> VICTIM =
            EntityDataManager.createKey(EntityShade.class, DataSerializers.VARINT);

    // client animation
    public ShadeRig rig;
    public final Map<String, float[]> prevPose = new HashMap<>(), pose = new HashMap<>();

    // server brain
    private EntityPlayer target;
    private List<int[]> path;
    private int step, timer, watched, stuck, cooldown, lost;
    private float hurtWhileHolding;
    private float anger;                                     // grows while stared at
    private int patience = 160 + rand.nextInt(141);          // 8-15 seconds, different every time
    private int rageTime;
    private boolean deadly;
    private BlockPos breaking, fleeTo;
    private int breakTime;
    private Vec3d stuckAt = Vec3d.ZERO;

    public EntityShade(World world) {
        super(world);
        setSize(0.9F, 0.9F);
        setNoGravity(true);
        ignoreFrustumCheck = true;
        experienceValue = 30;
        enablePersistence();
    }

    @Override
    protected void entityInit() {
        super.entityInit();
        dataManager.register(STATE, CREEP);
        dataManager.register(STILL, false);
        dataManager.register(VICTIM, -1);
    }

    @Override
    protected void initEntityAI() {
    }

    @Override
    protected void applyEntityAttributes() {
        super.applyEntityAttributes();
        getEntityAttribute(SharedMonsterAttributes.MAX_HEALTH).setBaseValue(80);
        getEntityAttribute(SharedMonsterAttributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
    }

    public int getState() {
        return dataManager.get(STATE);
    }

    public boolean isStill() {
        return dataManager.get(STILL);
    }

    public Entity getVictim() {
        int id = dataManager.get(VICTIM);
        return id < 0 ? null : world.getEntityByID(id);
    }

    @Override
    public void onUpdate() {
        super.onUpdate();
        if (world.isRemote) Degenake.proxy.animate(this);
    }

    /** No gravity and no walking physics: it goes where the brain pushes it. */
    @Override
    public void travel(float strafe, float vertical, float forward) {
        move(MoverType.SELF, motionX, motionY, motionZ);
        motionX *= 0.5;
        motionY *= 0.5;
        motionZ *= 0.5;
    }

    private static boolean valid(EntityPlayer p) {
        return p != null && p.isEntityAlive() && !p.isCreative() && !p.isSpectator();
    }

    private void change(int state) {
        dataManager.set(STATE, state);
        dataManager.set(STILL, false);
        dataManager.set(VICTIM, state == GRAB && target != null ? target.getEntityId() : -1);
        timer = 0;
        watched = 0;
        path = null;
        fleeTo = null;
        hurtWhileHolding = 0;
        stopBreaking();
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
        if (cooldown > 0) cooldown--;
        if (!valid(target) || getDistance(target) > 64) {
            target = null;
            EntityPlayer near = world.getClosestPlayerToEntity(this, 48);
            if (valid(near)) target = near;
            anger = 0;
            deadly = false;
            if (getState() != CREEP) change(CREEP);
            if (target == null && ++lost > 1200) setDead();
            return;
        }
        lost = 0;
        switch (getState()) {
            case LEAP:
                leap();
                break;
            case GRAB:
                grab();
                break;
            case FLEE:
                flee();
                break;
            case RAGE:
                rage();
                break;
            case LEAVE:
                leave();
                break;
            default:
                creep();
        }
        float yaw = (float) (MathHelper.atan2(target.posZ - posZ, target.posX - posX) * 180 / Math.PI) - 90;
        rotationYaw = renderYawOffset = rotationYawHead = yaw;
    }

    private static Vec3d eyesOf(EntityPlayer p) {
        return new Vec3d(p.posX, p.posY + p.getEyeHeight(), p.posZ);
    }

    private Vec3d middle() {
        return new Vec3d(posX, posY + 0.45, posZ);
    }

    private boolean isWatched() {
        Vec3d to = middle().subtract(eyesOf(target)).normalize();
        return getDistance(target) < 40 && target.getLook(1).dotProduct(to) > 0.6 && target.canEntityBeSeen(this);
    }

    private void creep() {
        double distance = getDistance(target);
        if (isWatched()) {                                   // a statue, until it has had enough
            dataManager.set(STILL, true);
            motionX = motionY = motionZ = 0;
            stopBreaking();
            anger += distance < 8 ? 1.6F : 1;
            if (anger >= patience) startRage();
            return;
        }
        anger = Math.max(0, anger - 0.25F);                  // forgets slowly: glancing away does not help
        dataManager.set(STILL, false);
        if (cooldown == 0 && distance < 4.3 && canEntityBeSeen(target)) {
            change(GRAB);
            return;
        }
        if (cooldown == 0 && distance > 4.5 && distance < 8 && canEntityBeSeen(target) && rand.nextInt(40) == 0) {
            change(LEAP);
            return;
        }
        follow(new BlockPos(target.posX, target.posY + 1.5, target.posZ), distance > 14 ? 0.11 : 0.065);
        if (distance < 20 && rand.nextInt(220) == 0) playSound(ModSounds.SCRAPE, 3.0F, 0.8F + rand.nextFloat() * 0.3F);
        // now and then a low echo from somewhere far off
        if (distance >= 20 && distance < 56 && rand.nextInt(900) == 0) playSound(ModSounds.SCRAPE, 3.5F, 0.5F);
        unblock(distance);
    }

    private void startRage() {
        anger = 0;
        patience = 160 + rand.nextInt(141);
        rageTime = 0;
        change(RAGE);
        playSound(SoundEvents.ENTITY_ENDERMEN_SCREAM, 4.0F, 0.4F);
    }

    /** No more games: straight at the player, through walls, for 25 seconds. */
    private void rage() {
        if (++rageTime >= RAGE_TICKS) {
            stopBreaking();
            change(LEAVE);
            return;
        }
        double distance = getDistance(target);
        boolean sees = canEntityBeSeen(target);
        if (distance < 2.8 && sees) {
            stopBreaking();
            change(GRAB);
            deadly = true;
            return;
        }
        if (timer % 8 == 0) path = null;
        if (sees && distance < 5) {
            Vec3d to = target.getPositionVector().subtract(getPositionVector()).normalize().scale(0.42);
            motionX = to.x;
            motionY = to.y;
            motionZ = to.z;
        } else {
            follow(new BlockPos(target.posX, target.posY + 0.5, target.posZ), 0.42);
        }
        if (timer % 10 == 0) {
            stuck = getPositionVector().distanceTo(stuckAt) < 1.0 ? stuck + 1 : 0;
            stuckAt = getPositionVector();
        }
        if (breaking == null && (!sees && distance < 7 || stuck > 0)) pick();
        if (breaking != null) {
            motionX *= 0.3;
            motionY *= 0.3;
            motionZ *= 0.3;
            dig(14, 8, 60);
        }
    }

    /** The first breakable block between it and the player. */
    private void pick() {
        Vec3d dir = eyesOf(target).subtract(middle()).normalize();
        for (double d = 0.5; d <= 3 && breaking == null; d += 0.35) {
            BlockPos at = new BlockPos(middle().add(dir.scale(d)));
            if (canBreak(at)) breaking = at;
        }
        breakTime = 0;
    }

    private void dig(int perHardness, int min, int max) {
        if (!canBreak(breaking)) {
            stopBreaking();
            return;
        }
        float hardness = world.getBlockState(breaking).getBlockHardness(world, breaking);
        int need = MathHelper.clamp((int) (hardness * perHardness), min, max);
        if (++breakTime % 8 == 1) playSound(ModSounds.CLAW, 2.0F, 0.6F);
        world.sendBlockBreakProgress(getEntityId(), breaking, breakTime * 10 / need);
        if (breakTime >= need) {
            world.destroyBlock(breaking, true);
            stopBreaking();
            stuck = 0;
        }
    }

    /** The only warning it ever gives: it stops dead, cracks its neck and crawls off into the dark. */
    private void leave() {
        if (timer < 40) {
            motionX = motionY = motionZ = 0;
            dataManager.set(STILL, true);
            if (timer == 15) playSound(ModSounds.CRACK, 4.0F, 0.7F);
            return;
        }
        dataManager.set(STILL, false);
        flee();
        if (timer > 240) setDead();
    }

    /** Walled in? It waits, scratches, and then starts pulling the wall apart. */
    private void unblock(double distance) {
        if (timer % 40 == 0) {
            stuck = getPositionVector().distanceTo(stuckAt) < 0.7 && distance > 3.5 ? stuck + 1 : 0;
            stuckAt = getPositionVector();
        }
        if (stuck < 4) {
            stopBreaking();
            return;
        }
        if (timer % 50 == 0) playSound(ModSounds.SCRAPE, 3.0F, 0.7F);
        if (stuck < 8) return;
        if (breaking == null) pick();
        else dig(40, 30, 200);
    }

    private boolean canBreak(BlockPos pos) {
        IBlockState state = world.getBlockState(pos);
        float hardness = state.getBlockHardness(world, pos);
        return world.getGameRules().getBoolean("mobGriefing")
                && state.getCollisionBoundingBox(world, pos) != Block.NULL_AABB
                && hardness >= 0 && hardness <= 5
                && state.getBlock().canEntityDestroy(state, world, pos, this);
    }

    private void stopBreaking() {
        if (breaking != null) world.sendBlockBreakProgress(getEntityId(), breaking, -1);
        breaking = null;
    }

    private void follow(BlockPos goal, double speed) {
        if (path == null || timer % 20 == 1 || step >= path.size()) {
            path = ShadeNav.find(this::solid, new int[]{MathHelper.floor(posX), MathHelper.floor(posY + 0.45),
                    MathHelper.floor(posZ)}, new int[]{goal.getX(), goal.getY(), goal.getZ()}, 2500);
            step = 0;
        }
        if (step >= path.size()) return;
        int[] n = path.get(step);
        Vec3d to = new Vec3d(n[0] + 0.5 - posX, n[1] + 0.05 - posY, n[2] + 0.5 - posZ);
        double d = Math.sqrt(to.dotProduct(to));
        if (d < 0.25) {
            step++;
            return;
        }
        Vec3d v = to.scale(Math.min(speed, d) / d);
        motionX = v.x;
        motionY = v.y;
        motionZ = v.z;
    }

    private void leap() {
        Vec3d to = eyesOf(target).subtract(middle());
        double d = Math.sqrt(to.dotProduct(to));
        if (timer == 1) playSound(ModSounds.CRACK, 2.0F, 0.8F);
        if (timer < 6) {                                             // gathers itself
            motionX = motionY = motionZ = 0;
            return;
        }
        if (d < 3.5) {
            change(GRAB);
            return;
        }
        if (timer > 24 || collidedHorizontally && timer > 8) {
            cooldown = 60;
            change(CREEP);
            return;
        }
        Vec3d v = to.scale(0.6 / d);
        motionX = v.x;
        motionY = v.y;
        motionZ = v.z;
    }

    /** One long arm takes hold and lifts. Hit it to get loose. */
    private void grab() {
        motionX = motionY = motionZ = 0;
        double d = getDistance(target);
        if (deadly) {                                        // caught in a rage: there is no getting loose
            if (timer >= 14) {
                target.hurtResistantTime = 0;
                target.attackEntityFrom(DamageSource.causeMobDamage(this)
                        .setDamageBypassesArmor().setDamageIsAbsolute(), Float.MAX_VALUE);
                setDead();
            }
            return;
        }
        if (timer > 100 || d > 7 || timer > 10 && !canEntityBeSeen(target)) {
            cooldown = 200;
            change(FLEE);
            return;
        }
        if (timer < 8) return;                                       // the arm is still on its way
        Vec3d away = target.getPositionVector().subtract(getPositionVector());
        Vec3d flat = new Vec3d(away.x, 0, away.z).normalize();
        Vec3d anchor = getPositionVector().add(flat.scale(1.8)).add(new Vec3d(0, 0.2, 0));
        Vec3d pull = anchor.subtract(target.getPositionVector()).scale(0.18);
        target.motionX = pull.x;
        target.motionY = MathHelper.clamp(pull.y + 0.08, -0.1, 0.35);
        target.motionZ = pull.z;
        target.fallDistance = 0;
        target.velocityChanged = true;
        if (timer % 20 == 0) target.attackEntityFrom(DamageSource.causeMobDamage(this), 3);
    }

    private void flee() {
        if (fleeTo == null || timer % 30 == 1) {
            Vec3d away = getPositionVector().subtract(target.getPositionVector()).normalize();
            fleeTo = new BlockPos(posX + away.x * 18, posY + rand.nextInt(5) - 2, posZ + away.z * 18);
        }
        follow(fleeTo, 0.3);
        if (timer > 60 && !target.canEntityBeSeen(this) && getDistance(target) > 14) setDead();
        else if (timer > 300 && getState() == FLEE) {
            cooldown = 100;
            change(CREEP);
        }
    }

    @Override
    public boolean attackEntityFrom(DamageSource source, float amount) {
        boolean hurt = super.attackEntityFrom(source, amount);
        if (hurt && !world.isRemote && source.getTrueSource() instanceof EntityPlayer) {
            if (getState() == RAGE || getState() == LEAVE || deadly) return true;   // blows do not stop it
            target = (EntityPlayer) source.getTrueSource();
            if (getState() == GRAB) {
                hurtWhileHolding += amount;
                if (hurtWhileHolding < 4) return true;
            }
            cooldown = 100;
            change(FLEE);
        }
        return hurt;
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
    protected SoundEvent getAmbientSound() {
        return null;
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
