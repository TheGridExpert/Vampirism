package de.teamlapen.vampirism.common.world.entity.ai.behaviour;

import com.google.common.collect.ImmutableMap;
import de.teamlapen.vampirism.common.core.ModMemoryTypes;
import de.teamlapen.vampirism.common.world.entity.ai.navigation.HunterPathNavigation;
import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import de.teamlapen.vampirism.common.world.entity.hunter.brain.HunterMoveControl;
import de.teamlapen.vampirism.common.world.entity.hunter.brain.HunterThreats;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.util.Unit;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.behavior.Behavior;
import net.minecraft.world.entity.ai.behavior.BlockPosTracker;
import net.minecraft.world.entity.ai.behavior.EntityTracker;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.Optional;

public class MoveToPatrolTarget extends Behavior<Mob> {

    private static final double MIN_COOLDOWN_FACTOR = 2.5D;
    private static final double MAX_COOLDOWN_FACTOR = 3.5D;
    private static final double FULL_PAUSE_DISTANCE = 8.0D;
    private static final double MIN_DISTANCE_SCALE = 0.3D;
    private static final int MAX_RETRY_COOLDOWN = 40;
    private static final double REPATH_DISTANCE = 2.0D;
    private static final double REPATH_DISTANCE_SHARE = 0.25D;
    private static final long REPATH_INTERVAL = 10L;
    private static final double ARRIVAL_RADIUS = 0.35D;
    private static final double ARRIVAL_HEIGHT = 1.0D;
    private static final long RETREAT_REPATH_INTERVAL = 20L;
    private static final long PROGRESS_GRACE = 40L;
    private static final double PROGRESS_STEP = 0.5D;

    private final int minCooldown;
    private final int maxCooldown;
    private int retryCooldown;
    private @Nullable Path path;
    private @Nullable BlockPos lastTargetPos;
    private float speedModifier;
    private @Nullable Vec3 walkStart;
    private long pausedTicks;
    private boolean withdrawing;
    private long nextRepath;
    private double closest;
    private long lastProgress;

    public MoveToPatrolTarget(int minCooldown, int maxCooldown) {
        this(250, 400, minCooldown, maxCooldown);
    }

    public MoveToPatrolTarget(int minDuration, int maxDuration, int minCooldown, int maxCooldown) {
        super(ImmutableMap.of(
                MemoryModuleType.CANT_REACH_WALK_TARGET_SINCE, MemoryStatus.REGISTERED,
                MemoryModuleType.PATH, MemoryStatus.VALUE_ABSENT,
                MemoryModuleType.WALK_TARGET, MemoryStatus.VALUE_PRESENT
        ), minDuration, maxDuration);
        this.minCooldown = minCooldown;
        this.maxCooldown = maxCooldown;
    }

    public static boolean isStandingAt(Entity entity, Vec3 spot) {
        double dx = entity.getX() - spot.x;
        double dz = entity.getZ() - spot.z;
        return dx * dx + dz * dz <= ARRIVAL_RADIUS * ARRIVAL_RADIUS && Math.abs(entity.getY() - spot.y) < ARRIVAL_HEIGHT;
    }

    @Override
    protected boolean checkExtraStartConditions(ServerLevel level, Mob entity) {
        if (isHoldingGround(entity)) return false;
        if (this.retryCooldown > 0) {
            this.retryCooldown--;
            return false;
        }

        Brain<?> brain = entity.getBrain();
        WalkTarget walkTarget = brain.getMemory(MemoryModuleType.WALK_TARGET).get();
        boolean reached = hasReached(entity, walkTarget);
        if (!reached && !canPlan(entity)) return false;
        if (!reached && tryComputePath(entity, walkTarget, level.getGameTime())) {
            this.lastTargetPos = walkTarget.getTarget().currentBlockPosition();
            return true;
        }

        brain.eraseMemory(MemoryModuleType.WALK_TARGET);
        if (reached) brain.eraseMemory(MemoryModuleType.CANT_REACH_WALK_TARGET_SINCE);
        return false;
    }

    @Override
    protected boolean canStillUse(ServerLevel level, Mob entity, long gameTime) {
        if (this.path == null || this.lastTargetPos == null || isHoldingGround(entity)) return false;

        Optional<WalkTarget> walkTarget = entity.getBrain().getMemory(MemoryModuleType.WALK_TARGET);
        if (walkTarget.isEmpty() || isSpectator(walkTarget.get())) return false;
        return (isWithdrawing(entity) || !entity.getNavigation().isDone()) && !hasReached(entity, walkTarget.get());
    }

