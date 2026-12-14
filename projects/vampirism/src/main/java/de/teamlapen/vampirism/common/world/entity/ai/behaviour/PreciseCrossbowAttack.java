package de.teamlapen.vampirism.common.world.entity.ai.behaviour;

import de.teamlapen.vampirism.common.world.items.crossbow.TechCrossbowItem;
import com.google.common.collect.ImmutableMap;
import de.teamlapen.vampirism.common.core.ModAttributes;
import de.teamlapen.vampirism.common.core.ModMemoryTypes;
import de.teamlapen.vampirism.common.world.entity.QuarrelEntity;
import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import de.teamlapen.vampirism.common.world.entity.hunter.brain.HunterLookControl;
import de.teamlapen.vampirism.common.world.entity.hunter.brain.HunterThreats;
import de.teamlapen.vampirism.common.world.entity.hunter.gaze.HunterEyes;
import de.teamlapen.vampirism.common.world.items.crossbow.HunterCrossbowItem;
import de.teamlapen.vampirism.common.world.items.crossbow.QuarrelItem;
import de.teamlapen.vampirism.misc.mixin.accessor.CrossbowItemAccessor;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.behavior.Behavior;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.util.Mth;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ChargedProjectiles;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.Optional;

public class PreciseCrossbowAttack extends Behavior<Hunter> {

    private static final int TIMEOUT = 1200;
    private static final float AIM_TOLERANCE = 3.0F;
    private static final int AIM_HOLD_TICKS = 8;
    private static final double MIN_LOOK_DISTANCE = 4.0D;
    private static final double PROJECTILE_DROP = 0.1D;
    private static final int MIN_ATTACK_DELAY = 20;
    private static final int ATTACK_DELAY_SPREAD = 20;
    private static final int MIN_FOLLOW_UP_DELAY = 8;
    private static final int FOLLOW_UP_DELAY_SPREAD = 8;
    private static final double WAIT_DISTANCE = 16.0D;
    private static final double CLOSING_SPEED = 0.02D;
    private static final double BASE_AIM_TICKS = 8.0D;
    private static final double AIM_TICKS_PER_BLOCK = 0.8D;
    private static final int URGENT_AIM_TICKS = 4;
    private static final int URGENT_HOLD_TICKS = 3;
    private static final int FRESH_ENGAGEMENT_GAP = 40;

    private int attackDelay;
    private int drawDelay;
    private long lastEngaged = Long.MIN_VALUE;
    private int alignedTicks;
    private CrossbowState crossbowState = CrossbowState.UNCHARGED;

    public PreciseCrossbowAttack() {
        super(ImmutableMap.of(
                MemoryModuleType.LOOK_TARGET,
                MemoryStatus.REGISTERED,
                MemoryModuleType.ATTACK_TARGET,
                MemoryStatus.VALUE_PRESENT,
                ModMemoryTypes.AIM_TARGET.get(),
                MemoryStatus.REGISTERED
        ), TIMEOUT);
    }

