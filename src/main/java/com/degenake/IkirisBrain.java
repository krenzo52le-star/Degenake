package com.degenake;

import net.minecraft.block.Block;
import net.minecraft.entity.ai.EntityAIBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.SoundEvents;
import net.minecraft.util.DamageSource;
import net.minecraft.util.EnumParticleTypes;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.WorldServer;

/**
 * Stands as a tree until disturbed, wakes, then: idle -> stalk (only moves while unobserved) -> hunt -> attack, or flee when badly hurt.
 * It never knows where the player is unless it has seen or heard them.
 */
public class IkirisBrain extends EntityAIBase {
    private final EntityIkiris mob;
    private EntityPlayer target;
    private Vec3d lastSeen;
    private int unseen, watched, timer, attackTick, cooldown, stuck, breakTime, breakNeed;
    private long chaseStart = -1;                            // when the current chase began
    private int calm;                                       // ticks until it feels like stalking again
    private Vec3d stuckAt = Vec3d.ZERO;
    private BlockPos breaking;
    private boolean growled;

    IkirisBrain(EntityIkiris mob) {
        this.mob = mob;
        setMutexBits(3);
    }

    @Override
    public boolean shouldExecute() {
        return true;
    }

    private static boolean valid(EntityPlayer p) {
        return p != null && p.isEntityAlive() && !p.isCreative() && !p.isSpectator();
    }

    void hear(EntityPlayer player) {
        if (!valid(player)) return;
        if (mob.getState() == EntityIkiris.TREE && mob.getDistance(player) > 10) return;
        target = player;
        lastSeen = player.getPositionVector();
        unseen = 0;
        wake();
    }

    /** Stalking is rare: after one it lies low for minutes, unless you walk right up to it. */
    private void wake() {
        if (mob.getState() == EntityIkiris.TREE) {
            change(EntityIkiris.WAKE);
            return;
        }
        if (mob.getState() == EntityIkiris.IDLE && (calm == 0 || mob.getDistance(target) < 8)) {
            change(EntityIkiris.STALK);
        }
    }

    void onHurt(EntityPlayer player, float amount) {
        hear(player);
        if (!valid(player)) return;
        if (mob.getState() == EntityIkiris.TREE || mob.getState() == EntityIkiris.WAKE) return;
        if (amount >= 6) {
            mob.bleed(60);
            change(EntityIkiris.FLEE);
        } else if (mob.getState() == EntityIkiris.STALK || mob.getState() == EntityIkiris.IDLE) {
            change(EntityIkiris.HUNT);
        }
    }

    private void change(int state) {
        if (state == mob.getState()) return;
        if (state == EntityIkiris.IDLE) calm = 3600 + mob.getRNG().nextInt(3600);      // 3-6 minutes
        if (state == EntityIkiris.HUNT) mob.playSound(SoundEvents.ENTITY_ENDERMEN_SCREAM, 1.5F, 0.5F);
        if (state == EntityIkiris.WAKE) mob.playSound(ModSounds.IKIRIS_WAKE, 4.0F, 1.0F);
        if (state == EntityIkiris.HUNT && chaseStart < 0) chaseStart = mob.world.getTotalWorldTime();
        mob.setState(state);
        mob.setFrozen(false);
        mob.getNavigator().clearPath();
        stopBreaking();
        timer = 0;
        watched = 0;
        growled = false;
    }

    /** Sight needs a clear line and the player in front of the monster; sprinting is heard anyway. */
    private boolean senses(EntityPlayer p) {
        double d = mob.getDistance(p);
        if (d < 6 && !p.isSneaking()) return true;
        if (p.isSprinting() && d < 28) return true;
        if (d > 48 || !mob.getEntitySenses().canSee(p)) return false;
        Vec3d to = p.getPositionVector().subtract(mob.getPositionVector()).normalize();
        return facing(mob.rotationYawHead).dotProduct(to) > 0.3;
    }

    private static Vec3d facing(float yaw) {
        double rad = Math.toRadians(yaw);
        return new Vec3d(-Math.sin(rad), 0, Math.cos(rad));
    }