    private static boolean isHoldingGround(Mob entity) {
        return entity instanceof Hunter hunter && hunter.getSidearm().isActive();
    }

    private static boolean isWithdrawing(Mob entity) {
        return entity instanceof Hunter hunter && hunter.isWithdrawing();
    }

    @Override
    protected void start(ServerLevel level, Mob entity, long gameTime) {
        followPath(entity);
        this.walkStart = entity.position();
        this.pausedTicks = 0L;
        this.withdrawing = isWithdrawing(entity);
        this.nextRepath = gameTime + RETREAT_REPATH_INTERVAL;
        this.closest = Double.MAX_VALUE;
        this.lastProgress = gameTime;
    }

    @Override
    protected boolean timedOut(long gameTime) {
        if (this.withdrawing || gameTime - this.lastProgress < PROGRESS_GRACE) return false;
        return super.timedOut(gameTime - this.pausedTicks);
    }

    @Override
    protected void tick(ServerLevel level, Mob entity, long gameTime) {
        if (entity.getMoveControl() instanceof HunterMoveControl control && control.isLeapInProgress()) {
            this.pausedTicks++;
        }
        this.withdrawing = isWithdrawing(entity);
        Path current = entity.getNavigation().getPath();
        Brain<?> brain = entity.getBrain();
        if (this.path != current && current != null) {
            this.path = current;
            brain.setMemory(MemoryModuleType.PATH, current);
        }
        if (this.lastTargetPos == null) return;

        WalkTarget walkTarget = brain.getMemory(MemoryModuleType.WALK_TARGET).get();
        double distance = entity.position().distanceTo(walkTarget.getTarget().currentPosition());
        if (distance < this.closest - PROGRESS_STEP) {
            this.closest = distance;
            this.lastProgress = gameTime;
        }
        if (!canPlan(entity)) return;
        boolean targetMoved = hasTargetMoved(entity, walkTarget.getTarget().currentBlockPosition(), this.lastTargetPos);
        if (this.withdrawing) {
            boolean ended = entity.getNavigation().isDone() && !hasReached(entity, walkTarget);
            boolean exposed = entity.getNavigation() instanceof HunterPathNavigation navigation && navigation.needsReroute();
            if ((targetMoved || ended || exposed) && gameTime >= this.nextRepath) {
                this.nextRepath = gameTime + RETREAT_REPATH_INTERVAL;
                repath(entity, walkTarget, gameTime);
            }
            return;
        }
        if (current == null) return;
        if (targetMoved && gameTime >= this.nextRepath) {
            this.nextRepath = gameTime + REPATH_INTERVAL;
            repath(entity, walkTarget, gameTime);
        }
    }

    private static boolean hasTargetMoved(Mob entity, BlockPos target, BlockPos planned) {
        double remaining = Math.sqrt(entity.blockPosition().distSqr(planned));
        double threshold = Math.max(REPATH_DISTANCE, remaining * REPATH_DISTANCE_SHARE);
        return target.distSqr(planned) > threshold * threshold;
    }

    private void repath(Mob entity, WalkTarget walkTarget, long gameTime) {
        Path previous = this.path;
        if (tryComputePath(entity, walkTarget, gameTime)) {
            this.lastTargetPos = walkTarget.getTarget().currentBlockPosition();
            this.closest = Double.MAX_VALUE;
            followPath(entity);
        } else if (this.path == null && previous != null && !entity.getNavigation().isDone()) {
            this.path = previous;
        }
    }

    private static boolean canPlan(Mob entity) {
        return !(entity.getNavigation() instanceof HunterPathNavigation navigation) || navigation.canPlanFromHere();
    }

