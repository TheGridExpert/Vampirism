package de.teamlapen.vampirism.common.world.entity.ai.behaviour;

import de.teamlapen.vampirism.common.world.items.crossbow.TechCrossbowItem;
import com.google.common.collect.ImmutableMap;
import de.teamlapen.vampirism.common.core.ModAttributes;
import de.teamlapen.vampirism.common.core.ModMemoryTypes;
import de.teamlapen.vampirism.common.world.entity.QuarrelEntity;
import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import de.teamlapen.vampirism.common.world.entity.hunter.brain.HunterBodyControl;
import de.teamlapen.vampirism.common.world.entity.hunter.brain.HunterLookControl;
import de.teamlapen.vampirism.common.world.entity.hunter.brain.HunterThreats;
import de.teamlapen.vampirism.common.world.entity.hunter.gaze.HunterEyes;
import de.teamlapen.vampirism.common.world.entity.hunter.trace.HunterTrace;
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
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

public class PreciseCrossbowAttack extends Behavior<Hunter> {

    private static final int TIMEOUT = 1200;
    private static final float AIM_TOLERANCE = 3.0F;
    private static final double TARGET_SIZE_SHARE = 0.5D;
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
    private static final double FACING_RANGE = 24.0D;
    private static final double COVER_RANGE = 32.0D;
    private static final int COVER_MEMORY_TICKS = 60;
    private static final double RETREAT_SHOT_RANGE = 12.0D;
    private static final double RETREAT_KEEP_RANGE = 16.0D;

    private final boolean retreating;
    private int attackDelay;
    private int drawDelay;
    private long lastEngaged = Long.MIN_VALUE;
    private int alignedTicks;
    private float aimError;
    private float aimTolerance;
    private @Nullable LivingEntity retreatTarget;
    private @Nullable LivingEntity seenTarget;
    private @Nullable Vec3 seenAt;
    private long seenTick;
    private CrossbowState crossbowState = CrossbowState.UNCHARGED;

    public PreciseCrossbowAttack() {
        this(false);
    }

    private PreciseCrossbowAttack(boolean retreating) {
        super(retreating ? ImmutableMap.of(
                MemoryModuleType.LOOK_TARGET,
                MemoryStatus.REGISTERED,
                ModMemoryTypes.NEAREST_VISIBLE_HOSTILES.get(),
                MemoryStatus.VALUE_PRESENT,
                ModMemoryTypes.AIM_TARGET.get(),
                MemoryStatus.REGISTERED
        ) : ImmutableMap.of(
                MemoryModuleType.LOOK_TARGET,
                MemoryStatus.REGISTERED,
                MemoryModuleType.ATTACK_TARGET,
                MemoryStatus.VALUE_PRESENT,
                ModMemoryTypes.AIM_TARGET.get(),
                MemoryStatus.REGISTERED
        ), TIMEOUT);
        this.retreating = retreating;
    }

    public static PreciseCrossbowAttack whileRetreating() {
        return new PreciseCrossbowAttack(true);
    }