    private boolean isWatched() {
        Vec3d to = new Vec3d(mob.posX - target.posX,
                mob.posY + mob.getEyeHeight() - target.posY - target.getEyeHeight(), mob.posZ - target.posZ).normalize();
        return target.getLook(1).dotProduct(to) > 0.55 && target.canEntityBeSeen(mob);
    }

    private double flatDistance() {
        double dx = target.posX - mob.posX, dz = target.posZ - mob.posZ;
        return Math.sqrt(dx * dx + dz * dz);
    }

    private boolean inReach() {
        double up = target.posY - mob.posY;
        return flatDistance() < 3.4 && up > -1.5 && up < 5.2 && mob.getEntitySenses().canSee(target);
    }

    @Override
    public void updateTask() {
        timer++;
        if (cooldown > 0) cooldown--;
        if (calm > 0) calm--;
        if (mob.getState() == EntityIkiris.BURROW) {
            burrowing();
            return;
        }
        if (mob.getState() == EntityIkiris.TREE) {
            chaseStart = -1;
            asTree();
            return;
        }
        if (chaseStart >= 0 && mob.world.getTotalWorldTime() - chaseStart >= 1200) {     // a minute, then it leaves
            chaseStart = -1;
            change(EntityIkiris.BURROW);
            mob.playSound(ModSounds.IKIRIS_BURROW, 4.0F, 1.0F);
            return;
        }
        if (mob.getState() == EntityIkiris.WAKE) {
            waking();
            return;
        }
        if (!valid(target)) {
            target = null;
            EntityPlayer near = mob.world.getClosestPlayerToEntity(mob, 48);
            if (mob.getState() != EntityIkiris.IDLE) change(EntityIkiris.IDLE);
            if (valid(near) && senses(near)) hear(near);
            idle();
            return;
        }
        boolean sensed = senses(target);
        if (sensed) {
            lastSeen = target.getPositionVector();
            unseen = 0;
        } else {
            unseen++;
        }
        switch (mob.getState()) {
            case EntityIkiris.STALK:
                stalk();
                break;
            case EntityIkiris.HUNT:
                hunt();
                break;
            case EntityIkiris.ATTACK:
                attack();
                break;
            case EntityIkiris.FLEE:
                flee();
                break;
            default:
                if (sensed) wake();
                idle();
        }
    }

    private void burrowing() {
        mob.getNavigator().clearPath();
        mob.motionX = 0;
        mob.motionZ = 0;
        BlockPos under = new BlockPos(mob.posX, mob.posY - 0.2, mob.posZ);
        if (timer > 20 && timer < 90 && timer % 4 == 0 && mob.world instanceof WorldServer
                && !mob.world.isAirBlock(under)) {
            ((WorldServer) mob.world).spawnParticle(EnumParticleTypes.BLOCK_CRACK, mob.posX, mob.posY + 0.1,
                    mob.posZ, 25, 0.6, 0.1, 0.6, 0.15, Block.getStateId(mob.world.getBlockState(under)));
        }
        if (timer >= EntityIkiris.BURROW_TICKS) mob.setDead();
    }

    /** Perfectly still until somebody comes close. */
    private void asTree() {
        mob.getNavigator().clearPath();
        if (mob.ticksExisted % 100 == 0 && mob.world.isDaytime()
                && mob.world.getClosestPlayerToEntity(mob, 24) == null) {
            mob.setDead();                                    // gone by morning
            return;
        }
        EntityPlayer near = mob.world.getClosestPlayerToEntity(mob, 8);
        if (valid(near) && mob.getDistance(near) < (near.isSneaking() ? 4.5 : 8)
                && mob.getEntitySenses().canSee(near)) {
            hear(near);
        }
    }

    private void waking() {
        mob.getNavigator().clearPath();
        if (!valid(target)) {
            change(EntityIkiris.IDLE);
            return;
        }
        if (timer > 25) face(8);
        if (timer >= EntityIkiris.WAKE_TICKS) {
            lastSeen = target.getPositionVector();
            unseen = 0;
            change(EntityIkiris.HUNT);
        }
    }

