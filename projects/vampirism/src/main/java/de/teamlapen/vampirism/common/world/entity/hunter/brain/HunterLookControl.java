package de.teamlapen.vampirism.common.world.entity.hunter.brain;

import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import de.teamlapen.vampirism.common.world.entity.hunter.expression.HunterExpressions;
import de.teamlapen.vampirism.common.world.entity.hunter.gaze.GazeKind;
import de.teamlapen.vampirism.common.world.entity.hunter.gaze.HunterEyes;
import de.teamlapen.vampirism.common.world.entity.hunter.gaze.HunterGaze;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.control.LookControl;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

public class HunterLookControl extends LookControl {

    public static final int MAX_HEAD_YAW = 70;
    private static final float MAX_HEAD_UP = 20.0F;
    private static final float MAX_HEAD_DOWN = 50.0F;
    public static final float MAX_CAPTURED_PITCH = 70.0F;
    private static final float COMFORT_YAW = 12.0F;
    private static final float COMFORT_PITCH = 5.0F;
    private static final float CALM_COMFORT_YAW = 20.0F;
    private static final float CALM_COMFORT_PITCH = 6.0F;
    private static final float LOWERING_COMFORT_PITCH = 2.0F;
    private static final float CALM_REST_FACTOR = 1.5F;
    private static final float NEAR_SHIFT = 25.0F;
    private static final float FAR_SHIFT = 60.0F;
    private static final float NEAR_REST = 12.0F;
    private static final float FAR_REST = 4.0F;
    private static final int MIN_HEAD_DELAY = 1;
    private static final int MAX_HEAD_DELAY = 2;
    private static final int MIN_ALERT_HEAD_DELAY = 0;
    private static final int MAX_ALERT_HEAD_DELAY = 1;
    private static final float ALERT_REST_FACTOR = 0.5F;
    private static final int LONG_FIXATION = 20;
    private static final float CATCH_UP_SPEED = 0.5F;
    private static final float SPEED_SHARE = 0.35F;
    private static final float MIN_SPEED = 2.0F;
    private static final float MAX_SPEED = 20.0F;
    private static final float MAX_ALERT_SPEED = 30.0F;
    private static final float RETURN_SPEED = 10.0F;
    private static final int CAPTURE_TICKS = 2;
    private static final float AIM_HEAD_SPEED = 40.0F;

    private final Hunter hunter;
    private boolean hasGoal;
    private float goalYaw;
    private float goalPitch;
    private byte seenSaccade;
    private long headMovesAt;
    private float eyeYaw;
    private float eyePitch;
    private float appliedNod;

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
        Vec3 point = null;
        if (!this.hunter.isReducedAi()) {
            gaze.tick();
            point = gaze.gazePoint();
        }
        if (point == null) {
            this.hasGoal = false;
            this.eyeYaw = 0.0F;
            this.eyePitch = 0.0F;
            this.appliedNod = 0.0F;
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
            float alert = gaze.vigilance();
            if (gaze.saccades() != this.seenSaccade) {
                this.seenSaccade = gaze.saccades();
                int minDelay = Math.round(Mth.lerp(alert, MIN_HEAD_DELAY, MIN_ALERT_HEAD_DELAY));
                int maxDelay = Math.round(Mth.lerp(alert, MAX_HEAD_DELAY, MAX_ALERT_HEAD_DELAY));
                this.headMovesAt = now + Mth.nextInt(this.hunter.getRandom(), minDelay, maxDelay);
            }
            if (now >= this.headMovesAt) {
                boolean longFixation = gaze.gazeAge() > LONG_FIXATION;
                boolean calm = gaze.mode().isRelaxed();
                float restScale = calm ? CALM_REST_FACTOR : Mth.lerp(alert, 1.0F, ALERT_REST_FACTOR);
                float yawComfort = HunterExpressions.SIDE_EYE.equals(gaze.expression()) ? HunterEyes.MAX_YAW : calm ? CALM_COMFORT_YAW : COMFORT_YAW;
                this.goalYaw = follow(this.goalYaw, Mth.wrapDegrees(yaw - this.goalYaw), yawComfort, longFixation, restScale);
                float pitchComfort = pitch > this.goalPitch ? LOWERING_COMFORT_PITCH : calm ? CALM_COMFORT_PITCH : COMFORT_PITCH;
                this.goalPitch = follow(this.goalPitch, pitch - this.goalPitch, pitchComfort, longFixation, restScale);
            }
        }

        float body = this.hunter.yBodyRot;
        float headYaw = body + Mth.clamp(Mth.wrapDegrees(this.goalYaw - body), -MAX_HEAD_YAW, MAX_HEAD_YAW);
        float maxUp = gaze.isCaptured() ? MAX_CAPTURED_PITCH : MAX_HEAD_UP;
        float maxDown = gaze.isCaptured() ? MAX_CAPTURED_PITCH : gaze.currentKind() == GazeKind.FEET ? gaze.feetHeadLimit() : MAX_HEAD_DOWN;
        float headPitch = Mth.clamp(this.goalPitch, -maxUp, maxDown);
        float maxSpeed = Mth.lerp(gaze.vigilance(), MAX_SPEED, MAX_ALERT_SPEED);
        boolean aiming = gaze.isCaptured() && this.hunter.isAiming();
        float yawShift = Mth.wrapDegrees(headYaw - this.hunter.getYHeadRot());
        this.hunter.setYHeadRot(this.hunter.getYHeadRot() + (aiming ? Mth.clamp(yawShift, -AIM_HEAD_SPEED, AIM_HEAD_SPEED) : step(yawShift, maxSpeed)));
        float basePitch = this.hunter.getXRot() - this.appliedNod;
        float nod = gaze.isCaptured() ? 0.0F : gaze.nodOffset();
        float pitchShift = headPitch - basePitch;
        this.hunter.setXRot(basePitch + (aiming ? Mth.clamp(pitchShift, -AIM_HEAD_SPEED, AIM_HEAD_SPEED) : step(pitchShift, maxSpeed)) + nod);
        this.appliedNod = nod;
        this.eyeYaw = HunterEyes.clampYaw(Mth.wrapDegrees(yaw - this.hunter.getYHeadRot()));
        this.eyePitch = HunterEyes.clampPitch(pitch - this.hunter.getXRot());
    }

    private static float follow(float goal, float shift, float comfort, boolean longFixation, float restScale) {
        float distance = Math.abs(shift);
        if (distance > comfort) return goal + Math.signum(shift) * (distance - Math.min(rest(distance), comfort) * restScale);
        if (longFixation && distance > FAR_REST) return goal + Math.signum(shift) * Math.min(CATCH_UP_SPEED, distance - FAR_REST);
        return goal;
    }

    private static float rest(float shift) {
        if (shift <= NEAR_SHIFT) return NEAR_REST;
        if (shift >= FAR_SHIFT) return FAR_REST;
        return Mth.lerp((shift - NEAR_SHIFT) / (FAR_SHIFT - NEAR_SHIFT), NEAR_REST, FAR_REST);
    }

    private static float step(float remaining, float maxSpeed) {
        float distance = Math.abs(remaining);
        return Math.signum(remaining) * Math.min(distance, Mth.clamp(distance * SPEED_SHARE, MIN_SPEED, maxSpeed));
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
