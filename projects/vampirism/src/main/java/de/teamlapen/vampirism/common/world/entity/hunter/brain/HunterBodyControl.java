package de.teamlapen.vampirism.common.world.entity.hunter.brain;

import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import de.teamlapen.vampirism.common.world.entity.hunter.gaze.HunterGaze;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.control.BodyRotationControl;
import org.jspecify.annotations.Nullable;

public class HunterBodyControl extends BodyRotationControl {

    private static final double START_MOVING_SQR = 0.015D * 0.015D;
    private static final double STOP_MOVING_SQR = 0.005D * 0.005D;
    private static final int STILL_TICKS = 3;
    private static final float BODY_SMOOTHING = 0.35F;
    private static final float MOVING_TURN_LIMIT = 30.0F;
    private static final float WIDE_ANGLE = 50.0F;
    private static final int WIDE_DELAY = 6;
    private static final float TURN_SPEED = 12.0F;
    private static final float TURN_DONE = 1.0F;
    private static final float FOLLOW_SPEED = 15.0F;
    private static final float NECK_LIMIT = HunterLookControl.MAX_HEAD_YAW + 10.0F;
    private static final float TWIST_SPEED = 15.0F;
    public static final float AIM_TURN_SPEED = 30.0F;
    private static final float AIM_WIDE_ANGLE = 20.0F;

    private final Hunter hunter;
    private int wideTicks;
    private @Nullable Float turnTarget;
    private float twist;
    private boolean moving;
    private int stillTicks;

    public HunterBodyControl(Hunter hunter) {
        super(hunter);
        this.hunter = hunter;
    }

    @Override
    public void clientTick() {
        boolean moving = updateMoving();
        if (!this.hunter.level().isClientSide()) decideFacing(moving);
        float wantedTwist = moving ? this.hunter.getEntityData().get(Hunter.DATA_GAZE_TWIST) : 0.0F;
        this.twist = Mth.approach(this.twist, wantedTwist, TWIST_SPEED);
        if (moving) {
            this.hunter.yBodyRot = smoothTowards(this.hunter.yBodyRot, this.hunter.getYRot() + this.twist, MOVING_TURN_LIMIT);
            this.hunter.yHeadRot = Mth.rotateIfNecessary(this.hunter.yHeadRot, this.hunter.yBodyRot, this.hunter.getMaxHeadYRot());
        } else if (this.hunter.isAiming()) {
            this.hunter.yBodyRot = Mth.approachDegrees(this.hunter.yBodyRot, this.hunter.getYRot(), AIM_TURN_SPEED);
            this.hunter.yBodyRot = Mth.rotateIfNecessary(this.hunter.yBodyRot, this.hunter.yHeadRot, NECK_LIMIT);
        } else {
            this.hunter.yBodyRot = smoothTowards(this.hunter.yBodyRot, this.hunter.getYRot(), FOLLOW_SPEED);
            this.hunter.yBodyRot = Mth.rotateIfNecessary(this.hunter.yBodyRot, this.hunter.yHeadRot, NECK_LIMIT);
        }
    }

    private static float smoothTowards(float current, float target, float limit) {
        float delta = Mth.wrapDegrees(target - current);
        return current + Mth.clamp(delta * BODY_SMOOTHING, -limit, limit);
    }

    private void decideFacing(boolean moving) {
        HunterGaze gaze = this.hunter.getGaze();
        boolean leaping = this.hunter.getMoveControl() instanceof HunterMoveControl control && control.isLeapInProgress();
        if (moving || leaping) {
            this.wideTicks = 0;
            this.turnTarget = null;
            return;
        }

        boolean aiming = this.hunter.isAiming();
        Float desired = gaze.isHeadOnly() ? null : desiredYaw();
        Float request = gaze.turnRequest();
        if (request != null) {
            this.turnTarget = request;
            gaze.clearTurnRequest();
        } else if (desired != null && Math.abs(Mth.wrapDegrees(desired - this.hunter.getYRot())) > (aiming ? AIM_WIDE_ANGLE : WIDE_ANGLE)) {
            this.wideTicks++;
            if (aiming || this.wideTicks > WIDE_DELAY) this.turnTarget = desired;
        } else {
            this.wideTicks = 0;
        }
        if (this.turnTarget == null) return;

        if (desired != null && request == null) this.turnTarget = desired;
        float yaw = Mth.approachDegrees(this.hunter.getYRot(), this.turnTarget, aiming ? AIM_TURN_SPEED : TURN_SPEED);
        this.hunter.setYRot(yaw);
        if (Math.abs(Mth.wrapDegrees(this.turnTarget - yaw)) < TURN_DONE) {
            this.turnTarget = null;
            this.wideTicks = 0;
        }
    }

    private @Nullable Float desiredYaw() {
        return this.hunter.getLookControl() instanceof HunterLookControl look && this.hunter.getGaze().gazePoint() != null ? look.headGoalYaw() : null;
    }

    private boolean updateMoving() {
        double dx = this.hunter.getX() - this.hunter.xo;
        double dz = this.hunter.getZ() - this.hunter.zo;
        double step = dx * dx + dz * dz;
        if (step > START_MOVING_SQR) {
            this.moving = true;
            this.stillTicks = 0;
        } else if (step <= STOP_MOVING_SQR) {
            this.stillTicks++;
            if (this.stillTicks >= STILL_TICKS) this.moving = false;
        }
        return this.moving;
    }
}
