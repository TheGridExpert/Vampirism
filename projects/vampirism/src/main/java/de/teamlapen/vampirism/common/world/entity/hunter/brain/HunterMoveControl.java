package de.teamlapen.vampirism.common.world.entity.hunter.brain;

import de.teamlapen.vampirism.common.world.entity.ai.navigation.HunterPathNavigation;
import de.teamlapen.vampirism.common.world.entity.ai.navigation.LeapPhysics;
import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.control.MoveControl;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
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
    private static final double LEAP_ALIGNMENT = 0.15D;
    private static final double LEAP_EDGE_TOLERANCE = 0.05D;
    private static final double LEAP_RISE_MARGIN = 0.05D;
    private static final double LEAP_BRAKE = 0.5D;
    private static final int MAX_LEAP_TICKS = 40;
    private static final int MIN_LEAP_TICKS = 3;
    private static final double MIN_LEAP_DISTANCE = 0.5D;
    private static final double SWIM_RISE_MARGIN = 0.3D;
    private static final double SWIM_DIVE_MARGIN = 1.0D;
    private static final double DIVE_SPEED = 0.04D;
    private static final float MAX_TURN_PER_TICK = 30.0F;
    private static final double SUBMERGED_HEIGHT = 0.1D;
    private static final double SUBMERGED_TOLERANCE = 0.2D;

    private final Hunter hunter;
    private int edgeBlockedTicks;
    private double gait;
    private @Nullable Leap requestedLeap;
    private @Nullable Leap activeLeap;
    private double leapDirX;
    private double leapDirZ;
    private double leapSpeed;
    private int leapTicks;
    private boolean leftGround;
    private boolean crashed;

    public HunterMoveControl(Hunter hunter) {
        super(hunter);
        this.hunter = hunter;
    }

    @Override
    public void setWantedPosition(double x, double y, double z, double gait) {
        this.gait = gait;
        super.setWantedPosition(x, y, z, this.hunter.calculateSpeedModifier(gait));
    }

    public boolean isRunning() {
        return this.gait > Hunter.WALK_SPEED;
    }

    public void leap(BlockPos from, BlockPos to) {
        this.requestedLeap = new Leap(from, to);
    }

    public boolean isLeaping() {
        return this.activeLeap != null;
    }

    @Override
    public void tick() {
        if (tickLeap()) return;
        if (this.operation == Operation.MOVE_TO && (tickClimbing() || tickEnteringLadder() || dropUnreachableWaypoint())) return;
        float yaw = this.hunter.getYRot();
        boolean steering = this.operation == Operation.MOVE_TO;
        super.tick();
        if (steering) {
            float turn = Mth.wrapDegrees(this.hunter.getYRot() - yaw);
            this.hunter.setYRot(yaw + Mth.clamp(turn, -MAX_TURN_PER_TICK, MAX_TURN_PER_TICK));
        }
        if (this.operation == Operation.JUMPING && isInLadder() && this.wantedY - this.hunter.getY() < CLIMB_THRESHOLD) {
            this.operation = Operation.WAIT;
            cancelJump();
        }
        if (this.hunter.isInWater() && !this.hunter.onClimbable()) {
            tickSwimming();
        }
        if (this.hunter.onGround() && !this.hunter.onClimbable() && !isSafeAhead()) {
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

    private boolean tickLeap() {
        if (this.activeLeap != null) {
            tickAirborne(this.activeLeap);
            return true;
        }
        Leap request = this.requestedLeap;
        this.requestedLeap = null;
        if (request == null || !this.hunter.onGround()) return false;
        approachOrLaunch(request);
        return true;
    }

    private void approachOrLaunch(Leap leap) {
        Vec3 start = Vec3.atBottomCenterOf(leap.from());
        Vec3 end = Vec3.atBottomCenterOf(leap.to());
        double lineX = end.x - start.x;
        double lineZ = end.z - start.z;
        double lineLength = Math.sqrt(lineX * lineX + lineZ * lineZ);
        double dirX = lineX / lineLength;
        double dirZ = lineZ / lineLength;
        double offX = this.hunter.getX() - start.x;
        double offZ = this.hunter.getZ() - start.z;
        double along = offX * dirX + offZ * dirZ;
        double side = offZ * dirX - offX * dirZ;
        double halfWidth = this.hunter.getBbWidth() / 2.0D;
        double edge = LeapPhysics.takeoffEdge(halfWidth, dirX, dirZ);

        double dx = end.x - this.hunter.getX();
        double dz = end.z - this.hunter.getZ();
        double flat = Math.sqrt(dx * dx + dz * dz);
        if (flat < MIN_LEAP_DISTANCE) return;
        double rise = WalkNodeEvaluator.getFloorLevel(this.hunter.level(), leap.to()) - this.hunter.getY();
        boolean ready = Math.abs(side) <= LEAP_ALIGNMENT && LeapPhysics.isWithinReach(flat, rise);
        if (!ready && along < edge - LEAP_EDGE_TOLERANCE) {
            super.setWantedPosition(start.x + dirX * edge, start.y, start.z + dirZ * edge, this.speedModifier);
            super.tick();
            return;
        }
        launch(leap, dx / flat, dz / flat, flat, rise, LeapPhysics.footing(halfWidth, dirX, dirZ));
    }

    private void launch(Leap leap, double dirX, double dirZ, double flat, double rise, double footing) {
        int air = LeapPhysics.airTicks(rise);
        double need = flat / air;
        double have = this.hunter.getDeltaMovement().horizontalDistance();
        double speed = Math.min(Math.max(need, have), (flat + footing / 2.0D) / air);
        int up = LeapPhysics.riseTicks(rise + LEAP_RISE_MARGIN);
        if (rise > this.hunter.maxUpStep() && up > 0) {
            speed = Math.min(speed, (flat - footing) / up);
        }
        speed = Mth.clamp(speed, LeapPhysics.MIN_SPEED, LeapPhysics.MAX_SPEED);

        float yaw = (float) (Mth.atan2(dirZ, dirX) * Mth.RAD_TO_DEG) - 90.0F;
        this.hunter.setYRot(yaw);
        this.hunter.setYBodyRot(yaw);
        this.operation = Operation.WAIT;
        stopMoving();
        cancelJump();
        this.hunter.setDeltaMovement(dirX * speed, LeapPhysics.JUMP_VELOCITY, dirZ * speed);

        this.activeLeap = leap;
        this.leapDirX = dirX;
        this.leapDirZ = dirZ;
        this.leapSpeed = speed;
        this.leapTicks = 0;
        this.leftGround = false;
        this.crashed = false;
    }

    private void tickAirborne(Leap leap) {
        this.leapTicks++;
        this.operation = Operation.WAIT;
        stopMoving();
        if (!this.hunter.onGround()) {
            this.leftGround = true;
        }

        boolean grounded = this.hunter.onGround() && (this.leftGround || this.leapTicks > MIN_LEAP_TICKS);
        if (grounded || this.hunter.isInLiquid() || this.leapTicks > MAX_LEAP_TICKS) {
            finishLeap(leap);
            return;
        }
        if (this.hunter.horizontalCollision) {
            this.crashed = true;
        }
        if (this.crashed) return;

        Vec3 end = Vec3.atBottomCenterOf(leap.to());
        double ahead = (end.x - this.hunter.getX()) * this.leapDirX + (end.z - this.hunter.getZ()) * this.leapDirZ;
        double speed = ahead > this.leapSpeed ? this.leapSpeed : Math.max(0.0D, ahead) * LEAP_BRAKE;
        Vec3 movement = this.hunter.getDeltaMovement();
        this.hunter.setDeltaMovement(this.leapDirX * speed, movement.y, this.leapDirZ * speed);
    }

    private void finishLeap(Leap leap) {
        this.activeLeap = null;
        double reach = 0.5D + this.hunter.getBbWidth() / 2.0D;
        Vec3 end = Vec3.atBottomCenterOf(leap.to());
        double floor = WalkNodeEvaluator.getFloorLevel(this.hunter.level(), leap.to());
        boolean landed = this.hunter.onGround()
                && Math.abs(this.hunter.getX() - end.x) <= reach
                && Math.abs(this.hunter.getZ() - end.z) <= reach
                && Math.abs(this.hunter.getY() - floor) < 0.5D;

        if (!landed && this.hunter.getNavigation() instanceof HunterPathNavigation navigation) {
            navigation.onLeapFailed(leap.from(), leap.to());
        }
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

    private boolean isSubmerged(Node node) {
        return this.hunter.level().getFluidState(new BlockPos(node.x, node.y + 1, node.z)).is(FluidTags.WATER);
    }

    private @Nullable Node getNextPathNode() {
        Path path = this.hunter.getNavigation().getPath();
        return path == null || path.isDone() ? null : path.getNextNode();
    }

    private void cancelJump() {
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

    private void stopMoving() {
        this.hunter.setSpeed(0.0F);
        this.hunter.setZza(0.0F);
        this.hunter.setXxa(0.0F);
    }

    private boolean isSafeAhead() {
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
            if (state.getBlock() instanceof LadderBlock || !state.getFluidState().isEmpty() || !state.getCollisionShape(level, pos).isEmpty()) return true;
        }
        return false;
    }

    private record Leap(BlockPos from, BlockPos to) {
    }
}
