package de.teamlapen.vampirism.common.world.entity.hunter.brain;

import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import de.teamlapen.vampirism.common.world.entity.hunter.gaze.HunterGaze;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.control.BodyRotationControl;
import org.jspecify.annotations.Nullable;

public class HunterBodyControl extends BodyRotationControl {

    private static final double MOVING_SQR = 2.5000003E-7D;
    private static final float WIDE_ANGLE = 50.0F;
    private static final int WIDE_DELAY = 6;
    private static final float TURN_SPEED = 12.0F;
    private static final float TURN_DONE = 1.0F;
    private static final float FOLLOW_SPEED = 15.0F;
    private static final float NECK_LIMIT = HunterLookControl.MAX_HEAD_YAW + 10.0F;
    private static final float TWIST_SPEED = 15.0F;

    private final Hunter hunter;
    private int wideTicks;
    private @Nullable Float turnTarget;
    private float twist;

    public HunterBodyControl(Hunter hunter) {
        super(hunter);
        this.hunter = hunter;
    }

    @Override
    public void clientTick() {
        boolean moving = isMoving();
        if (!this.hunter.level().isClientSide()) decideFacing(moving);
        float wantedTwist = moving ? this.hunter.getEntityData().get(Hunter.DATA_GAZE_TWIST) : 0.0F;
        this.twist = Mth.approach(this.twist, wantedTwist, TWIST_SPEED);
        if (moving) {
            this.hunter.yBodyRot = this.hunter.getYRot() + this.twist;
            this.hunter.yHeadRot = Mth.rotateIfNecessary(this.hunter.yHeadRot, this.hunter.yBodyRot, this.hunter.getMaxHeadYRot());
        } else {
            this.hunter.yBodyRot = Mth.approachDegrees(this.hunter.yBodyRot, this.hunter.getYRot(), FOLLOW_SPEED);
            this.hunter.yBodyRot = Mth.rotateIfNecessary(this.hunter.yBodyRot, this.hunter.yHeadRot, NECK_LIMIT);
        }
    }

    private void decideFacing(boolean moving) {
        HunterGaze gaze = this.hunter.getGaze();
        boolean leaping = this.hunter.getMoveControl() instanceof HunterMoveControl control && control.isLeapInProgress();
        if (moving || leaping) {
            this.wideTicks = 0;
            this.turnTarget = null;
            return;
        }

        Float desired = gaze.isHeadOnly() ? null : desiredYaw();
        Float request = gaze.turnRequest();
        if (request != null) {
            this.turnTarget = request;
            gaze.clearTurnRequest();
        } else if (desired != null && Math.abs(Mth.wrapDegrees(desired - this.hunter.getYRot())) > WIDE_ANGLE) {
            this.wideTicks++;
            if (this.wideTicks > WIDE_DELAY) this.turnTarget = desired;
        } else {
            this.wideTicks = 0;
        }
        if (this.turnTarget == null) return;

        if (desired != null && request == null) this.turnTarget = desired;
        float yaw = Mth.approachDegrees(this.hunter.getYRot(), this.turnTarget, TURN_SPEED);
        this.hunter.setYRot(yaw);
        if (Math.abs(Mth.wrapDegrees(this.turnTarget - yaw)) < TURN_DONE) {
            this.turnTarget = null;
            this.wideTicks = 0;
        }
    }

    private @Nullable Float desiredYaw() {
        return this.hunter.getLookControl() instanceof HunterLookControl look && this.hunter.getGaze().gazePoint() != null ? look.headGoalYaw() : null;
    }

    private boolean isMoving() {
        double dx = this.hunter.getX() - this.hunter.xo;
        double dz = this.hunter.getZ() - this.hunter.zo;
        return dx * dx + dz * dz > MOVING_SQR;
    }
}
