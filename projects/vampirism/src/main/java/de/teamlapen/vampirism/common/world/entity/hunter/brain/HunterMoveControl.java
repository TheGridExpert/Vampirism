package de.teamlapen.vampirism.common.world.entity.hunter.brain;

import de.teamlapen.vampirism.common.world.entity.ai.navigation.HunterPathNavigation;
import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.control.MoveControl;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.Locale;

public class HunterMoveControl extends MoveControl {

    private static final double CLIMB_THRESHOLD = 0.5D;
    private static final double MIN_COLUMN_CLIMB = 0.1D;
    private static final double MAX_CLIMB_HORIZONTAL_DISTANCE_SQR = 1.5D * 1.5D;
    private static final double WALL_OFFSET = 0.5D;
    private static final double ENTRY_OFFSET = -0.1D;
    private static final double HOLD_STRENGTH = 0.3D;
    private static final double ENTRY_DISTANCE_SQR = 0.6D * 0.6D;
    private static final double EDGE_PROBE_DISTANCE = 0.6D;
    private static final double MAX_JUMP_HEIGHT = 1.5D;
    private static final int MAX_EDGE_BLOCKED_TICKS = 20;
    private static final double SWIM_RISE_MARGIN = 0.3D;
    private static final double SWIM_DIVE_MARGIN = 1.0D;
    private static final double DIVE_SPEED = 0.04D;
    private static final float MAX_TURN_PER_TICK = 30.0F;
    private static final double PIVOT_DISTANCE_SQR = 1.0D;
    private static final float PIVOT_ANGLE = 45.0F;
    private static final float PIVOT_TURN_PER_TICK = 45.0F;
    private static final float STEP_JUMP_ALIGNMENT = 20.0F;
    private static final double STEP_PROBE_DISTANCE = 0.5D;
    private static final double STEP_HEIGHT = 1.05D;
    private static final double LANDING_LIFT = 0.01D;
    private static final double LADDER_GRAB_DISTANCE_SQR = 1.2D * 1.2D;
    private static final float AIR_TURN_PER_TICK = 10.0F;
    private static final double MIN_ALIGNMENT_DISTANCE_SQR = 0.2D * 0.2D;
    private static final double SUBMERGED_HEIGHT = 0.1D;
    private static final double SUBMERGED_TOLERANCE = 0.2D;
    private static final double CROUCHED_GAIT = 0.3D;
    private static final double EDGE_CHECK_DISTANCE = 1.0D;
    private static final float LOOK_BACK_SPEED_FACTOR = (float) Math.sqrt(0.95D);
    private static final float CONVERSATION_SPEED_FACTOR = (float) Math.sqrt(0.5D);
    private static final float BACKPEDAL_ANGLE = 120.0F;
    private static final float BACKPEDAL_KEEP_ANGLE = 90.0F;
    private static final float BACKPEDAL_SPEED_FACTOR = (float) Math.sqrt(0.75D);

    private final Hunter hunter;
    private final LeapControl leaps;
    private final PassageControl passages;
    private int edgeBlockedTicks;
    private boolean backpedaling;
    private double gait;
    private long pausedUntil;

    public HunterMoveControl(Hunter hunter) {
        super(hunter);
        this.hunter = hunter;
        this.leaps = new LeapControl(hunter, this);
        this.passages = new PassageControl(hunter, this);
    }

    @Override
    public void setWantedPosition(double x, double y, double z, double gait) {
        double adjusted = gait * this.leaps.getGaitFactor();
        if (this.hunter.isCrouching()) adjusted = Math.min(adjusted, CROUCHED_GAIT);
        this.gait = adjusted;
        super.setWantedPosition(x, y, z, this.hunter.calculateSpeedModifier(adjusted));
    }

    public boolean isRunning() {
        return this.gait > Hunter.WALK_SPEED;
    }

    public void leap(BlockPos from, BlockPos to) {
        this.leaps.request(from, to);
    }

    public boolean isLeaping() {
        return this.leaps.isAirborne();
    }

    public boolean isLeapInProgress() {
        return this.leaps.isInProgress();
    }

    public boolean isLeapInProgress(BlockPos from, BlockPos to) {
        return this.leaps.isInProgress(from, to);
    }

    public LeapControl.@Nullable Leap getCurrentLeap() {
        return this.leaps.getCurrentLeap();
    }

    public LeapControl getLeaps() {
        return this.leaps;
    }

    public PassageControl getPassages() {
        return this.passages;
    }