    @Override
    protected boolean checkExtraStartConditions(ServerLevel level, Hunter shooter) {
        LivingEntity target = shooter.getBrain().getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null);
        return target != null && target.isAlive() && shooter.isHolding(item -> item.getItem() instanceof CrossbowItem) && shooter.isRangedClass();
    }

    @Override
    protected boolean canStillUse(ServerLevel level, Hunter shooter, long gameTime) {
        LivingEntity target = shooter.getBrain().getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null);
        return target != null && target.isAlive();
    }

    @Override
    protected void start(ServerLevel level, Hunter shooter, long gameTime) {
        ItemStack crossbow = heldCrossbow(shooter);
        boolean fresh = gameTime - this.lastEngaged > FRESH_ENGAGEMENT_GAP;
        this.drawDelay = fresh && CrossbowItem.isCharged(crossbow) ? CrossbowItem.getChargeDuration(crossbow, shooter) / 2 : 0;
        this.lastEngaged = gameTime;
    }

    @Override
    protected void tick(ServerLevel level, Hunter shooter, long gameTime) {
        this.lastEngaged = gameTime;
        LivingEntity target = shooter.getBrain().getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null);
        if (target == null || !target.isAlive()) return;

        boolean seesTarget = shooter.hasLineOfSight(target) && !HunterThreats.isSubmerged(target);
        boolean isCharging = this.crossbowState == CrossbowState.CHARGING || shooter.isUsingItem();

        if (seesTarget && !isCharging) {
            Vec3 direction = planShot(shooter, target);
            Vec3 eye = shooter.getEyePosition();
            Vec3 aimPos = eye.add(direction.scale(Math.max(MIN_LOOK_DISTANCE, eye.distanceTo(target.getBoundingBox().getCenter()))));
            shooter.getLookControl().setLookAt(aimPos.x, aimPos.y, aimPos.z, 45.0F, 45.0F);
            shooter.getBrain().setMemory(ModMemoryTypes.AIM_TARGET.get(), aimPos);
            shooter.setShotPlan(direction);
            if (isAligned(shooter, eye, aimPos)) {
                this.alignedTicks++;
            } else {
                this.alignedTicks = 0;
            }
        } else {
            this.alignedTicks = 0;
        }

        if (seesTarget || this.crossbowState != CrossbowState.READY_TO_ATTACK) {
            crossbowAttack(shooter, target);
        }
    }

    @Override
    protected void stop(ServerLevel level, Hunter entity, long gameTime) {
        if (entity.isUsingItem()) {
            entity.stopUsingItem();
        }

        if (entity.isHolding(stack -> stack.getItem() instanceof CrossbowItem)) {
            entity.setChargingCrossbow(false);
        }

        this.crossbowState = CrossbowState.UNCHARGED;
        this.alignedTicks = 0;
        this.drawDelay = 0;
        this.lastEngaged = gameTime;
        entity.getBrain().eraseMemory(ModMemoryTypes.SEE_TIME.get());
    }

    private void crossbowAttack(Hunter shooter, LivingEntity target) {
        switch (this.crossbowState) {
            case UNCHARGED -> {
                if (CrossbowItem.isCharged(heldCrossbow(shooter))) {
                    finishCharging(shooter);
                    return;
                }

                shooter.startUsingItem(ProjectileUtil.getWeaponHoldingHand(shooter, item -> item instanceof CrossbowItem));                this.crossbowState = CrossbowState.CHARGING;
                shooter.setChargingCrossbow(true);
            }
            case CHARGING -> {
                if (CrossbowItem.isCharged(heldCrossbow(shooter))) {
                    finishCharging(shooter);
                    return;
                }

                if (!shooter.isUsingItem()) {                    this.crossbowState = CrossbowState.UNCHARGED;
                    return;
                }

                if (shooter.getTicksUsingItem() >= CrossbowItem.getChargeDuration(shooter.getUseItem(), shooter)) {
                    shooter.releaseUsingItem();
                    if (CrossbowItem.isCharged(heldCrossbow(shooter))) {
                        finishCharging(shooter);
                    } else {
                        this.crossbowState = CrossbowState.UNCHARGED;
                    }
                }
            }
            case CHARGED -> {
                if (!shouldWait(shooter, target)) this.attackDelay = 0;
                this.attackDelay--;
                this.drawDelay--;
                if (this.attackDelay <= 0 && this.drawDelay <= 0) {
                    this.crossbowState = CrossbowState.READY_TO_ATTACK;
                }
            }
            case READY_TO_ATTACK -> {
                boolean urgent = shooter.getBrain().hasMemoryValue(ModMemoryTypes.URGENT_SHOT.get());
                int seeTime = shooter.getBrain().getMemory(ModMemoryTypes.SEE_TIME.get()).orElse(0);
                if (seeTime < (urgent ? URGENT_AIM_TICKS : aimTicks(shooter.distanceTo(target)))) {
                    shooter.getBrain().setMemory(ModMemoryTypes.SEE_TIME.get(), seeTime + 1);
                    return;
                }
                if (this.alignedTicks < (urgent ? URGENT_HOLD_TICKS : AIM_HOLD_TICKS)) return;

                shooter.performRangedAttack(target, 1.0F);
                this.crossbowState = CrossbowState.UNCHARGED;
                shooter.getBrain().eraseMemory(ModMemoryTypes.REPOSITIONING_COOLDOWN.get());
                shooter.getBrain().eraseMemory(ModMemoryTypes.SEE_TIME.get());
                shooter.getBrain().eraseMemory(ModMemoryTypes.URGENT_SHOT.get());
            }
        }
    }

    private void finishCharging(Hunter shooter) {
        if (shooter.isUsingItem()) {
            shooter.releaseUsingItem();
        }
        this.crossbowState = CrossbowState.CHARGED;
        this.attackDelay = heldCrossbow(shooter).getItem() instanceof TechCrossbowItem
                ? MIN_FOLLOW_UP_DELAY + shooter.getRandom().nextInt(FOLLOW_UP_DELAY_SPREAD)
                : MIN_ATTACK_DELAY + shooter.getRandom().nextInt(ATTACK_DELAY_SPREAD);
        shooter.setChargingCrossbow(false);
    }

    public static int aimTicks(double distance) {
        return (int) Math.round(BASE_AIM_TICKS + AIM_TICKS_PER_BLOCK * distance);
    }

    private static boolean shouldWait(Hunter shooter, LivingEntity target) {
        if (shooter.getBrain().hasMemoryValue(ModMemoryTypes.URGENT_SHOT.get())) return false;
        if (shooter.distanceTo(target) <= WAIT_DISTANCE) return false;
        Vec3 toShooter = new Vec3(shooter.getX() - target.getX(), 0.0D, shooter.getZ() - target.getZ());
        if (toShooter.lengthSqr() < 1.0E-4D) return false;
        Vec3 motion = new Vec3(target.getX() - target.xo, 0.0D, target.getZ() - target.zo);
        return motion.dot(toShooter.normalize()) <= CLOSING_SPEED;
    }

    private static ItemStack heldCrossbow(Hunter shooter) {
        return shooter.getItemInHand(ProjectileUtil.getWeaponHoldingHand(shooter, item -> item instanceof CrossbowItem));
    }

    private static Vec3 planShot(Hunter shooter, LivingEntity target) {
        ItemStack crossbow = heldCrossbow(shooter);
        ChargedProjectiles loaded = crossbow.getOrDefault(DataComponents.CHARGED_PROJECTILES, ChargedProjectiles.EMPTY);
        ItemStack projectile = loaded.isEmpty() ? shooter.getQuarrel(crossbow) : loaded.itemCopies().getFirst();
        float speed = Hunter.ARROW_VELOCITY;
        float gravity = 1.0F;
        if (crossbow.getItem() instanceof HunterCrossbowItem hunterCrossbow) {
            speed = hunterCrossbow.getProjectileSpeed(projectile, speed);
            if (projectile.getItem() instanceof QuarrelItem) gravity = hunterCrossbow.getProjectileGravity(crossbow, projectile, shooter.level());
        }
        Vec3 origin = shooter.getEyePosition().subtract(0.0D, PROJECTILE_DROP, 0.0D);
        return BallisticAim.calculateShotDirection(shooter.level(), shooter, origin, target, speed, gravity);
    }

    private static boolean isAligned(Hunter shooter, Vec3 eye, Vec3 aimPos) {
        float yaw = HunterEyes.yawTo(eye, aimPos);
        float pitch = Mth.clamp(HunterEyes.pitchTo(eye, aimPos), -HunterLookControl.MAX_CAPTURED_PITCH, HunterLookControl.MAX_CAPTURED_PITCH);
        return Math.abs(Mth.wrapDegrees(yaw - shooter.getYHeadRot())) <= AIM_TOLERANCE && Math.abs(pitch - shooter.getXRot()) <= AIM_TOLERANCE;
    }

    public static boolean shootAimedProjectile(LivingEntity shooter, Projectile projectile, int index, float velocity, float inaccuracy, float angle) {
        if (!(shooter instanceof Hunter hunter)) return false;

        LivingEntity target = hunter.getBrain().getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null);
        Optional<Vec3> aimTargetOpt = hunter.getBrain().getMemory(ModMemoryTypes.AIM_TARGET.get());
        if (target == null && aimTargetOpt.isEmpty()) return false;

        Vec3 delta;
        Vec3 planned = hunter.getShotPlan();
        if (planned != null) {
            delta = planned;
        } else if (target != null) {
            float gravityFactor = projectile instanceof QuarrelEntity quarrel ? quarrel.getGravityFactor() : 1.0F;
            delta = BallisticAim.calculateShotDirection(shooter.level(), projectile, projectile.position(), target, velocity, gravityFactor);
        } else {
            delta = aimTargetOpt.get().subtract(shooter.position().add(0, shooter.getEyeHeight(), 0));
        }

        Vector3f shotVector = CrossbowItemAccessor.invokeGetProjectileShotVector(shooter, delta, angle);

        double accuracyMod = 1.0;
        if (shooter.getAttributes().hasAttribute(ModAttributes.ACCURACY)) {
            accuracyMod = shooter.getAttributeValue(ModAttributes.ACCURACY);
        }

        float focus = target != null ? hunter.getAimFocus(target) : 1.0f;
        float adjustedInaccuracy = Math.max(0.0f, inaccuracy / (float) accuracyMod * focus);
        projectile.shoot(shotVector.x(), shotVector.y(), shotVector.z(), velocity, adjustedInaccuracy);

        float pitch = CrossbowItemAccessor.invokeGetShotPitch(shooter.getRandom(), index);
        shooter.level().playSound(null, shooter.getX(), shooter.getY(), shooter.getZ(), SoundEvents.CROSSBOW_SHOOT, shooter.getSoundSource(), 1.0F, pitch);

        return true;
    }

    public enum CrossbowState {
        UNCHARGED,
        CHARGING,
        CHARGED,
        READY_TO_ATTACK
    }
}
