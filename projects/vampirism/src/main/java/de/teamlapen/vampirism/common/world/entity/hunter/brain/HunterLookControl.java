package de.teamlapen.vampirism.common.world.entity.hunter.brain;

import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import de.teamlapen.vampirism.common.world.entity.hunter.gaze.GazeKind;
import de.teamlapen.vampirism.common.world.entity.hunter.gaze.HunterEyes;
import de.teamlapen.vampirism.common.world.entity.hunter.gaze.HunterGaze;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.control.LookControl;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

public class HunterLookControl extends LookControl {

    public static final int MAX_HEAD_YAW = 70;
    private static final float MAX_HEAD_UP = 35.0F;
    private static final float MAX_HEAD_DOWN = 50.0F;
    public static final float MAX_CAPTURED_PITCH = 70.0F;
    private static final float COMFORT_YAW = 12.0F;
    private static final float COMFORT_PITCH = 8.0F;
    private static final float NEAR_SHIFT = 25.0F;
    private static final float FAR_SHIFT = 60.0F;
    private static final float NEAR_REST = 12.0F;
    private static final float FAR_REST = 4.0F;
    private static final int MIN_HEAD_DELAY = 1;
    private static final int MAX_HEAD_DELAY = 2;
    private static final int LONG_FIXATION = 20;
    private static final float CATCH_UP_SPEED = 0.5F;
    private static final float SPEED_SHARE = 0.35F;
    private static final float MIN_SPEED = 2.0F;
    private static final float MAX_SPEED = 20.0F;
    private static final float RETURN_SPEED = 10.0F;
    private static final int CAPTURE_TICKS = 2;

    private final Hunter hunter;
    private boolean hasGoal;
    private float goalYaw;
    private float goalPitch;
    private byte seenSaccade;
    private long headMovesAt;
    private float eyeYaw;
    private float eyePitch;

    public HunterLookControl(Hunter hunter) {
        super(hunter);
        this.hunter = hunter;
    }

    @Override
    public void setLookAt(double x, double y, double z, float yMaxRotSpeed, float xMaxRotAngle) {
        super.setLookAt(x, y, z, yMaxRotSpeed, xMaxRotAngle);
        this.hunter.getGaze().capture(new Vec3(x, y, z), CAPTURE_TICKS);
    }

    @Override
    public void tick() {
        if (this.lookAtCooldown > 0) this.lookAtCooldown--;
        HunterGaze gaze = this.hunter.getGaze();
        gaze.tick();
        Vec3 point = gaze.gazePoint();
        if (point == null) {
            this.hasGoal = false;
            this.eyeYaw = 0.0F;
            this.eyePitch = 0.0F;
            this.hunter.setYHeadRot(Mth.approachDegrees(this.hunter.getYHeadRot(), this.hunter.yBodyRot, RETURN_SPEED));
            this.hunter.setXRot(Mth.approach(this.hunter.getXRot(), 0.0F, RETURN_SPEED));
            return;
        }

        Vec3 eye = this.hunter.getEyePosition();
        if (eye.distanceToSqr(point) < 1.0E-6D) return;
        float yaw = HunterEyes.yawTo(eye, point);
        float pitch = HunterEyes.pitchTo(eye, point);
        long now = this.hunter.level().getGameTime();
        if (!this.hasGoal) {
            this.goalYaw = this.hunter.getYHeadRot();
            this.goalPitch = this.hunter.getXRot();
            this.hasGoal = true;
        }
        if (gaze.isCaptured()) {
            this.goalYaw = yaw;
            this.goalPitch = pitch;
            this.seenSaccade = gaze.saccades();
            this.headMovesAt = now;
        } else {
            if (gaze.saccades() != this.seenSaccade) {
                this.seenSaccade = gaze.saccades();
                this.headMovesAt = now + Mth.nextInt(this.hunter.getRandom(), MIN_HEAD_DELAY, MAX_HEAD_DELAY);
            }
            if (now >= this.headMovesAt) {
                boolean longFixation = gaze.gazeAge() > LONG_FIXATION;
                this.goalYaw = follow(this.goalYaw, Mth.wrapDegrees(yaw - this.goalYaw), COMFORT_YAW, longFixation);
                this.goalPitch = follow(this.goalPitch, pitch - this.goalPitch, COMFORT_PITCH, longFixation);
            }
        }

        float body = this.hunter.yBodyRot;
        float headYaw = body + Mth.clamp(Mth.wrapDegrees(this.goalYaw - body), -MAX_HEAD_YAW, MAX_HEAD_YAW);
        float maxUp = gaze.isCaptured() ? MAX_CAPTURED_PITCH : MAX_HEAD_UP;
        float maxDown = gaze.isCaptured() ? MAX_CAPTURED_PITCH : gaze.currentKind() == GazeKind.FEET ? gaze.feetHeadLimit() : MAX_HEAD_DOWN;
        float headPitch = Mth.clamp(this.goalPitch, -maxUp, maxDown);
        this.hunter.setYHeadRot(this.hunter.getYHeadRot() + step(Mth.wrapDegrees(headYaw - this.hunter.getYHeadRot())));
        this.hunter.setXRot(this.hunter.getXRot() + step(headPitch - this.hunter.getXRot()));
        this.eyeYaw = HunterEyes.clampYaw(Mth.wrapDegrees(yaw - this.hunter.getYHeadRot()));
        this.eyePitch = HunterEyes.clampPitch(pitch - this.hunter.getXRot());
    }

    private static float follow(float goal, float shift, float comfort, boolean longFixation) {
        float distance = Math.abs(shift);
        if (distance > comfort) return goal + Math.signum(shift) * (distance - Math.min(rest(distance), comfort));
        if (longFixation && distance > FAR_REST) return goal + Math.signum(shift) * Math.min(CATCH_UP_SPEED, distance - FAR_REST);
        return goal;
    }

    private static float rest(float shift) {
        if (shift <= NEAR_SHIFT) return NEAR_REST;
        if (shift >= FAR_SHIFT) return FAR_REST;
        return Mth.lerp((shift - NEAR_SHIFT) / (FAR_SHIFT - NEAR_SHIFT), NEAR_REST, FAR_REST);
    }

    private static float step(float remaining) {
        float distance = Math.abs(remaining);
        return Math.signum(remaining) * Math.min(distance, Mth.clamp(distance * SPEED_SHARE, MIN_SPEED, MAX_SPEED));
    }

    public @Nullable Float headGoalYaw() {
        return this.hasGoal ? this.goalYaw : null;
    }

    public float eyeYaw() {
        return this.eyeYaw;
    }

    public float eyePitch() {
        return this.eyePitch;
    }
}