    public boolean isNearEdge() {
        if (!this.hunter.onGround()) return false;
        int feetY = this.hunter.getBlockY();
        int maxFall = getAllowedFall();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) continue;
                int x = Mth.floor(this.hunter.getX() + dx * EDGE_CHECK_DISTANCE);
                int z = Mth.floor(this.hunter.getZ() + dz * EDGE_CHECK_DISTANCE);
                if (!hasSupport(this.hunter.level(), x, feetY, z, maxFall)) return true;
            }
        }
        return false;
    }

    void walkTowards(Vec3 target, double speedModifier) {
        super.setWantedPosition(target.x, target.y, target.z, speedModifier);
        super.tick();
        if (this.operation == Operation.JUMPING && target.y - this.hunter.getY() <= this.hunter.maxUpStep()) {
            this.operation = Operation.MOVE_TO;
            cancelJump();
        }
    }

    void climbTowards(Vec3 target, double speedModifier) {
        walkTowards(target, speedModifier);
        if (!this.hunter.onGround() || !this.hunter.horizontalCollision || this.hunter.isInWater()) return;
        double rise = target.y - this.hunter.getY();
        if (rise <= this.hunter.maxUpStep() || rise > STEP_HEIGHT + LANDING_LIFT) return;
        if (!this.hunter.level().noCollision(this.hunter, this.hunter.getBoundingBox().move(0.0D, STEP_HEIGHT, 0.0D))) return;
        this.operation = Operation.JUMPING;
        this.hunter.getJumpControl().jump();
    }

    public void pause(int ticks) {
        this.pausedUntil = Math.max(this.pausedUntil, this.hunter.level().getGameTime() + ticks);
    }

    public void resume() {
        this.pausedUntil = 0L;
    }

    void hold() {
        this.operation = Operation.WAIT;
        stopMoving();
        cancelJump();
    }

    @Override
    public void tick() {
        this.passages.tick();
        if (this.leaps.tick()) return;
        if (this.hunter.level().getGameTime() < this.pausedUntil && !this.leaps.isInProgress()) {
            hold();
            return;
        }
        if (this.operation == Operation.MOVE_TO && (tickClimbing() || tickEnteringLadder() || dropUnreachableWaypoint())) return;
        float yaw = this.hunter.getYRot();
        boolean steering = this.operation == Operation.MOVE_TO;
        boolean jumping = this.operation == Operation.JUMPING;
        super.tick();
        if (steering && !backpedal(yaw)) {
            float turn = Mth.wrapDegrees(this.hunter.getYRot() - yaw);
            double dx = this.wantedX - this.hunter.getX();
            double dz = this.wantedZ - this.hunter.getZ();
            if (this.hunter.onGround() && dx * dx + dz * dz < PIVOT_DISTANCE_SQR && Math.abs(turn) > PIVOT_ANGLE) {
                this.hunter.setYRot(yaw + Mth.clamp(turn, -PIVOT_TURN_PER_TICK, PIVOT_TURN_PER_TICK));
                this.hunter.setSpeed(0.0F);
                this.hunter.setZza(0.0F);
            } else {
                this.hunter.setYRot(yaw + Mth.clamp(turn, -MAX_TURN_PER_TICK, MAX_TURN_PER_TICK));
            }
            if (this.operation == Operation.JUMPING && !isFacingWanted(STEP_JUMP_ALIGNMENT)) {
                this.operation = Operation.MOVE_TO;
                cancelJump();
                stopMoving();
            }
            jumpBlockingStep();
            jumpToLadder();
            if (this.hunter.zza > 0.0F && this.hunter.getGaze().slowsForLookBack()) this.hunter.setSpeed(this.hunter.getSpeed() * LOOK_BACK_SPEED_FACTOR);
            if (this.hunter.zza > 0.0F && this.hunter.getGaze().slowsForConversation()) this.hunter.setSpeed(this.hunter.getSpeed() * CONVERSATION_SPEED_FACTOR);
        } else if (jumping && this.operation == Operation.JUMPING) {
            steerInAir();
        }
        if (this.operation == Operation.JUMPING && isInLadder() && this.wantedY - this.hunter.getY() < CLIMB_THRESHOLD) {
            this.operation = Operation.WAIT;
            cancelJump();
        }
        if (this.hunter.isInWater() && !this.hunter.onClimbable()) {
            tickSwimming();
        }
        if (this.hunter.onGround() && !isClimbingLadder() && !(this.operation == Operation.JUMPING && isWantedLadder()) && !isSafeAhead()) {
            stopMoving();
            this.edgeBlockedTicks++;
            if (this.edgeBlockedTicks > MAX_EDGE_BLOCKED_TICKS) {
                this.edgeBlockedTicks = 0;
                this.hunter.getNavigation().stop();
            }
        } else {
            this.edgeBlockedTicks = 0;
        }
    }

    private boolean backpedal(float yaw) {
        this.backpedaling = tryBackpedal(yaw);
        return this.backpedaling;
    }

    private boolean tryBackpedal(float yaw) {
        if (this.operation == Operation.JUMPING || this.hunter.zza == 0.0F || !this.hunter.onGround() || this.hunter.isInWater() || this.hunter.onClimbable()) return false;
        if (this.wantedY - this.hunter.getY() > this.hunter.maxUpStep()) return false;
        Vec3 facing = this.hunter.getCombatFacing();
        if (facing == null) return false;
        double dx = this.wantedX - this.hunter.getX();
        double dz = this.wantedZ - this.hunter.getZ();
        double fx = facing.x - this.hunter.getX();
        double fz = facing.z - this.hunter.getZ();
        if (dx * dx + dz * dz < MIN_ALIGNMENT_DISTANCE_SQR || fx * fx + fz * fz < MIN_ALIGNMENT_DISTANCE_SQR) return false;
        float travel = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90.0F;
        float face = (float) (Mth.atan2(fz, fx) * Mth.RAD_TO_DEG) - 90.0F;
        if (Math.abs(Mth.wrapDegrees(travel - face)) < (this.backpedaling ? BACKPEDAL_KEEP_ANGLE : BACKPEDAL_ANGLE)) return false;

        float turned = yaw + Mth.clamp(Mth.wrapDegrees(face - yaw), -MAX_TURN_PER_TICK, MAX_TURN_PER_TICK);
        this.hunter.setYRot(turned);
        float relative = Mth.wrapDegrees(travel - turned) * Mth.DEG_TO_RAD;
        float speed = this.hunter.getSpeed() * BACKPEDAL_SPEED_FACTOR;
        this.hunter.setSpeed(speed);
        this.hunter.setZza(speed * Mth.cos(relative));
        this.hunter.setXxa(-speed * Mth.sin(relative));
        return true;
    }

    private void tickSwimming() {
        if (this.operation == Operation.JUMPING) {
            this.operation = Operation.WAIT;
        }
        cancelJump();
        if (this.hunter.isCatchingBreath()) {
            this.hunter.getJumpControl().jump();
            return;
        }

        Node next = getNextPathNode();
        if (next != null && next.type == PathType.WATER && isSubmerged(next)) {
            double target = next.y + SUBMERGED_HEIGHT;
            if (this.hunter.getY() < target - SUBMERGED_TOLERANCE) {
                this.hunter.getJumpControl().jump();
            } else if (this.hunter.getY() > target + SUBMERGED_TOLERANCE) {
                this.hunter.setDeltaMovement(this.hunter.getDeltaMovement().add(0.0D, -DIVE_SPEED, 0.0D));
            }
            return;
        }
        if (next == null || next.type == PathType.WATER) {
            if (!this.hunter.isShallowWater() && this.hunter.getFluidHeight(FluidTags.WATER) > this.hunter.getFluidJumpThreshold()) {
                this.hunter.getJumpControl().jump();
            }
            return;
        }

        double floor = WalkNodeEvaluator.getFloorLevel(this.hunter.level(), next.asBlockPos());
        if (this.hunter.getY() < floor - SWIM_RISE_MARGIN) {
            this.hunter.getJumpControl().jump();
        } else if (this.hunter.getY() > floor + SWIM_DIVE_MARGIN) {
            this.hunter.setDeltaMovement(this.hunter.getDeltaMovement().add(0.0D, -DIVE_SPEED, 0.0D));
        }
    }

    private void jumpBlockingStep() {
        if (this.operation != Operation.MOVE_TO || !this.hunter.onGround() || !this.hunter.horizontalCollision || this.hunter.isInWater()) return;
        if (this.wantedY - this.hunter.getY() <= this.hunter.maxUpStep()) return;
        double dx = this.wantedX - this.hunter.getX();
        double dz = this.wantedZ - this.hunter.getZ();
        double distance = Math.sqrt(dx * dx + dz * dz);
        if (distance < STEP_PROBE_DISTANCE) return;
        AABB box = this.hunter.getBoundingBox();
        AABB lifted = box.move(dx / distance * STEP_PROBE_DISTANCE, STEP_HEIGHT, dz / distance * STEP_PROBE_DISTANCE);
        if (!this.hunter.level().noCollision(this.hunter, lifted)) {
            AABB raised = box.move(0.0D, STEP_HEIGHT, 0.0D);
            AABB landing = box.move(dx, this.wantedY - this.hunter.getY() + LANDING_LIFT, dz);
            if (!this.hunter.level().noCollision(this.hunter, raised) || !this.hunter.level().noCollision(this.hunter, landing)) return;
        }
        this.operation = Operation.JUMPING;
        this.hunter.getJumpControl().jump();
    }

    private void jumpToLadder() {
        if (this.operation != Operation.MOVE_TO || !this.hunter.onGround() || this.hunter.onClimbable() || this.hunter.isInWater()) return;
        if (this.wantedY - this.hunter.getY() <= this.hunter.maxUpStep() || !isWantedLadder()) return;
        BlockPos wanted = BlockPos.containing(this.wantedX, this.wantedY, this.wantedZ);
        double dx = wanted.getX() + 0.5D - this.hunter.getX();
        double dz = wanted.getZ() + 0.5D - this.hunter.getZ();
        if (dx * dx + dz * dz > LADDER_GRAB_DISTANCE_SQR) return;
        if (!this.hunter.level().noCollision(this.hunter, this.hunter.getBoundingBox().move(0.0D, STEP_HEIGHT, 0.0D))) return;
        this.operation = Operation.JUMPING;
        this.hunter.getJumpControl().jump();
    }

    private boolean isWantedLadder() {
        return this.hunter.level().getBlockState(BlockPos.containing(this.wantedX, this.wantedY, this.wantedZ)).getBlock() instanceof LadderBlock;
    }

    private boolean isSubmerged(Node node) {
        return this.hunter.level().getFluidState(new BlockPos(node.x, node.y + 1, node.z)).is(FluidTags.WATER);
    }

    private @Nullable Node getNextPathNode() {
        Path path = this.hunter.getNavigation().getPath();
        return path == null || path.isDone() ? null : path.getNextNode();
    }

    void cancelJump() {
        if (this.hunter.getJumpControl() instanceof HunterJumpControl jumpControl) jumpControl.cancel();
    }

    private boolean tickClimbing() {
        BlockPos feet = this.hunter.blockPosition();
        BlockState state = this.hunter.level().getBlockState(feet);
        if (!(state.getBlock() instanceof LadderBlock) || !this.hunter.onClimbable()) return false;

        double dy = this.wantedY - this.hunter.getY();
        double dx = this.wantedX - this.hunter.getX();
        double dz = this.wantedZ - this.hunter.getZ();
        boolean inColumn = Mth.floor(this.wantedX) == feet.getX() && Mth.floor(this.wantedZ) == feet.getZ();
        if (!inColumn && (dy < CLIMB_THRESHOLD || dx * dx + dz * dz > MAX_CLIMB_HORIZONTAL_DISTANCE_SQR)) return false;

        Direction wall = state.getValue(LadderBlock.FACING).getOpposite();
        boolean up = dy > MIN_COLUMN_CLIMB;
        faceAndHold(feet, wall, up ? WALL_OFFSET : ENTRY_OFFSET);
        if (up) this.hunter.getJumpControl().jump();

        return true;
    }

    private boolean tickEnteringLadder() {
        if (this.hunter.onClimbable() || this.wantedY >= this.hunter.getY()) return false;

        BlockPos wanted = BlockPos.containing(this.wantedX, this.wantedY, this.wantedZ);
        BlockState state = this.hunter.level().getBlockState(wanted);
        if (!(state.getBlock() instanceof LadderBlock)) return false;

        double dx = wanted.getX() + 0.5D - this.hunter.getX();
        double dz = wanted.getZ() + 0.5D - this.hunter.getZ();
        if (dx * dx + dz * dz > ENTRY_DISTANCE_SQR) return false;

        faceAndHold(wanted, state.getValue(LadderBlock.FACING).getOpposite(), ENTRY_OFFSET);
        return true;
    }

    private boolean dropUnreachableWaypoint() {
        if (!this.hunter.onGround() || this.hunter.onClimbable()) return false;

        double dx = this.wantedX - this.hunter.getX();
        double dz = this.wantedZ - this.hunter.getZ();
        if (this.wantedY - this.hunter.getY() <= MAX_JUMP_HEIGHT || dx * dx + dz * dz >= Math.max(1.0F, this.hunter.getBbWidth())) return false;
        if (this.hunter.level().getBlockState(BlockPos.containing(this.wantedX, this.wantedY, this.wantedZ)).getBlock() instanceof LadderBlock) return false;

        this.operation = Operation.WAIT;
        stopMoving();
        this.hunter.getNavigation().stop();
        return true;
    }

    public String getOperationName() {
        return this.operation.name().toLowerCase(Locale.ROOT);
    }

    private boolean isInLadder() {
        return this.hunter.level().getBlockState(this.hunter.blockPosition()).getBlock() instanceof LadderBlock;
    }

    private boolean isClimbingLadder() {
        return this.hunter.onClimbable() && isInLadder();
    }

    private boolean isFacingWanted(float tolerance) {
        double dx = this.wantedX - this.hunter.getX();
        double dz = this.wantedZ - this.hunter.getZ();
        if (dx * dx + dz * dz < MIN_ALIGNMENT_DISTANCE_SQR) return true;
        float wanted = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90.0F;
        return Math.abs(Mth.wrapDegrees(wanted - this.hunter.getYRot())) <= tolerance;
    }

    private void steerInAir() {
        double dx = this.wantedX - this.hunter.getX();
        double dz = this.wantedZ - this.hunter.getZ();
        if (dx * dx + dz * dz < MIN_ALIGNMENT_DISTANCE_SQR) return;
        float yaw = this.hunter.getYRot();
        float wanted = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90.0F;
        this.hunter.setYRot(yaw + Mth.clamp(Mth.wrapDegrees(wanted - yaw), -AIR_TURN_PER_TICK, AIR_TURN_PER_TICK));
    }

    private void faceAndHold(BlockPos column, Direction wall, double offset) {
        this.operation = Operation.WAIT;
        float yaw = wall.toYRot();
        this.hunter.setYRot(yaw);
        this.hunter.setYBodyRot(yaw);
        stopMoving();

        Vec3 anchor = Vec3.atBottomCenterOf(column).add(wall.getStepX() * offset, 0.0D, wall.getStepZ() * offset);
        Vec3 movement = this.hunter.getDeltaMovement();
        this.hunter.setDeltaMovement((anchor.x - this.hunter.getX()) * HOLD_STRENGTH, movement.y, (anchor.z - this.hunter.getZ()) * HOLD_STRENGTH);
    }

    void stopMoving() {
        this.hunter.setSpeed(0.0F);
        this.hunter.setZza(0.0F);
        this.hunter.setXxa(0.0F);
    }

    boolean isSafeAhead() {
        float forward = this.hunter.zza;
        float strafe = this.hunter.xxa;
        if (forward == 0.0F && strafe == 0.0F) return true;

        float yaw = this.hunter.getYRot() * Mth.DEG_TO_RAD;
        double sin = Mth.sin(yaw);
        double cos = Mth.cos(yaw);
        double dirX = strafe * cos - forward * sin;
        double dirZ = strafe * sin + forward * cos;
        double length = Math.sqrt(dirX * dirX + dirZ * dirZ);

        int x = Mth.floor(this.hunter.getX() + dirX / length * EDGE_PROBE_DISTANCE);
        int z = Mth.floor(this.hunter.getZ() + dirZ / length * EDGE_PROBE_DISTANCE);
        BlockPos feet = this.hunter.blockPosition();
        if (x == feet.getX() && z == feet.getZ()) return true;
        if (this.hunter.getNavigation() instanceof HunterPathNavigation navigation && navigation.isDroppingIntoWater(x, z)) return true;
        return hasSupport(this.hunter.level(), x, feet.getY(), z, getAllowedFall());
    }

    private int getAllowedFall() {
        boolean dropPath = this.hunter.getNavigation() instanceof HunterPathNavigation navigation && navigation.isFollowingDropPath();
        return dropPath ? this.hunter.getDropFallDistance() : this.hunter.getMaxFallDistance();
    }

    public static boolean hasSupport(Level level, int x, int feetY, int z, int maxFall) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int depth = 0; depth <= maxFall + 1; depth++) {
            pos.set(x, feetY - depth, z);
            BlockState state = level.getBlockState(pos);
            FluidState fluid = state.getFluidState();
            if (!fluid.isEmpty() && fluid.getFluidType().getIsWaterLike()) return true;
            if (fluid.is(FluidTags.LAVA)) return false;
            if (state.getBlock() instanceof LadderBlock || !state.getCollisionShape(level, pos).isEmpty()) return true;
        }
        return false;
    }
}
