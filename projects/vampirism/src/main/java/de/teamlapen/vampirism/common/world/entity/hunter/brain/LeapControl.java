package de.teamlapen.vampirism.common.world.entity.hunter.brain;

import de.teamlapen.vampirism.common.world.entity.hunter.trace.HunterTrace;
import de.teamlapen.vampirism.common.core.ModMemoryTypes;
import de.teamlapen.vampirism.common.world.entity.ai.navigation.BlockProfiles;
import de.teamlapen.vampirism.common.world.entity.ai.navigation.HunterNodeEvaluator;
import de.teamlapen.vampirism.common.world.entity.ai.navigation.HunterPathNavigation;
import de.teamlapen.vampirism.common.world.entity.ai.navigation.LeapAssessment;
import de.teamlapen.vampirism.common.world.entity.ai.navigation.LeapDanger;
import de.teamlapen.vampirism.common.world.entity.ai.navigation.LeapPhysics;
import de.teamlapen.vampirism.common.world.entity.ai.navigation.LeapSimulator;
import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import de.teamlapen.vampirism.common.world.entity.hunter.HunterCrouch;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.HunterSquad;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.WithdrawOrder;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.pathfinder.PathfindingContext;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class LeapControl {

    private static final double ALIGNMENT = 0.15D;
    private static final double EDGE_TOLERANCE = 0.05D;
    private static final double OVERSHOOT_TOLERANCE = 0.3D;
    private static final double CRASH_HEIGHT_MARGIN = 0.1D;
    private static final double LATE_TAKEOFF = 0.1D;
    private static final double RUN_THROUGH = 0.15D;
    private static final double GROUND_ACCELERATION = 0.21600002D;
    private static final double AIR_DRAG = 0.91D;
    private static final double SLOW_APPROACH_DISTANCE = 2.0D;
    private static final double APPROACH_GAIT = 0.4D;
    private static final int MIN_AIR_TICKS = 3;
    private static final double MIN_DISTANCE = 0.5D;
    private static final double CLIMBING_STEP = 0.15D;
    private static final double LANDING_HEIGHT_TOLERANCE = 0.5D;
    private static final double UNEVEN_LANDING_TOLERANCE = 0.55D;
    private static final double MIN_STEER_DISTANCE = 1.0E-4D;
    private static final float FACING_TURN = 30.0F;
    private static final int RUSH_TICKS = 400;
    private static final int ABANDON_TICKS = 800;
    private static final int APPROACH_STALL_TICKS = 40;
    private static final double APPROACH_STALL_DISTANCE = 0.15D;

    private static final double URGENT = 0.7D;
    private static final double ALERT = 0.3D;
    private static final double PURSUIT_DISTANCE = 15.0D;
    private static final double MOVING_LEAP_SPEED = 0.2D;
    private static final double MOVING_LEAP_ALIGNMENT = Math.cos(Math.toRadians(20.0D));

    private static final double BASE_PREPARATION = 6.0D;
    private static final double DIFFICULTY_PREPARATION = 30.0D;
    private static final double PRACTICE_PREPARATION = 0.6D;
    private static final int MIN_PREPARATION = 2;
    private static final int MAX_PREPARATION = 100;
    private static final double MIN_PREPARATION_JITTER = 0.8D;
    private static final double MAX_PREPARATION_JITTER = 1.2D;
    private static final int LONG_PREPARATION = 30;
    private static final int MIN_GAZE_TICKS = 15;
    private static final int MAX_GAZE_TICKS = 25;

    private static final double BASE_RUN_UP = 1.5D;
    private static final double DIFFICULTY_RUN_UP = 1.5D;
    private static final double RUN_UP_MARGIN = 0.3D;
    private static final double MIN_RUN_UP = 1.2D;
    private static final double ROOM_STEP = 0.3D;
    private static final double NO_RETURN_DISTANCE = 0.6D;
    private static final double BRAKING_MARGIN = 0.15D;
    private static final double MAX_ROOM = 3.3D;
    private static final double RUN_UP_SPEED_SHARE = 0.95D;
    private static final double BACK_OFF_GAIT = 0.4D;
    private static final double URGENT_BACK_OFF_GAIT = 1.0D;
    private static final double CROUCHED_BACK_OFF_GAIT = 0.3D;
    private static final double POSITION_TOLERANCE = 0.15D;
    private static final int MAX_REALIGNS = 2;
    private static final int MIN_GATHER = 6;
    private static final int MAX_GATHER = 12;
    private static final int MAX_URGENT_GATHER = 4;
    private static final int CROUCHED_GATHER_BONUS = 4;

    private static final double DANGEROUS_REFUSAL = 0.08D;
    private static final double RISKY_REFUSAL = 0.25D;
    private static final int HEAD_SHAKE_TICKS = 5;
    private static final int HEAD_SHAKES = 4;
    private static final double HEAD_SHAKE_ANGLE = Math.toRadians(20.0D);
    private static final double HEAD_SHAKE_DISTANCE = 4.0D;
    private static final double REFUSAL_STEP_BACK = 1.0D;
    private static final double MIN_REFUSAL_STEP_BACK = 0.5D;

    private static final double QUEUE_DISTANCE = 2.0D;
    private static final double QUEUE_RUN_UP_GAP = 1.0D;
    private static final int MAX_QUEUE_TICKS = 80;
    private static final double LANDING_CLEARANCE = 1.5D;
    private static final double LANDING_CLEARANCE_HEIGHT = 2.0D;
    private static final double LEADER_RANGE = 24.0D;
    private static final double QUEUE_GAIT = 1.0D;
    private static final long QUEUE_MEMORY = 40L;
    private static final double LOW_TAKEOFF = 0.6D;

    private static final double SOFT_LANDING_DIFFICULTY = 0.4D;
    private static final double LOWER_LANDING = 0.5D;
    private static final int MIN_LANDING_CROUCH = 4;
    private static final int MAX_LANDING_CROUCH = 8;
    private static final int LANDING_SLOW_TICKS = 10;
    private static final double LANDING_SLOW_FACTOR = 0.7D;
    private static final int LOOK_BACK_TICKS = 20;

    private static final double PRACTICE_GAIN = 0.3D;
    private static final double PRACTICE_DECAY_PER_TICK = 0.001D;
    private static final long OWN_LEAP_MEMORY = 6000L;
    private static final double OWN_LEAP_PRACTICE = 0.8D;
    private static final long SEEN_LEAP_MEMORY = 600L;
    private static final double SEEN_LEAP_PRACTICE = 0.5D;
    private static final double OBSERVER_RANGE = 16.0D;

    private static final double FAILURE_CAUTION = 1.5D;
    private static final long FAILURE_CAUTION_TICKS = 2400L;
    private static final double WOUNDED_CAUTION = 1.2D;
    private static final float WOUNDED_HEALTH = 0.5F;

    private final Hunter hunter;
    private final HunterMoveControl control;
    private final Map<Leap, Long> ownLeaps = new HashMap<>();
    private final Map<Leap, Long> seenLeaps = new HashMap<>();
    private @Nullable Leap requested;
    private @Nullable Execution execution;
    private @Nullable Flight flight;
    private @Nullable Leap queuedLeap;
    private int queuedTicks;
    private long queuedAt;
    private double practice;
    private long practiceTime;
    private long cautiousUntil;
    private long slowUntil;
    private long lookBackUntil;
    private @Nullable Vec3 lookBackPoint;

    public LeapControl(Hunter hunter, HunterMoveControl control) {
        this.hunter = hunter;
        this.control = control;
    }

    public void request(BlockPos from, BlockPos to) {
        this.requested = new Leap(from, to);
    }

    public boolean isAirborne() {
        return this.flight != null;
    }

    public boolean isInProgress() {
        return this.execution != null || this.flight != null;
    }

    public boolean isInProgress(BlockPos from, BlockPos to) {
        Leap current = getCurrentLeap();
        return current != null && current.from().equals(from) && current.to().equals(to);
    }

    public @Nullable Leap getCurrentLeap() {
        if (this.flight != null) return this.flight.leap;
        return this.execution != null ? this.execution.leap : null;
    }

    public double getGaitFactor() {
        return gameTime() < this.slowUntil ? LANDING_SLOW_FACTOR : 1.0D;
    }

    public void observe(Leap leap, long gameTime) {
        remember(this.seenLeaps, leap, gameTime, SEEN_LEAP_MEMORY);
    }

    public List<String> describe() {
        if (this.flight != null) return List.of("Leap: airborne, " + lowerCase(this.flight.stride.mode()) + " | " + describe(this.flight.assessment, this.flight.plan));
        Execution execution = this.execution;
        if (execution == null) return List.of();
        long remaining = Math.max(0L, execution.phaseEnd - gameTime());
        String timer = switch (execution.phase) {
            case PREPARE, GATHER, REFUSE -> " " + remaining + "t";
            case QUEUE -> " " + (MAX_QUEUE_TICKS - execution.queuedTicks) + "t";
            default -> "";
        };
        String header = "Leap: " + lowerCase(execution.style) + ", " + lowerCase(execution.phase) + timer + (execution.committed ? ", committed" : "");
        String details = String.format(Locale.ROOT, "%s | p %.2f c %.2f u %.2f", describe(execution.assessment, execution.plan), execution.practice, execution.caution, execution.urgency);
        return List.of(header, details);
    }

    public List<Vec3> describeRunUp() {
        Execution execution = this.execution;
        if (execution == null || !execution.style.hasRunUp() || execution.runUp <= 0.0D) return List.of();
        Geometry geometry = execution.geometry;
        return List.of(geometry.pointAt(geometry.edge - execution.runUp), geometry.pointAt(geometry.edge - execution.noReturn), geometry.takeoffPoint());
    }

    public boolean tick() {
        long now = gameTime();
        if (this.flight != null) {
            tickFlight(this.flight, now);
            return true;
        }
        Leap request = this.requested;
        this.requested = null;
        Execution execution = this.execution;
        if (execution != null && execution.committed && this.hunter.onGround()) {
            runUp(execution, now);
            return true;
        }
        if (request == null || !canTakeOff(request)) {
            cancel();
            tickAftermath(now);
            return false;
        }
        if (execution == null || !execution.leap.equals(request)) {
            cancel();
            execution = begin(request, now);
            if (execution == null) {
                abandon(request);
                return true;
            }
            this.execution = execution;
        }
        tickExecution(execution, now);
        return true;
    }

    private boolean canTakeOff(Leap leap) {
        return this.hunter.onGround() || (this.hunter.onClimbable() && LeapSimulator.isLadder(this.hunter.level(), leap.from()));
    }

    private @Nullable Execution begin(Leap leap, long now) {
        Level level = this.hunter.level();
        LeapSimulator.Jumper jumper = LeapSimulator.Jumper.of(this.hunter);
        Geometry geometry = Geometry.of(level, leap, jumper);
        if (geometry == null) return null;
        LeapSimulator.RunUpGround ground = scanGround(geometry, MAX_ROOM);
        LeapSimulator.Plan plan = LeapSimulator.plan(level, leap.from(), leap.to(), jumper, () -> runUpSpeed(ground, jumper.runSpeed()));
        if (plan == null) return null;
        LeapAssessment assessment = LeapAssessment.assess(level, leap.from(), leap.to(), plan, jumper.halfWidth(), this.hunter.getHealth(), null);
        Execution execution = new Execution(leap, geometry, plan, ground, assessment, now);
        execution.noReturn = noReturnDistance(ground, jumper.runSpeed());
        execution.urgency = calculateUrgency();
        if (leap.equals(this.queuedLeap) && now - this.queuedAt <= QUEUE_MEMORY) execution.queuedTicks = this.queuedTicks;
        execution.enter(Phase.APPROACH, now, now);
        return execution;
    }

    private boolean revalidate(Execution execution) {
        Level level = this.hunter.level();
        LeapSimulator.Jumper jumper = LeapSimulator.Jumper.of(this.hunter);
        LeapSimulator.RunUpGround ground = scanGround(execution.geometry, MAX_ROOM);
        LeapSimulator.Plan plan = LeapSimulator.plan(level, execution.leap.from(), execution.leap.to(), jumper, () -> runUpSpeed(ground, jumper.runSpeed()));
        if (plan == null) {
            abandon(execution.leap);
            return false;
        }
        execution.plan = plan;
        execution.ground = ground;
        execution.noReturn = noReturnDistance(ground, jumper.runSpeed());
        return true;
    }

    private static double runUpSpeed(LeapSimulator.RunUpGround ground, double runSpeed) {
        if (ground.room() < HunterNodeEvaluator.RUN_UP_ROOM) return 0.0D;
        return ground.speedAfter(0.0D, runSpeed, Math.min(HunterNodeEvaluator.MAX_RUN_UP, ground.room() - HunterNodeEvaluator.RUN_UP_MARGIN));
    }

    private static double noReturnDistance(LeapSimulator.RunUpGround ground, double runSpeed) {
        return Math.max(NO_RETURN_DISTANCE, ground.brakingDistance(ground.topSpeed(runSpeed)) + BRAKING_MARGIN);
    }

    private void abandon(Leap leap) {
        cancel();
        this.control.hold();
        if (this.hunter.getNavigation() instanceof HunterPathNavigation navigation) {
            navigation.rememberAbortedLeap(leap.from(), leap.to());
            navigation.stop();
        }
    }

    private void tickExecution(Execution execution, long now) {
        if (now - execution.startTick > ABANDON_TICKS) {
            cancel();
            if (this.hunter.getNavigation() instanceof HunterPathNavigation navigation) navigation.stop();
            return;
        }
        if (now - execution.startTick > RUSH_TICKS && !execution.rushed) {
            rush(execution, now);
        }
        double urgency = calculateUrgency();
        if (urgency > execution.urgency) {
            raiseUrgency(execution, urgency, now);
        }

        switch (execution.phase) {
            case APPROACH -> approach(execution, now);
            case QUEUE -> queue(execution, now);
            case PREPARE -> prepare(execution, now);
            case REFUSE -> refuse(execution, now);
            case STEP_BACK -> stepBack(execution, now);
            case BACK_OFF -> backOff(execution, now);
            case GATHER -> gather(execution, now);
            case RUN_UP -> runUp(execution, now);
        }
    }

    private void rush(Execution execution, long now) {
        execution.rushed = true;
        releaseCrouches();
        if (execution.phase != Phase.RUN_UP) execution.enter(Phase.APPROACH, now, now);
    }

    private void raiseUrgency(Execution execution, double urgency, long now) {
        execution.urgency = urgency;
        if (execution.phase == Phase.PREPARE) {
            long remaining = Math.max(0L, execution.phaseEnd - now);
            execution.phaseEnd = now + Math.round(remaining * (1.0D - urgency));
        } else if ((execution.phase == Phase.BACK_OFF || execution.phase == Phase.GATHER) && urgency >= URGENT) {
            startRunUp(execution, now);
        }
    }

    private void approach(Execution execution, long now) {
        Geometry geometry = execution.geometry;
        if (geometry.climbing) {
            launch(execution, false);
            return;
        }
        if (!execution.rushed && execution.queuedTicks < MAX_QUEUE_TICKS && shouldQueue(execution)) {
            enterQueue(execution, now);
            return;
        }
        if (isStalled(execution, now)) {
            HunterTrace trace = HunterTrace.of(this.hunter);
            if (trace != null) trace.note("LEAP", "abandoned: no progress toward the takeoff for " + APPROACH_STALL_TICKS + "t");
            abandon(execution.leap);
            return;
        }
        if (isBelowTakeoff(geometry)) {
            this.control.climbTowards(geometry.start, this.control.getSpeedModifier());
            return;
        }
        double along = geometry.along(this.hunter);
        double side = geometry.side(this.hunter);
        Vec3 velocity = this.hunter.getDeltaMovement();
        double speed = velocity.horizontalDistance();
        if (execution.urgency >= URGENT && isRunningAlong(geometry, velocity, speed, side) && hasRunUpSpeed(execution, speed, along)) {
            if (!execution.committed && along >= geometry.edge - execution.noReturn) {
                if (!revalidate(execution)) return;
                execution.committed = true;
            }
            if (along + nextStep(speed) >= geometry.edge + geometry.overhang * LATE_TAKEOFF) {
                launch(execution, true);
                return;
            }
            this.control.walkTowards(geometry.runThroughPoint(), this.control.getSpeedModifier());
            return;
        }
        if (geometry.edge - along <= EDGE_TOLERANCE + coastDistance(speed) && along - geometry.edge <= OVERSHOOT_TOLERANCE && Math.abs(side) <= ALIGNMENT) {
            this.control.hold();
            enterPrepare(execution, now);
            return;
        }
        double modifier = this.control.getSpeedModifier();
        if (horizontalDistanceTo(geometry.takeoffPoint()) < SLOW_APPROACH_DISTANCE) {
            modifier = Math.min(modifier, this.hunter.calculateSpeedModifier(APPROACH_GAIT));
        }
        this.control.walkTowards(geometry.takeoffPoint(), modifier);
    }

    private boolean isStalled(Execution execution, long now) {
        Vec3 position = this.hunter.position();
        if (execution.stallAnchor == null || position.distanceToSqr(execution.stallAnchor) > APPROACH_STALL_DISTANCE * APPROACH_STALL_DISTANCE) {
            execution.stallAnchor = position;
            execution.stallSince = now;
            return false;
        }
        return now - execution.stallSince > APPROACH_STALL_TICKS;
    }

    private boolean isBelowTakeoff(Geometry geometry) {
        return geometry.start.y - this.hunter.getY() > LOW_TAKEOFF;
    }

    private double nextStep(double speed) {
        if (!this.hunter.onGround()) return speed;
        float friction = groundFriction();
        double input = Math.min(1.0D, Math.abs(this.hunter.zza));
        return speed + input * this.hunter.getSpeed() * (GROUND_ACCELERATION / (friction * friction * friction));
    }

    private double coastDistance(double speed) {
        double drag = groundFriction() * AIR_DRAG;
        return speed / (1.0D - drag);
    }

    private float groundFriction() {
        BlockPos below = this.hunter.getBlockPosBelowThatAffectsMyMovement();
        return this.hunter.level().getBlockState(below).getFriction(this.hunter.level(), below, this.hunter);
    }

    private boolean isRunningAlong(Geometry geometry, Vec3 velocity, double speed, double side) {
        if (speed < MOVING_LEAP_SPEED || Math.abs(side) > ALIGNMENT) return false;
        return (velocity.x * geometry.dirX + velocity.z * geometry.dirZ) / speed >= MOVING_LEAP_ALIGNMENT;
    }

    private boolean hasRunUpSpeed(Execution execution, double speed, double along) {
        if (!execution.plan.requiresRunUp()) return true;
        double remaining = Math.max(0.0D, execution.geometry.edge - along);
        double stride = execution.ground.retention() > 0.0D ? speed / execution.ground.retention() : speed;
        double takeoffSpeed = execution.ground.speedAfter(stride, this.hunter.calculateRunVelocity(), remaining);
        return takeoffSpeed >= RUN_UP_SPEED_SHARE * execution.plan.requiredRunSpeed();
    }

    private void enterQueue(Execution execution, long now) {
        Geometry geometry = execution.geometry;
        double distance = Math.max(QUEUE_DISTANCE, findOccupantRunUp(execution.leap.from()) + QUEUE_RUN_UP_GAP);
        double room = scanGround(geometry, distance).room();
        execution.queueSpot = room >= distance ? geometry.pointAt(geometry.edge - distance) : null;
        execution.enter(Phase.QUEUE, now, now);
        queue(execution, now);
    }

    private void queue(Execution execution, long now) {
        execution.queuedTicks++;
        this.queuedLeap = execution.leap;
        this.queuedTicks = execution.queuedTicks;
        this.queuedAt = now;
        if (execution.queuedTicks >= MAX_QUEUE_TICKS || !shouldQueue(execution)) {
            this.control.hold();
            execution.enter(Phase.APPROACH, now, now);
            return;
        }
        Vec3 spot = execution.queueSpot;
        if (spot != null && horizontalDistanceTo(spot) > POSITION_TOLERANCE) {
            this.control.walkTowards(spot, this.hunter.calculateSpeedModifier(QUEUE_GAIT));
            return;
        }
        this.control.hold();
        face(execution.geometry);
        lookAt(execution.geometry.end);
    }

    private boolean shouldQueue(Execution execution) {
        HunterSquad squad = this.hunter.getSquad();
        if (squad == null) return false;
        Vec3 landing = execution.geometry.end;
        for (Hunter member : squad.members()) {
            if (member == this.hunter || !member.isAlive()) continue;
            if (member.getMoveControl() instanceof HunterMoveControl other && other.getLeaps().occupies(execution.leap.from())) return true;
            double dx = member.getX() - landing.x;
            double dz = member.getZ() - landing.z;
            if (dx * dx + dz * dz < LANDING_CLEARANCE * LANDING_CLEARANCE && Math.abs(member.getY() - landing.y) < LANDING_CLEARANCE_HEIGHT) return true;
        }
        Hunter leader = squad.leader();
        return this.hunter.isRelaxed() && leader != null && leader != this.hunter && leader.distanceTo(this.hunter) < LEADER_RANGE && isAhead(leader, execution.geometry) && isHeadingFor(leader, execution.leap) && hasQueueRoom(execution.geometry);
    }

    private boolean hasQueueRoom(Geometry geometry) {
        return scanGround(geometry, QUEUE_DISTANCE).room() >= QUEUE_DISTANCE;
    }

    private boolean isAhead(Hunter leader, Geometry geometry) {
        return leader.position().distanceToSqr(geometry.start) < this.hunter.position().distanceToSqr(geometry.start);
    }

    private boolean occupies(BlockPos takeoff) {
        if (this.flight != null) return this.flight.leap.from().equals(takeoff);
        Execution execution = this.execution;
        return execution != null && execution.leap.from().equals(takeoff) && execution.phase != Phase.APPROACH && execution.phase != Phase.QUEUE;
    }

    private double findOccupantRunUp(BlockPos takeoff) {
        HunterSquad squad = this.hunter.getSquad();
        if (squad == null) return 0.0D;
        double runUp = 0.0D;
        for (Hunter member : squad.members()) {
            if (member == this.hunter || !(member.getMoveControl() instanceof HunterMoveControl other)) continue;
            Execution execution = other.getLeaps().execution;
            if (execution != null && execution.leap.from().equals(takeoff) && execution.style.hasRunUp()) {
                runUp = Math.max(runUp, execution.runUp);
            }
        }
        return runUp;
    }

    private static boolean isHeadingFor(Hunter leader, Leap leap) {
        if (leader.getMoveControl() instanceof HunterMoveControl control && control.getLeaps().isInProgress(leap.from(), leap.to())) return true;
        Path path = leader.getNavigation().getPath();
        if (path == null || path.isDone()) return false;
        for (int i = Math.max(1, path.getNextNodeIndex()); i < path.getNodeCount(); i++) {
            if (path.getNode(i - 1).asBlockPos().equals(leap.from()) && path.getNode(i).asBlockPos().equals(leap.to())) return true;
        }
        return false;
    }

    private void enterPrepare(Execution execution, long now) {
        if (!revalidate(execution)) return;
        RandomSource random = this.hunter.getRandom();
        execution.urgency = calculateUrgency();
        execution.practice = calculatePractice(execution.leap, now);
        execution.caution = calculateCaution(now);
        execution.room = execution.ground.room();
        execution.runUp = Math.min(BASE_RUN_UP + DIFFICULTY_RUN_UP * execution.assessment.difficulty(), execution.room - RUN_UP_MARGIN);
        boolean canRunUp = execution.runUp >= MIN_RUN_UP;
        boolean canStand = !execution.plan.requiresRunUp();
        if (!canStand && !canRunUp) {
            abandon(execution.leap);
            return;
        }
        if (execution.rushed) {
            execution.style = canStand ? LeapStyle.STANDING : LeapStyle.RUN_UP;
        } else {
            execution.style = LeapStyle.choose(execution.assessment, execution.practice, execution.caution, execution.urgency, canRunUp, canStand, random);
        }
        execution.preparation = execution.rushed ? MIN_PREPARATION : calculatePreparation(execution, random);
        execution.enter(Phase.PREPARE, now, now + execution.preparation);
        execution.gazeAtBottom = execution.assessment.bottom() != null;
        execution.nextGaze = now + (execution.preparation > LONG_PREPARATION ? Mth.nextInt(random, MIN_GAZE_TICKS, MAX_GAZE_TICKS) : execution.preparation / 2);
        if (execution.assessment.danger().ordinal() >= LeapDanger.RISKY.ordinal()) {
            this.hunter.requestCrouch(HunterCrouch.Reason.LEAP_PEEK, execution.preparation / 2);
        }
    }

    private int calculatePreparation(Execution execution, RandomSource random) {
        LeapAssessment assessment = execution.assessment;
        double base = BASE_PREPARATION + DIFFICULTY_PREPARATION * assessment.difficulty() + LeapStyle.preparationBonus(assessment.danger());
        double ticks = base * execution.caution * (1.0D - PRACTICE_PREPARATION * execution.practice) * (1.0D - execution.urgency) * Mth.nextDouble(random, MIN_PREPARATION_JITTER, MAX_PREPARATION_JITTER);
        return Mth.clamp((int) Math.round(ticks), MIN_PREPARATION, MAX_PREPARATION);
    }

    private void prepare(Execution execution, long now) {
        this.control.hold();
        face(execution.geometry);
        BlockPos bottom = execution.assessment.bottom();
        if (now >= execution.nextGaze) {
            execution.gazeAtBottom = !execution.gazeAtBottom && bottom != null;
            execution.nextGaze = execution.preparation > LONG_PREPARATION ? now + Mth.nextInt(this.hunter.getRandom(), MIN_GAZE_TICKS, MAX_GAZE_TICKS) : Long.MAX_VALUE;
        }
        lookAt(execution.gazeAtBottom && bottom != null ? Vec3.atBottomCenterOf(bottom) : execution.geometry.end);
        if (now < execution.phaseEnd) return;

        this.hunter.releaseCrouch(HunterCrouch.Reason.LEAP_PEEK);
        if (shouldRefuse(execution)) {
            execution.enter(Phase.REFUSE, now, now + HEAD_SHAKES * HEAD_SHAKE_TICKS);
            return;
        }
        if (!execution.style.hasRunUp()) {
            if (revalidate(execution)) launch(execution, false);
            return;
        }
        if (execution.style.isCrouched()) {
            this.hunter.requestCrouch(HunterCrouch.Reason.LEAP_BACK_OFF, RUSH_TICKS);
        }
        execution.enter(Phase.BACK_OFF, now, now);
    }

    private boolean shouldRefuse(Execution execution) {
        if (!this.hunter.isRelaxed()) return false;
        double reluctance = execution.caution * (1.0D - execution.practice);
        double chance = switch (execution.assessment.danger()) {
            case SAFE -> 0.0D;
            case DANGEROUS -> DANGEROUS_REFUSAL * reluctance;
            case RISKY -> RISKY_REFUSAL * reluctance;
            case LETHAL -> 1.0D;
        };
        return this.hunter.getRandom().nextDouble() < chance;
    }

    private void refuse(Execution execution, long now) {
        this.control.hold();
        Geometry geometry = execution.geometry;
        face(geometry);
        int shake = (int) ((now - execution.phaseStart) / HEAD_SHAKE_TICKS);
        double angle = shake % 2 == 0 ? HEAD_SHAKE_ANGLE : -HEAD_SHAKE_ANGLE;
        double cos = Math.cos(angle);
        double sin = Math.sin(angle);
        Vec3 eye = this.hunter.getEyePosition();
        double lookX = geometry.dirX * cos - geometry.dirZ * sin;
        double lookZ = geometry.dirX * sin + geometry.dirZ * cos;
        lookAt(eye.add(lookX * HEAD_SHAKE_DISTANCE, 0.0D, lookZ * HEAD_SHAKE_DISTANCE));
        if (now < execution.phaseEnd) return;

        double stepBack = Math.min(REFUSAL_STEP_BACK, execution.room - RUN_UP_MARGIN);
        if (stepBack >= MIN_REFUSAL_STEP_BACK) {
            execution.runUp = stepBack;
            execution.enter(Phase.STEP_BACK, now, now);
        } else {
            finishRefusal(execution);
        }
    }

    private void stepBack(Execution execution, long now) {
        Geometry geometry = execution.geometry;
        double target = geometry.edge - execution.runUp;
        if (geometry.along(this.hunter) <= target + POSITION_TOLERANCE || !walkBackwards(geometry, target, BACK_OFF_GAIT)) {
            finishRefusal(execution);
        }
    }

    private void finishRefusal(Execution execution) {
        this.control.hold();
        this.execution = null;
        if (this.hunter.getNavigation() instanceof HunterPathNavigation navigation) {
            navigation.rememberRefusedLeap(execution.leap.from(), execution.leap.to());
            navigation.stop();
        }
    }

    private void backOff(Execution execution, long now) {
        Geometry geometry = execution.geometry;
        double target = geometry.edge - execution.runUp;
        if (geometry.along(this.hunter) <= target + POSITION_TOLERANCE) {
            startGather(execution, now);
            return;
        }
        double gait = execution.style.isCrouched() ? CROUCHED_BACK_OFF_GAIT : execution.urgency >= URGENT ? URGENT_BACK_OFF_GAIT : BACK_OFF_GAIT;
        if (!walkBackwards(geometry, target, gait)) {
            startGather(execution, now);
        }
    }

    private boolean walkBackwards(Geometry geometry, double targetAlong, double gait) {
        face(geometry);
        lookAt(geometry.end);
        moveFacingAway(geometry.pointAt(targetAlong), gait);
        if (this.control.isSafeAhead()) return true;
        this.control.hold();
        return false;
    }

    private void startGather(Execution execution, long now) {
        this.control.hold();
        this.hunter.releaseCrouch(HunterCrouch.Reason.LEAP_BACK_OFF);
        RandomSource random = this.hunter.getRandom();
        int ticks = execution.urgency >= URGENT ? Mth.nextInt(random, 0, MAX_URGENT_GATHER) : Mth.nextInt(random, MIN_GATHER, MAX_GATHER);
        if (execution.style.isCrouched()) ticks += CROUCHED_GATHER_BONUS;
        execution.enter(Phase.GATHER, now, now + ticks);
    }

    private void gather(Execution execution, long now) {
        this.control.hold();
        face(execution.geometry);
        lookAt(execution.geometry.end);
        if (now >= execution.phaseEnd) startRunUp(execution, now);
    }

    private void startRunUp(Execution execution, long now) {
        this.hunter.releaseCrouch(HunterCrouch.Reason.LEAP_BACK_OFF);
        execution.enter(Phase.RUN_UP, now, now);
    }

    private void runUp(Execution execution, long now) {
        Geometry geometry = execution.geometry;
        double along = geometry.along(this.hunter);
        double speed = this.hunter.getDeltaMovement().horizontalDistance();
        if (!execution.committed && along >= geometry.edge - execution.noReturn) {
            if (!revalidate(execution)) return;
            if (!hasRunUpSpeed(execution, speed, along)) {
                abandon(execution.leap);
                return;
            }
            execution.committed = true;
        }
        if (along + nextStep(speed) >= geometry.edge + geometry.overhang * LATE_TAKEOFF) {
            launch(execution, true);
            return;
        }
        lookAt(geometry.end);
        this.control.walkTowards(geometry.runThroughPoint(), this.hunter.calculateSpeedModifier(Hunter.RUN_SPEED));
    }

    private void launch(Execution execution, boolean running) {
        Vec3 end = execution.geometry.end;
        double dx = end.x - this.hunter.getX();
        double dz = end.z - this.hunter.getZ();
        double flat = Math.sqrt(dx * dx + dz * dz);
        if (flat < MIN_DISTANCE) {
            cancel();
            return;
        }
        Level level = this.hunter.level();
        LeapSimulator.Plan plan = execution.plan;
        double have = this.hunter.getDeltaMovement().horizontalDistance();
        double takeoffSpeed = plan.requiresRunUp() ? Math.max(have, plan.requiredRunSpeed()) : have;
        Leap leap = execution.leap;
        LeapSimulator.Plan actual = LeapSimulator.planFrom(level, leap.from(), this.hunter.position(), leap.to(), LeapSimulator.Jumper.of(this.hunter), running ? takeoffSpeed : 0.0D);
        if (actual == null && !running) {
            refuseLaunch(execution);
            return;
        }
        LeapSimulator.Stride stride = actual != null ? new LeapSimulator.Stride(actual.mode(), actual.speed(), actual.hold())
                : new LeapSimulator.Stride(plan.mode(), plan.requiresRunUp() ? takeoffSpeed : plan.speed(), plan.hold());

        double dirX = dx / flat;
        double dirZ = dz / flat;
        float yaw = (float) (Mth.atan2(dirZ, dirX) * Mth.RAD_TO_DEG) - 90.0F;
        this.hunter.setYRot(yaw);
        this.hunter.setYBodyRot(yaw);
        this.control.hold();
        releaseCrouches();
        double step = stride.take(flat, climbingCap(dirX, dirZ));
        this.hunter.setDeltaMovement(dirX * step, LeapPhysics.JUMP_VELOCITY, dirZ * step);

        double landingFloor = plan.landing() == LeapSimulator.Landing.GROUND ? BlockProfiles.floorLevel(level, execution.leap.to()) : execution.leap.to().getY();
        this.flight = new Flight(execution.leap, plan, execution.assessment, stride, end, dirX, dirZ, execution.urgency, this.hunter.getY(), landingFloor);
        this.execution = null;
    }

    private void refuseLaunch(Execution execution) {
        HunterTrace trace = HunterTrace.of(this.hunter);
        if (execution.realigns >= MAX_REALIGNS) {
            if (trace != null) trace.note("LEAP", "abandoned: the leap fails from where it stands, even after realigning");
            abandon(execution.leap);
            return;
        }
        execution.realigns++;
        if (trace != null) trace.note("LEAP", String.format(Locale.ROOT, "held back: the leap fails from %.2f %.2f %.2f, realigning", this.hunter.getX(), this.hunter.getY(), this.hunter.getZ()));
        long now = this.hunter.level().getGameTime();
        execution.enter(Phase.APPROACH, now, now);
        this.control.walkTowards(execution.geometry.takeoffPoint(), this.hunter.calculateSpeedModifier(APPROACH_GAIT));
    }

    private double climbingCap(double dirX, double dirZ) {
        return this.hunter.onClimbable() ? CLIMBING_STEP / Math.max(Math.abs(dirX), Math.abs(dirZ)) : Double.MAX_VALUE;
    }

    private void tickFlight(Flight flight, long now) {
        flight.ticks++;
        this.control.hold();
        if (!this.hunter.onGround()) {
            flight.leftGround = true;
        }

        boolean grounded = this.hunter.onGround() && (flight.leftGround || flight.ticks > MIN_AIR_TICKS);
        boolean caught = flight.plan.landing() == LeapSimulator.Landing.LADDER && this.hunter.onClimbable();
        if (grounded || caught || this.hunter.isInLiquid() || flight.ticks > LeapPhysics.MAX_TICKS) {
            finish(flight, now);
            return;
        }
        if (this.hunter.horizontalCollision && this.hunter.getY() >= flight.landingFloor - CRASH_HEIGHT_MARGIN) {
            flight.crashed = true;
        }
        if (flight.crashed) return;

        Vec3 end = flight.end;
        double dx = end.x - this.hunter.getX();
        double dz = end.z - this.hunter.getZ();
        double remaining = Math.sqrt(dx * dx + dz * dz);
        double ahead = dx * flight.dirX + dz * flight.dirZ;
        double step = flight.stride.take(Math.max(0.0D, ahead), climbingCap(flight.dirX, flight.dirZ));
        Vec3 movement = this.hunter.getDeltaMovement();
        if (remaining < MIN_STEER_DISTANCE) {
            this.hunter.setDeltaMovement(0.0D, movement.y, 0.0D);
        } else {
            this.hunter.setDeltaMovement(dx / remaining * step, movement.y, dz / remaining * step);
        }
    }

    private void finish(Flight flight, long now) {
        this.flight = null;
        if (hasLanded(flight)) {
            onLanded(flight, now);
        } else {
            onFailed(flight, now);
        }
    }

    private boolean hasLanded(Flight flight) {
        double reach = 0.5D + this.hunter.getBbWidth() / 2.0D;
        Vec3 end = Vec3.atBottomCenterOf(flight.leap.to());
        if (Math.abs(this.hunter.getX() - end.x) > reach || Math.abs(this.hunter.getZ() - end.z) > reach) return false;
        return switch (flight.plan.landing()) {
            case GROUND -> this.hunter.onGround() && this.hunter.getY() < flight.landingFloor + LANDING_HEIGHT_TOLERANCE && this.hunter.getY() > flight.landingFloor - UNEVEN_LANDING_TOLERANCE;
            case WATER -> this.hunter.isInWater();
            case LADDER -> this.hunter.onClimbable() && Math.abs(this.hunter.getBlockY() - flight.leap.to().getY()) <= 1;
        };
    }

    private void onLanded(Flight flight, long now) {
        this.practice = Math.min(1.0D, currentPractice(now) + PRACTICE_GAIN);
        this.practiceTime = now;
        remember(this.ownLeaps, flight.leap, now, OWN_LEAP_MEMORY);
        notifyObservers(flight.leap, now);

        boolean lower = flight.landingFloor < flight.takeoffFloor - LOWER_LANDING;
        boolean ground = flight.plan.landing() == LeapSimulator.Landing.GROUND;
        if (ground && (flight.assessment.difficulty() >= SOFT_LANDING_DIFFICULTY || lower)) {
            int crouch = 0;
            if (flight.urgency < URGENT) {
                crouch = Mth.nextInt(this.hunter.getRandom(), MIN_LANDING_CROUCH, MAX_LANDING_CROUCH);
                this.hunter.requestCrouch(HunterCrouch.Reason.LANDING, crouch);
            }
            this.slowUntil = now + crouch + LANDING_SLOW_TICKS;
        }
        BlockPos bottom = flight.assessment.bottom();
        if (flight.assessment.danger().ordinal() >= LeapDanger.RISKY.ordinal() && this.hunter.isRelaxed() && bottom != null) {
            this.lookBackUntil = now + LOOK_BACK_TICKS;
            this.lookBackPoint = Vec3.atBottomCenterOf(bottom);
        }
    }

    private void onFailed(Flight flight, long now) {
        Level level = this.hunter.level();
        if (!LeapSimulator.isLadder(level, flight.leap.from()) && BlockProfiles.floorLevel(level, flight.leap.from()) - flight.takeoffFloor > LOW_TAKEOFF) {
            this.hunter.getNavigation().stop();
            return;
        }
        this.cautiousUntil = now + FAILURE_CAUTION_TICKS;
        HunterSquad squad = this.hunter.getSquad();
        List<Hunter> witnesses = squad != null ? squad.members() : List.of(this.hunter);
        for (Hunter member : witnesses) {
            if (member.getNavigation() instanceof HunterPathNavigation navigation) navigation.rememberFailedLeap(flight.leap.from(), flight.leap.to());
        }
        this.hunter.getNavigation().stop();
    }

    private void notifyObservers(Leap leap, long now) {
        Level level = this.hunter.level();
        for (Hunter observer : level.getEntitiesOfClass(Hunter.class, this.hunter.getBoundingBox().inflate(OBSERVER_RANGE), other -> other != this.hunter && other.isAlive())) {
            if (observer.distanceTo(this.hunter) > OBSERVER_RANGE || !observer.hasLineOfSight(this.hunter)) continue;
            if (observer.getMoveControl() instanceof HunterMoveControl other) other.getLeaps().observe(leap, now);
        }
    }

    private void tickAftermath(long now) {
        if (this.lookBackPoint == null) return;
        if (now < this.lookBackUntil) {
            lookAt(this.lookBackPoint);
        } else {
            this.lookBackPoint = null;
        }
    }

    private void cancel() {
        Execution execution = this.execution;
        if (execution == null) return;
        releaseCrouches();
        if (execution.phase == Phase.RUN_UP) this.control.hold();
        this.execution = null;
    }

    private void releaseCrouches() {
        this.hunter.releaseCrouch(HunterCrouch.Reason.LEAP_PEEK);
        this.hunter.releaseCrouch(HunterCrouch.Reason.LEAP_BACK_OFF);
    }

    double calculateUrgency() {
        boolean fleeing = this.hunter.getBrain().getMemory(ModMemoryTypes.SQUAD_WITHDRAW.get()).map(WithdrawOrder::run).orElse(false);
        if (this.hunter.isEvading() || fleeing || HunterThreats.isPursued(this.hunter, PURSUIT_DISTANCE)) return 1.0D;
        if (this.hunter.isRetreating()) return URGENT;
        if (this.hunter.isFighting()) return URGENT;
        HunterSquad squad = this.hunter.getSquad();
        boolean onGuard = squad != null && squad.isOnGuard(gameTime());
        return onGuard || this.hunter.getBrain().hasMemoryValue(ModMemoryTypes.CURE_TARGET.get()) ? ALERT : 0.0D;
    }

    private double calculatePractice(Leap leap, long now) {
        double practice = currentPractice(now);
        Long own = this.ownLeaps.get(leap);
        if (own != null && now - own <= OWN_LEAP_MEMORY) practice = Math.max(practice, OWN_LEAP_PRACTICE);
        Long seen = this.seenLeaps.get(leap);
        if (seen != null && now - seen <= SEEN_LEAP_MEMORY) practice = Math.max(practice, SEEN_LEAP_PRACTICE);
        return practice;
    }

    private double currentPractice(long now) {
        return Math.max(0.0D, this.practice - (now - this.practiceTime) * PRACTICE_DECAY_PER_TICK);
    }

    private double calculateCaution(long now) {
        double caution = this.hunter.getJumpCaution();
        if (now < this.cautiousUntil) caution *= FAILURE_CAUTION;
        if (this.hunter.getHealth() < this.hunter.getMaxHealth() * WOUNDED_HEALTH) caution *= WOUNDED_CAUTION;
        return caution;
    }

    private LeapSimulator.RunUpGround scanGround(Geometry geometry, double maxDistance) {
        PathfindingContext context = new PathfindingContext(this.hunter.level(), this.hunter);
        return LeapSimulator.scanRunUp(context, geometry.takeoff, geometry.line, this.hunter.getBbWidth() / 2.0D, ROOM_STEP, maxDistance);
    }

    private void moveFacingAway(Vec3 target, double gait) {
        this.control.setWait();
        double dx = target.x - this.hunter.getX();
        double dz = target.z - this.hunter.getZ();
        double length = Math.sqrt(dx * dx + dz * dz);
        if (length < 1.0E-4D) {
            this.control.hold();
            return;
        }
        float moveSpeed = (float) (this.hunter.calculateSpeedModifier(gait) * this.hunter.getAttributeValue(Attributes.MOVEMENT_SPEED));
        float yaw = this.hunter.getYRot() * Mth.DEG_TO_RAD;
        double sin = Mth.sin(yaw);
        double cos = Mth.cos(yaw);
        double worldX = dx / length;
        double worldZ = dz / length;
        this.hunter.setSpeed(moveSpeed);
        this.hunter.setZza((float) ((worldZ * cos - worldX * sin) * moveSpeed));
        this.hunter.setXxa((float) ((worldX * cos + worldZ * sin) * moveSpeed));
        if (this.hunter.onGround() && this.hunter.horizontalCollision && target.y - this.hunter.getY() > this.hunter.maxUpStep()) {
            this.hunter.getJumpControl().jump();
        }
    }

    private void face(Geometry geometry) {
        float target = (float) (Mth.atan2(geometry.dirZ, geometry.dirX) * Mth.RAD_TO_DEG) - 90.0F;
        float yaw = Mth.approachDegrees(this.hunter.getYRot(), target, FACING_TURN);
        this.hunter.setYRot(yaw);
        this.hunter.setYBodyRot(yaw);
    }

    private void lookAt(Vec3 point) {
        this.hunter.getLookControl().setLookAt(point.x, point.y, point.z);
    }

    private double horizontalDistanceTo(Vec3 point) {
        double dx = point.x - this.hunter.getX();
        double dz = point.z - this.hunter.getZ();
        return Math.sqrt(dx * dx + dz * dz);
    }

    private long gameTime() {
        return this.hunter.level().getGameTime();
    }

    private static void remember(Map<Leap, Long> memory, Leap leap, long gameTime, long duration) {
        memory.values().removeIf(time -> gameTime - time > duration);
        memory.put(leap, gameTime);
    }

    private String describe(LeapAssessment assessment, LeapSimulator.Plan plan) {
        StringBuilder text = new StringBuilder(String.format(Locale.ROOT, "S %.2f | %s, depth %d", assessment.difficulty(), lowerCase(assessment.danger()), assessment.depth()));
        if (plan.requiresRunUp()) text.append(String.format(Locale.ROOT, " | run-up %.2f+", plan.requiredRunSpeed()));
        if (plan.landing() != LeapSimulator.Landing.GROUND) text.append(" | ").append(lowerCase(plan.landing()));
        if (plan.precise()) text.append(" | precise");
        int damage = plan.landingDamage(LeapSimulator.Jumper.of(this.hunter));
        if (damage > 0) text.append(" | damage ").append(damage);
        return text.toString();
    }

    private static String lowerCase(Enum<?> value) {
        return value.name().toLowerCase(Locale.ROOT);
    }

    public record Leap(BlockPos from, BlockPos to) {
    }

    private record Geometry(BlockPos takeoff, LeapSimulator.Line line, Vec3 start, Vec3 end, double dirX, double dirZ, double edge, double overhang, boolean climbing) {

        private static @Nullable Geometry of(Level level, Leap leap, LeapSimulator.Jumper jumper) {
            LeapSimulator.Line line = LeapSimulator.line(level, leap.from(), leap.to(), jumper);
            if (line == null) return null;
            Vec3 start = new Vec3(line.startX(), BlockProfiles.floorLevel(level, leap.from()), line.startZ());
            Vec3 end = new Vec3(line.endX(), BlockProfiles.floorLevel(level, leap.to()), line.endZ());
            boolean climbing = LeapSimulator.isLadder(level, leap.from());
            boolean centred = Math.abs(line.startX() - leap.from().getX() - 0.5D) < 1.0E-6D && Math.abs(line.startZ() - leap.from().getZ() - 0.5D) < 1.0E-6D;
            double overhang = centred && line.edge() >= LeapPhysics.takeoffEdge(jumper.halfWidth(), line.dirX(), line.dirZ()) - 1.0E-6D ? 1.0D : 0.0D;
            return new Geometry(leap.from(), line, start, end, line.dirX(), line.dirZ(), line.edge(), overhang, climbing);
        }

        private double along(Hunter hunter) {
            return (hunter.getX() - this.start.x) * this.dirX + (hunter.getZ() - this.start.z) * this.dirZ;
        }

        private double side(Hunter hunter) {
            return (hunter.getZ() - this.start.z) * this.dirX - (hunter.getX() - this.start.x) * this.dirZ;
        }

        private Vec3 pointAt(double along) {
            return new Vec3(this.start.x + this.dirX * along, this.start.y, this.start.z + this.dirZ * along);
        }

        private Vec3 takeoffPoint() {
            return pointAt(this.edge);
        }

        private Vec3 runThroughPoint() {
            return pointAt(this.edge + this.overhang * RUN_THROUGH);
        }
    }

    private enum Phase {
        APPROACH, QUEUE, PREPARE, REFUSE, STEP_BACK, BACK_OFF, GATHER, RUN_UP
    }

    private static final class Execution {
        private final Leap leap;
        private final Geometry geometry;
        private final LeapAssessment assessment;
        private final long startTick;
        private LeapSimulator.Plan plan;
        private LeapSimulator.RunUpGround ground;
        private Phase phase = Phase.APPROACH;
        private long phaseStart;
        private long phaseEnd;
        private LeapStyle style = LeapStyle.STANDING;
        private double urgency;
        private double practice;
        private double caution;
        private double room;
        private double runUp;
        private double noReturn = NO_RETURN_DISTANCE;
        private int preparation;
        private boolean gazeAtBottom;
        private long nextGaze;
        private boolean committed;
        private boolean rushed;
        private int queuedTicks;
        private int realigns;
        private @Nullable Vec3 queueSpot;
        private @Nullable Vec3 stallAnchor;
        private long stallSince;

        private Execution(Leap leap, Geometry geometry, LeapSimulator.Plan plan, LeapSimulator.RunUpGround ground, LeapAssessment assessment, long startTick) {
            this.leap = leap;
            this.geometry = geometry;
            this.plan = plan;
            this.ground = ground;
            this.assessment = assessment;
            this.startTick = startTick;
        }

        private void enter(Phase phase, long now, long end) {
            this.stallAnchor = null;
            this.phase = phase;
            this.phaseStart = now;
            this.phaseEnd = end;
        }
    }

    private static final class Flight {
        private final Leap leap;
        private final LeapSimulator.Plan plan;
        private final LeapAssessment assessment;
        private final LeapSimulator.Stride stride;
        private final Vec3 end;
        private final double dirX;
        private final double dirZ;
        private final double urgency;
        private final double takeoffFloor;
        private final double landingFloor;
        private int ticks;
        private boolean leftGround;
        private boolean crashed;

        private Flight(Leap leap, LeapSimulator.Plan plan, LeapAssessment assessment, LeapSimulator.Stride stride, Vec3 end, double dirX, double dirZ, double urgency, double takeoffFloor, double landingFloor) {
            this.leap = leap;
            this.plan = plan;
            this.assessment = assessment;
            this.stride = stride;
            this.end = end;
            this.dirX = dirX;
            this.dirZ = dirZ;
            this.urgency = urgency;
            this.takeoffFloor = takeoffFloor;
            this.landingFloor = landingFloor;
        }
    }
}