    private void face(float step) {
        float yaw = (float) (MathHelper.atan2(target.posZ - mob.posZ, target.posX - mob.posX) * 180 / Math.PI) - 90;
        mob.rotationYaw = mob.renderYawOffset = mob.rotationYawHead =
                mob.rotationYaw + MathHelper.clamp(MathHelper.wrapDegrees(yaw - mob.rotationYaw), -step, step);
    }

    private void idle() {
        // left alone long enough, it goes back to being a tree, or is gone with the daylight
        if (timer > 400) {
            if (!mob.world.isDaytime()) change(EntityIkiris.TREE);
            else if (mob.world.getClosestPlayerToEntity(mob, 32) == null) mob.setDead();
        }
        if (mob.getNavigator().noPath() && mob.getRNG().nextInt(80) == 0) {
            mob.goTo(mob.posX + mob.getRNG().nextInt(21) - 10, mob.posY,
                    mob.posZ + mob.getRNG().nextInt(21) - 10, 0.6);
        }
    }

    private void stalk() {
        mob.getLookHelper().setLookPositionWithEntity(target, 30, 30);
        double d = mob.getDistance(target);
        if (isWatched()) {
            watched++;
            mob.setFrozen(true);
            mob.getNavigator().clearPath();
            mob.getMoveHelper().strafe(0, 0);
            mob.setMoveForward(0);
            mob.motionX = 0;
            mob.motionZ = 0;
            stopBreaking();
            // stared at from close up for too long: it stops pretending
            if (watched > 60 && d < 12) change(EntityIkiris.HUNT);
            return;
        }
        watched = Math.max(0, watched - 2);
        mob.setFrozen(false);
        if (inReach()) {
            startAttack();
            return;
        }
        if (!growled && d < 7) {                                 // the player's one warning
            growled = true;
            mob.playSound(SoundEvents.ENTITY_WOLF_GROWL, 0.8F, 0.4F);
        }
        Vec3d behind = lastSeen.subtract(target.getLook(1).scale(d > 8 ? 4 : 0));
        chase(d > 6 ? behind : lastSeen, 0.6);
        if (unseen > 600) change(EntityIkiris.IDLE);
    }

    private void hunt() {
        mob.getLookHelper().setLookPositionWithEntity(target, 30, 30);
        if (inReach() && cooldown == 0) {
            startAttack();
            return;
        }
        chase(lastSeen, 1.3);
        if (unseen > 300) change(EntityIkiris.IDLE);
    }

    /** Go there by whatever means: walk, crawl, climb, or tear a way through. */
    private void chase(Vec3d goal, double speed) {
        if (timer % 10 == 1 || mob.getNavigator().noPath()) mob.goTo(goal.x, goal.y, goal.z, speed);

        if (mob.getNavigator().noPath()) {
            mob.getMoveHelper().setMoveTo(goal.x, goal.y, goal.z, speed);
        }

        if (timer % 20 == 0) {
            stuck = mob.getPositionVector().distanceTo(stuckAt) < 0.8 ? stuck + 1 : 0;
            stuckAt = mob.getPositionVector();
        }
        if (breaking != null) keepBreaking();
        else if (stuck >= 1) findObstacle(goal);
    }

    private void findObstacle(Vec3d goal) {
        BlockPos feet = new BlockPos(mob.posX, mob.posY + 0.1, mob.posZ);
        Vec3d flat = new Vec3d(goal.x - mob.posX, 0, goal.z - mob.posZ);
        if (goal.y < mob.posY - 1.5 && Math.sqrt(flat.dotProduct(flat)) < 2) {      // the player is underneath: dig
            if (mob.canBreak(feet.down())) startBreaking(feet.down());
            return;
        }
        Vec3d dir = flat.normalize();
        for (double reach = 0.5; reach <= 2.0; reach += 0.5) {
            for (int up = 0; up < 3; up++) {                   // it needs a hole as tall as it can duck to
                BlockPos at = new BlockPos(mob.posX + dir.x * reach, mob.posY + 0.1 + up, mob.posZ + dir.z * reach);
                if (mob.canBreak(at)) {
                    startBreaking(at);
                    return;
                }
            }
        }
        if (mob.canBreak(feet.up(3))) startBreaking(feet.up(3));
    }