    @Override
    protected boolean checkExtraStartConditions(ServerLevel level, Hunter shooter) {
        if (!shooter.isRangedClass() || !shooter.isHolding(item -> item.getItem() instanceof CrossbowItem) || shooter.getSidearm().isActive()) return false;
        if (this.retreating) {
            if (!CrossbowItem.isCharged(heldCrossbow(shooter))) return false;
            this.retreatTarget = findRetreatTarget(shooter);
            return this.retreatTarget != null;
        }
        LivingEntity target = shooter.getBrain().getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null);
        return target != null && target.isAlive();
    }

    @Override
    protected boolean canStillUse(ServerLevel level, Hunter shooter, long gameTime) {
        if (!shooter.isHolding(item -> item.getItem() instanceof CrossbowItem) || shooter.getSidearm().isActive()) return false;
        LivingEntity target = currentTarget(shooter);
        if (target == null || !target.isAlive()) return false;
        if (!this.retreating) return true;
        return CrossbowItem.isCharged(heldCrossbow(shooter)) && shooter.distanceToSqr(target) <= RETREAT_KEEP_RANGE * RETREAT_KEEP_RANGE;
    }

    @Override
    protected void start(ServerLevel level, Hunter shooter, long gameTime) {
        ItemStack crossbow = heldCrossbow(shooter);
        boolean fresh = gameTime - this.lastEngaged > FRESH_ENGAGEMENT_GAP;
        this.drawDelay = !this.retreating && fresh && CrossbowItem.isCharged(crossbow) ? CrossbowItem.getChargeDuration(crossbow, shooter) / 2 : 0;
        this.lastEngaged = gameTime;
        if (this.retreating) {
            this.crossbowState = CrossbowState.READY_TO_ATTACK;
            shooter.getBrain().eraseMemory(ModMemoryTypes.SEE_TIME.get());
        }
    }

    @Override
    protected void tick(ServerLevel level, Hunter shooter, long gameTime) {
        this.lastEngaged = gameTime;
        LivingEntity target = currentTarget(shooter);
        if (target == null || !target.isAlive()) return;
        if (!shooter.isMainWeaponReady()) {
            this.alignedTicks = 0;
            shooter.setShotStatus("raising crossbow");
            return;
        }

        boolean seesTarget = shooter.hasLineOfSight(target) && !HunterThreats.isSubmerged(target);
        if (seesTarget) {
            this.seenTarget = target;
            this.seenAt = target.getBoundingBox().getCenter();
            this.seenTick = gameTime;
        }
        boolean isCharging = this.crossbowState == CrossbowState.CHARGING || shooter.isUsingItem();
        if (seesTarget && (!isCharging || shooter.getCombatFacing() != null) && shooter.distanceToSqr(target) <= FACING_RANGE * FACING_RANGE) shooter.faceWhileMoving(target);

        boolean clearShot = false;
        if (seesTarget && !isCharging) {
            BallisticAim.Aim aim = planShot(shooter, target);
            clearShot = aim.clear();
            Vec3 direction = aim.direction();
            Vec3 eye = shooter.getEyePosition();
            double distance = eye.distanceTo(target.getBoundingBox().getCenter());
            Vec3 aimPos = eye.add(direction.scale(Math.max(MIN_LOOK_DISTANCE, distance)));
            shooter.getLookControl().setLookAt(aimPos.x, aimPos.y, aimPos.z, 45.0F, 45.0F);
            shooter.getBrain().setMemory(ModMemoryTypes.AIM_TARGET.get(), aimPos);
            shooter.setShotPlan(direction);
            shooter.markAiming();
            if (isAligned(shooter, target, eye, aimPos, distance)) {
                this.alignedTicks++;
            } else {
                this.alignedTicks = 0;
            }
        } else {
            this.alignedTicks = 0;
        }

        if (this.crossbowState != CrossbowState.READY_TO_ATTACK || (seesTarget && clearShot)) {
            crossbowAttack(level, shooter, target);
        } else {
            Vec3 aimPos = seesTarget ? target.getBoundingBox().getCenter() : lastSeenPoint(target, gameTime);
            if (aimPos != null) {
                coverHiddenTarget(shooter, target, aimPos, seesTarget);
                shooter.setShotStatus(seesTarget ? "blocked shot, covering" : "no sight, covering");
            } else {
                this.alignedTicks = 0;
                shooter.setShotStatus("no sight, lowered");
            }
        }
    }

    private @Nullable Vec3 lastSeenPoint(LivingEntity target, long gameTime) {
        if (this.seenTarget != target || this.seenAt == null || gameTime - this.seenTick > COVER_MEMORY_TICKS) return null;
        return this.seenAt;
    }

    private void coverHiddenTarget(Hunter shooter, LivingEntity target, Vec3 aimPos, boolean aimed) {
        Vec3 eye = shooter.getEyePosition();
        double distance = eye.distanceTo(aimPos);
        if (distance > COVER_RANGE) {
            this.alignedTicks = 0;
            return;
        }
        if (aimed && distance <= FACING_RANGE) shooter.faceWhileMoving(target);
        if (!aimed) {
            shooter.getLookControl().setLookAt(aimPos.x, aimPos.y, aimPos.z, 45.0F, 45.0F);
            shooter.getBrain().setMemory(ModMemoryTypes.AIM_TARGET.get(), aimPos);
            shooter.markAiming();
            this.alignedTicks = isAligned(shooter, target, eye, aimPos, distance) ? this.alignedTicks + 1 : 0;
        }
        int seeTime = shooter.getBrain().getMemory(ModMemoryTypes.SEE_TIME.get()).orElse(0);
        if (seeTime < aimTicks(distance)) shooter.getBrain().setMemory(ModMemoryTypes.SEE_TIME.get(), seeTime + 1);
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
        this.retreatTarget = null;
        this.seenTarget = null;
        this.seenAt = null;
        entity.setShotStatus("none");
        entity.getBrain().eraseMemory(ModMemoryTypes.SEE_TIME.get());
    }

    private @Nullable LivingEntity currentTarget(Hunter shooter) {
        if (this.retreating) return this.retreatTarget;
        return shooter.getBrain().getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null);
    }

    private static @Nullable LivingEntity findRetreatTarget(Hunter shooter) {
        List<LivingEntity> hostiles = shooter.getBrain().getMemory(ModMemoryTypes.NEAREST_VISIBLE_HOSTILES.get()).orElse(List.of());
        for (LivingEntity hostile : hostiles) {
            if (shooter.distanceToSqr(hostile) > RETREAT_SHOT_RANGE * RETREAT_SHOT_RANGE) continue;
            if (!hostile.isAlive() || !HunterThreats.isPursuer(shooter, hostile) || !HunterThreats.canShoot(hostile)) continue;
            if (shooter.distanceTo(hostile) < HunterThreats.getMinShootDistance(hostile)) continue;
            if (shooter.hasLineOfSight(hostile)) return hostile;
        }
        return null;
    }

    private void crossbowAttack(ServerLevel level, Hunter shooter, LivingEntity target) {
        switch (this.crossbowState) {
            case UNCHARGED -> {
                if (CrossbowItem.isCharged(heldCrossbow(shooter))) {
                    finishCharging(shooter);
                    return;
                }
                if (this.retreating) return;

                shooter.startUsingItem(ProjectileUtil.getWeaponHoldingHand(shooter, item -> item instanceof CrossbowItem));
                this.crossbowState = CrossbowState.CHARGING;
                shooter.setChargingCrossbow(true);
                shooter.setShotStatus("charging");
            }
            case CHARGING -> {
                if (CrossbowItem.isCharged(heldCrossbow(shooter))) {
                    finishCharging(shooter);
                    return;
                }

                if (!shooter.isUsingItem()) {
                    this.crossbowState = CrossbowState.UNCHARGED;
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
                boolean urgent = isUrgent(shooter);
                if (!shouldWait(shooter, target)) this.attackDelay = 0;
                if (urgent) this.drawDelay = 0;
                this.attackDelay--;
                this.drawDelay--;
                shooter.setShotStatus("delay");
                if (this.attackDelay <= 0 && this.drawDelay <= 0) {
                    this.crossbowState = CrossbowState.READY_TO_ATTACK;
                }
            }
            case READY_TO_ATTACK -> {
                boolean urgent = isUrgent(shooter);
                int seeTime = shooter.getBrain().getMemory(ModMemoryTypes.SEE_TIME.get()).orElse(0);
                if (seeTime < (urgent ? URGENT_AIM_TICKS : aimTicks(shooter.distanceTo(target)))) {
                    shooter.getBrain().setMemory(ModMemoryTypes.SEE_TIME.get(), seeTime + 1);
                    shooter.setShotStatus("aiming");
                    return;
                }
                if (this.alignedTicks < (urgent ? URGENT_HOLD_TICKS : AIM_HOLD_TICKS)) {
                    shooter.setShotStatus(turnTicks(shooter, target.getEyePosition()) > 0.0D ? "turning" : "aligning");
                    return;
                }

                traceShot(shooter, target, seeTime, urgent);
                shooter.performRangedAttack(target, 1.0F);
                shooter.setShotStatus("fired");
                this.crossbowState = CrossbowState.UNCHARGED;
                shooter.getBrain().eraseMemory(ModMemoryTypes.REPOSITIONING_COOLDOWN.get());
                shooter.getBrain().eraseMemory(ModMemoryTypes.SEE_TIME.get());
                shooter.getBrain().eraseMemory(ModMemoryTypes.URGENT_SHOT.get());
            }
        }
    }

    private boolean isUrgent(Hunter shooter) {
        return this.retreating || shooter.getBrain().hasMemoryValue(ModMemoryTypes.URGENT_SHOT.get());
    }

    private void traceShot(Hunter shooter, LivingEntity target, int seeTime, boolean urgent) {
        HunterTrace trace = HunterTrace.of(shooter);
        if (trace == null) return;
        Vec3 lead = BallisticAim.observedVelocity(target);
        trace.note("SHOT", String.format(Locale.ROOT, "at %s, %.1f blocks%s%s | aimed %dt, aligned %dt | head off %.1f° of %.1f° | target moves %.2f b/t",
                target.getName().getString(), shooter.distanceTo(target), urgent ? ", urgent" : "", this.retreating ? ", while retreating" : "",
                seeTime, this.alignedTicks, this.aimError, this.aimTolerance, lead.horizontalDistance()));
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

    public static double readyTicks(Hunter shooter, ItemStack crossbow, double distance) {
        double ready = aimTicks(distance) + AIM_HOLD_TICKS;
        if (CrossbowItem.isCharged(crossbow)) return ready;
        int charge = CrossbowItem.getChargeDuration(crossbow, shooter);
        int charged = shooter.isUsingItem() && shooter.getUseItem() == crossbow ? shooter.getTicksUsingItem() : 0;
        double delay = crossbow.getItem() instanceof TechCrossbowItem ? MIN_FOLLOW_UP_DELAY + FOLLOW_UP_DELAY_SPREAD / 2.0D : MIN_ATTACK_DELAY + ATTACK_DELAY_SPREAD / 2.0D;
        return ready + Math.max(0, charge - charged) + delay;
    }

    public static int urgentTicks() {
        return URGENT_AIM_TICKS + URGENT_HOLD_TICKS;
    }

    public static double turnTicks(Hunter shooter, Vec3 target) {
        float apart = Math.abs(Mth.wrapDegrees(HunterEyes.yawTo(shooter.getEyePosition(), target) - shooter.yBodyRot)) - HunterLookControl.MAX_HEAD_YAW;
        return apart <= 0.0F ? 0.0D : Math.ceil(apart / HunterBodyControl.AIM_TURN_SPEED);
    }

    private static boolean shouldWait(Hunter shooter, LivingEntity target) {
        if (shooter.getBrain().hasMemoryValue(ModMemoryTypes.URGENT_SHOT.get())) return false;
        if (shooter.distanceTo(target) <= WAIT_DISTANCE) return false;
        Vec3 toShooter = new Vec3(shooter.getX() - target.getX(), 0.0D, shooter.getZ() - target.getZ());
        if (toShooter.lengthSqr() < 1.0E-4D) return false;
        Vec3 step = BallisticAim.observedStep(target);
        Vec3 motion = new Vec3(step.x, 0.0D, step.z);
        return motion.dot(toShooter.normalize()) <= CLOSING_SPEED;
    }

    private static ItemStack heldCrossbow(Hunter shooter) {
        return shooter.getItemInHand(ProjectileUtil.getWeaponHoldingHand(shooter, item -> item instanceof CrossbowItem));
    }

    private static BallisticAim.Aim planShot(Hunter shooter, LivingEntity target) {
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
        return BallisticAim.calculateShot(shooter.level(), shooter, origin, target, speed, gravity);
    }

    private boolean isAligned(Hunter shooter, LivingEntity target, Vec3 eye, Vec3 aimPos, double distance) {
        float yaw = HunterEyes.yawTo(eye, aimPos);
        float pitch = Mth.clamp(HunterEyes.pitchTo(eye, aimPos), -HunterLookControl.MAX_CAPTURED_PITCH, HunterLookControl.MAX_CAPTURED_PITCH);
        float yawError = Math.abs(Mth.wrapDegrees(yaw - shooter.getYHeadRot()));
        float pitchError = Math.abs(pitch - shooter.getXRot());
        float yawTolerance = Math.max(AIM_TOLERANCE, toleranceFor(target.getBbWidth(), distance));
        float pitchTolerance = Math.max(AIM_TOLERANCE, toleranceFor(target.getBbHeight(), distance));
        this.aimError = Math.max(yawError, pitchError);
        this.aimTolerance = Math.min(yawTolerance, pitchTolerance);
        return yawError <= yawTolerance && pitchError <= pitchTolerance;
    }

    private static float toleranceFor(float size, double distance) {
        return (float) Math.toDegrees(Math.atan2(size * TARGET_SIZE_SHARE, Math.max(1.0D, distance)));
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