    @Override
    protected void stop(ServerLevel level, Mob entity, long gameTime) {
        Brain<?> brain = entity.getBrain();
        Optional<WalkTarget> walkTarget = brain.getMemory(MemoryModuleType.WALK_TARGET);
        if (walkTarget.isPresent() && !hasReached(entity, walkTarget.get()) && entity.getNavigation().isStuck()) {
            this.retryCooldown = level.getRandom().nextInt(MAX_RETRY_COOLDOWN);
        }

        entity.getNavigation().stop();
        brain.eraseMemory(MemoryModuleType.WALK_TARGET);
        brain.eraseMemory(MemoryModuleType.PATH);
        this.path = null;

        double walked = this.walkStart != null ? entity.position().distanceTo(this.walkStart) : FULL_PAUSE_DISTANCE;
        this.walkStart = null;
        if (this.withdrawing || isWithdrawing(entity)) {
            this.withdrawing = false;
            return;
        }

        RandomSource random = level.getRandom();
        double base = random.nextInt(this.minCooldown, this.maxCooldown + 1);
        double factor = Mth.nextDouble(random, MIN_COOLDOWN_FACTOR, MAX_COOLDOWN_FACTOR);
        double distanceScale = Mth.clamp(walked / FULL_PAUSE_DISTANCE, MIN_DISTANCE_SCALE, 1.0D);
        int cooldown = (int) Math.round(base * factor * distanceScale);

        brain.setMemoryWithExpiry(ModMemoryTypes.PATROL_COOLDOWN.get(), Unit.INSTANCE, cooldown);
    }

    private void followPath(Mob entity) {
        entity.getBrain().setMemory(MemoryModuleType.PATH, this.path);
        entity.getNavigation().moveTo(this.path, this.speedModifier);
    }

    private boolean tryComputePath(Mob entity, WalkTarget walkTarget, long gameTime) {
        BlockPos targetPos = walkTarget.getTarget().currentBlockPosition();
        this.path = entity.getNavigation().createPath(targetPos, 0);
        this.speedModifier = walkTarget.getSpeedModifier();
        Brain<?> brain = entity.getBrain();
        if (hasReached(entity, walkTarget)) {
            brain.eraseMemory(MemoryModuleType.CANT_REACH_WALK_TARGET_SINCE);
            return false;
        }

        if (this.path != null && this.path.canReach() || isWithdrawing(entity)) {
            brain.eraseMemory(MemoryModuleType.CANT_REACH_WALK_TARGET_SINCE);
            if (this.path != null && isWithdrawing(entity)) return true;
        } else if (!brain.hasMemoryValue(MemoryModuleType.CANT_REACH_WALK_TARGET_SINCE)) {
            brain.setMemory(MemoryModuleType.CANT_REACH_WALK_TARGET_SINCE, gameTime);
        }
        if ((this.path == null || !this.path.canReach()) && abandonsUnreachableChase(entity, walkTarget)) {
            this.path = null;
            return false;
        }
        if (this.path != null) return true;
        if (entity.getNavigation() instanceof HunterPathNavigation navigation && navigation.wasLastSearchSkipped()) return false;

        if (!(entity instanceof PathfinderMob pathfinder)) return false;
        Vec3 partialStep = DefaultRandomPos.getPosTowards(pathfinder, 10, 7, Vec3.atBottomCenterOf(targetPos), (float) (Math.PI / 2.0D));
        if (partialStep == null) return false;
        this.path = entity.getNavigation().createPath(partialStep.x, partialStep.y, partialStep.z, 0);
        return this.path != null;
    }

    private static boolean abandonsUnreachableChase(Mob entity, WalkTarget walkTarget) {
        if (!(entity instanceof Hunter hunter) || !(walkTarget.getTarget() instanceof EntityTracker tracker)) return false;
        Brain<Hunter> brain = hunter.getBrain();
        LivingEntity target = brain.getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null);
        if (target == null || tracker.getEntity() != target || HunterThreats.canShootFromHere(hunter, target) || hunter.canReach(target)) return false;
        brain.eraseMemory(MemoryModuleType.ATTACK_TARGET);
        brain.eraseMemory(MemoryModuleType.WALK_TARGET);
        brain.eraseMemory(MemoryModuleType.CANT_REACH_WALK_TARGET_SINCE);
        return true;
    }

    private static boolean hasReached(Mob entity, WalkTarget walkTarget) {
        BlockPos targetPos = walkTarget.getTarget().currentBlockPosition();
        if (walkTarget.getCloseEnoughDist() == 0 && walkTarget.getTarget() instanceof BlockPosTracker) {
            return isStandingAt(entity, Vec3.atBottomCenterOf(targetPos));
        }
        return targetPos.distManhattan(entity.blockPosition()) <= walkTarget.getCloseEnoughDist();
    }

    private static boolean isSpectator(WalkTarget walkTarget) {
        return walkTarget.getTarget() instanceof EntityTracker tracker && tracker.getEntity().isSpectator();
    }
}