    private void startBreaking(BlockPos pos) {
        breaking = pos;
        float hardness = mob.world.getBlockState(pos).getBlockHardness(mob.world, pos);
        breakTime = 0;
        breakNeed = MathHelper.clamp((int) (hardness * 30), 20, 160);
    }

    private void keepBreaking() {
        if (!mob.canBreak(breaking) || mob.getDistanceSq(breaking) > 16) {
            stopBreaking();
            return;
        }
        breakTime++;
        mob.getLookHelper().setLookPosition(breaking.getX() + 0.5, breaking.getY() + 0.5,
                breaking.getZ() + 0.5, 30, 30);
        if (breakTime % 10 == 1) {
            mob.swingArm(net.minecraft.util.EnumHand.MAIN_HAND);
            mob.playSound(SoundEvents.ENTITY_ZOMBIE_ATTACK_DOOR_WOOD, 0.7F, 0.6F);
        }
        mob.world.sendBlockBreakProgress(mob.getEntityId(), breaking, breakTime * 10 / Math.max(1, breakNeed));
        if (breakTime >= breakNeed) {
            mob.world.destroyBlock(breaking, true);
            stopBreaking();
        }
    }

    private void stopBreaking() {
        if (breaking != null) mob.world.sendBlockBreakProgress(mob.getEntityId(), breaking, -1);
        breaking = null;
        stuck = 0;
    }

    private void startAttack() {
        change(EntityIkiris.ATTACK);
        attackTick = 0;
    }

    /** Matches the animation: right claw, left claw, then both from above. */
    private void attack() {
        attackTick++;
        mob.getNavigator().clearPath();
        mob.getLookHelper().setLookPositionWithEntity(target, 20, 30);
        if (attackTick < 45) {
            float yaw = (float) (MathHelper.atan2(target.posZ - mob.posZ, target.posX - mob.posX)
                    * 180 / Math.PI) - 90;
            mob.rotationYaw = mob.renderYawOffset = mob.rotationYaw
                    + MathHelper.clamp(MathHelper.wrapDegrees(yaw - mob.rotationYaw), -12, 12);
        }
        boolean lunge = attackTick == 20 || attackTick == 35 || attackTick == 50;
        if (lunge && flatDistance() > 1.5) {
            Vec3d dir = new Vec3d(target.posX - mob.posX, 0, target.posZ - mob.posZ).normalize();
            mob.motionX += dir.x * 0.35;
            mob.motionZ += dir.z * 0.35;
        }
        if (attackTick == 22 || attackTick == 37) hit(5, 0.4F);
        if (attackTick == 52) hit(9, 1.0F);
        if (attackTick >= 63) {
            cooldown = 30;
            change(mob.getRNG().nextInt(10) == 0 ? EntityIkiris.STALK : EntityIkiris.HUNT);
        }
    }

    private void hit(float damage, float knockback) {
        mob.playSound(SoundEvents.ENTITY_PLAYER_ATTACK_SWEEP, 1.0F, 0.6F);
        Vec3d to = new Vec3d(target.posX - mob.posX, 0, target.posZ - mob.posZ).normalize();
        if (!inReach() || facing(mob.rotationYaw).dotProduct(to) < 0.3) return;
        if (damage > 6 && target.isActiveItemStackBlocking()) target.disableShield(true);
        if (target.attackEntityFrom(DamageSource.causeMobDamage(mob), damage)) {
            target.knockBack(mob, knockback, -to.x, -to.z);
            target.velocityChanged = true;
        }
    }

    private void flee() {
        if (timer % 10 == 0) mob.bleed(8);
        if (mob.getNavigator().noPath() || timer % 30 == 1) {
            Vec3d away = mob.getPositionVector().subtract(target.getPositionVector()).normalize();
            mob.goTo(mob.posX + away.x * 16 + mob.getRNG().nextInt(9) - 4, mob.posY,
                    mob.posZ + away.z * 16 + mob.getRNG().nextInt(9) - 4, 1.4);
        }
        boolean gone = mob.getDistance(target) > 30 || !target.canEntityBeSeen(mob);
        if (timer > 300 || timer > 100 && gone) {
            target = null;
            change(EntityIkiris.IDLE);
        }
    }
}
