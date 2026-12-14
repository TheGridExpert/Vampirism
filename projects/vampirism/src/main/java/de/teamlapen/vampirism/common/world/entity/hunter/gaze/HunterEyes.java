package de.teamlapen.vampirism.common.world.entity.hunter.gaze;

import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3fc;
import org.jspecify.annotations.Nullable;

public class HunterEyes {

    public static final float MAX_YAW = 30.0F;
    public static final float MAX_UP = 20.0F;
    public static final float MAX_DOWN = 30.0F;

    private static final double SLIDE_SHARE = 0.4D;
    private static final int HOLD_TICKS = 3;
    private static final float FOLLOW_SHARE = 0.5F;
    private static final float MIN_DISTANCE = 0.1F;
    private static final float BEHIND_ANGLE = 150.0F;
    private static final int LONG_FIXATION = 20;
    private static final int MIN_MICRO_INTERVAL = 10;
    private static final int MAX_MICRO_INTERVAL = 30;
    private static final int MIN_ALERT_MICRO_INTERVAL = 6;
    private static final int MAX_ALERT_MICRO_INTERVAL = 15;
    private static final float VIGILANCE_STEPS = 20.0F;
    private static final float MIN_MICRO = 1.0F;
    private static final float DRIFT_YAW = 12.0F;
    private static final float TIRED_INTERVAL_FACTOR = 0.8F;
    private static final float TIRED_HOLD_BONUS = 0.5F;
    private static final float DRIFT_PITCH = 6.0F;
    private static final float MAX_MICRO = 2.0F;

    private static final int MIN_FOCUSED_BLINK_INTERVAL = 120;
    private static final int MAX_FOCUSED_BLINK_INTERVAL = 200;
    private static final int MIN_BLINK_GAP = 8;
    private static final float BLINK_CLOSE_TICKS = 1.5F;
    private static final float BLINK_OPEN_TICKS = 3.0F;
    private static final float MIN_EVOKED_ANGLE = 15.0F;
    private static final float FULL_EVOKED_ANGLE = 33.0F;
    private static final float MAX_EVOKED_CHANCE = 0.95F;
    private static final int TURN_WINDOW = 5;
    private static final float MIN_TURN_ANGLE = 30.0F;
    private static final int TURN_BLINK_COOLDOWN = 10;
    private static final float MIN_SACCADE_FACTOR = 0.2F;
    private static final float MIN_BLINK_FACTOR = 0.2F;
    private static final int BURST_GAP = 5;

    private final Hunter hunter;
    private boolean initialized;
    private boolean wasStartled;
    private int age;
    private byte syncedSaccade;
    private int syncedEntity = HunterGaze.NO_ENTITY;
    private boolean syncedCentered = true;
    private int pendingSince = -1;

    private int aimEntity = HunterGaze.NO_ENTITY;
    private byte aimAnchor;
    private boolean aimCentered = true;
    private @Nullable Vec3 point;
    private @Nullable Vec3 pointO;
    private @Nullable Vec3 lastTarget;
    private boolean followedEntity;
    private int fixationStart;
    private float microYaw;
    private float microPitch;
    private int nextMicro;

    private float yaw;
    private float pitch;
    private float yawO;
    private float pitchO;
    private float inverseDistance;
    private float inverseDistanceO;
    private float lastHeadYaw;
    private float lastHeadPitch;
    private float lastRelativeYaw;

    private final float[] headHistory = new float[TURN_WINDOW];
    private int lastTurnBlink = Integer.MIN_VALUE / 2;
    private int blinkStart = Integer.MIN_VALUE / 2;
    private float blinkHold;
    private int nextBlink;

    public HunterEyes(Hunter hunter) {
        this.hunter = hunter;
    }

    public void tick() {
        this.age++;
        SynchedEntityData data = this.hunter.getEntityData();
        RandomSource random = this.hunter.getRandom();
        Vector3fc synced = data.get(Hunter.DATA_GAZE_POINT);
        Vec3 target = new Vec3(synced.x(), synced.y(), synced.z());
        byte saccade = data.get(Hunter.DATA_GAZE_SACCADE);
        int entity = data.get(Hunter.DATA_GAZE_ENTITY);
        byte flags = data.get(Hunter.DATA_GAZE_FLAGS);
        boolean centered = (flags & (HunterGaze.FLAG_CAPTURED | HunterGaze.FLAG_NONE)) != 0;

        if (!this.initialized) {
            this.initialized = true;
            this.yaw = this.yawO = this.lastHeadYaw = this.hunter.getYHeadRot();
            this.pitch = this.pitchO = this.lastHeadPitch = this.hunter.getXRot();
            for (int i = 0; i < TURN_WINDOW; i++) this.headHistory[i] = this.lastHeadYaw;
            remember(saccade, entity, centered);
            commit(target, entity, data.get(Hunter.DATA_GAZE_ANCHOR), centered, random, false);
        } else {
            boolean switched = saccade != this.syncedSaccade || entity != this.syncedEntity || centered != this.syncedCentered;
            remember(saccade, entity, centered);
            if (switched && this.pendingSince < 0) this.pendingSince = this.age;
            if (this.pendingSince >= 0 && this.age - this.pendingSince >= HOLD_TICKS) {
                this.pendingSince = -1;
                commit(target, entity, data.get(Hunter.DATA_GAZE_ANCHOR), centered, random, true);
            } else if (this.pendingSince < 0) {
                slide(target);
            }
        }
        this.followedEntity = aimEntity() != null;

        tickMicro(data, random);
        follow();
        tickBlinks(random, (flags & HunterGaze.FLAG_CAPTURED) != 0);
        this.lastRelativeYaw = state(1.0F).yaw();
        this.lastTarget = resolve(1.0F);
    }

    private void remember(byte saccade, int entity, boolean centered) {
        this.syncedSaccade = saccade;
        this.syncedEntity = entity;
        this.syncedCentered = centered;
    }

    private void commit(Vec3 target, int entity, byte anchor, boolean centered, RandomSource random, boolean evokeBlink) {
        this.aimEntity = entity;
        this.aimAnchor = anchor;
        this.aimCentered = centered;
        this.point = target;
        this.pointO = target;
        this.microYaw = 0.0F;
        this.microPitch = 0.0F;
        this.fixationStart = this.age;
        if (!evokeBlink) return;

        Vec3 aim = resolve(1.0F);
        Vec3 eye = this.hunter.getEyePosition();
        float aimYaw = aim == null ? this.hunter.getYHeadRot() : yawTo(eye, aim);
        float aimPitch = aim == null ? this.hunter.getXRot() : pitchTo(eye, aim);
        float amplitude = Mth.length(Mth.wrapDegrees(aimYaw - this.yaw), aimPitch - this.pitch);
        if (random.nextFloat() < evokedChance(amplitude)) evokedBlink(random);
    }

    private void slide(Vec3 target) {
        Vec3 from = this.followedEntity && aimEntity() == null ? this.lastTarget : this.point;
        this.pointO = from == null ? target : from;
        this.point = from == null ? target : from.add(target.subtract(from).scale(SLIDE_SHARE));
    }

    private void tickMicro(SynchedEntityData data, RandomSource random) {
        if (this.age - this.fixationStart < LONG_FIXATION || this.age < this.nextMicro) return;
        MindState mind = MindState.of(data.get(Hunter.DATA_GAZE_MIND));
        if (mind.drifts() && aimEntity() == null) {
            this.microYaw = Mth.nextFloat(random, -DRIFT_YAW, DRIFT_YAW);
            this.microPitch = Mth.nextFloat(random, -DRIFT_PITCH, DRIFT_PITCH);
            this.nextMicro = this.age + Mth.nextInt(random, mind.minDrift(), mind.maxDrift());
            return;
        }
        float saccades = Math.max(MIN_SACCADE_FACTOR, this.hunter.getExpressions().saccades());
        float angle = random.nextFloat() * Mth.TWO_PI;
        float size = Mth.nextFloat(random, MIN_MICRO, MAX_MICRO) * Math.min(1.0F, saccades);
        this.microYaw = Mth.cos(angle) * size;
        this.microPitch = Mth.sin(angle) * size;
        float alert = Mth.clamp(data.get(Hunter.DATA_GAZE_VIGILANCE) / VIGILANCE_STEPS, 0.0F, 1.0F);
        int minInterval = Math.round(Mth.lerp(alert, MIN_MICRO_INTERVAL, MIN_ALERT_MICRO_INTERVAL) / saccades);
        int maxInterval = Math.round(Mth.lerp(alert, MAX_MICRO_INTERVAL, MAX_ALERT_MICRO_INTERVAL) / saccades);
        this.nextMicro = this.age + Mth.nextInt(random, minInterval, maxInterval);
    }

    private void follow() {
        this.yawO = this.yaw;
        this.pitchO = this.pitch;
        this.inverseDistanceO = this.inverseDistance;
        float headYaw = this.hunter.getYHeadRot();
        float headPitch = this.hunter.getXRot();
        Vec3 aim = resolve(1.0F);
        if (this.pendingSince >= 0) {
            this.yaw = headYaw + Mth.wrapDegrees(this.yaw - this.lastHeadYaw);
            this.pitch = headPitch + this.pitch - this.lastHeadPitch;
        } else if (aim == null) {
            float relativeYaw = Mth.wrapDegrees(this.yaw - this.lastHeadYaw) * (1.0F - FOLLOW_SHARE);
            float relativePitch = (this.pitch - this.lastHeadPitch) * (1.0F - FOLLOW_SHARE);
            this.yaw = headYaw + relativeYaw;
            this.pitch = headPitch + relativePitch;
            this.inverseDistance *= 1.0F - FOLLOW_SHARE;
        } else {
            Vec3 eye = this.hunter.getEyePosition();
            this.yaw += Mth.wrapDegrees(yawTo(eye, aim) + this.microYaw - this.yaw) * FOLLOW_SHARE;
            this.pitch += (pitchTo(eye, aim) + this.microPitch - this.pitch) * FOLLOW_SHARE;
            float inverse = 1.0F / Math.max(MIN_DISTANCE, (float) eye.distanceTo(aim));
            this.inverseDistance += (inverse - this.inverseDistance) * FOLLOW_SHARE;
        }
        this.lastHeadYaw = headYaw;
        this.lastHeadPitch = headPitch;
    }

    private void tickBlinks(RandomSource random, boolean focused) {
        if (this.age >= this.nextBlink) blink(random, focused);
        if (this.age - this.blinkStart >= BURST_GAP && this.hunter.getExpressions().takeBlink()) startBlink(random);

        float headYaw = this.hunter.getYHeadRot();
        int slot = this.age % TURN_WINDOW;
        float turned = Math.abs(Mth.wrapDegrees(headYaw - this.headHistory[slot]));
        this.headHistory[slot] = headYaw;
        if (turned >= MIN_TURN_ANGLE && this.age - this.lastTurnBlink >= TURN_BLINK_COOLDOWN) {
            this.lastTurnBlink = this.age;
            if (random.nextFloat() < evokedChance(turned)) evokedBlink(random);
        }

        if (this.hunter.hurtTime > 0 && this.hunter.hurtTime == this.hunter.hurtDuration) startBlink(random);
        boolean startled = (this.hunter.getEntityData().get(Hunter.DATA_GAZE_FLAGS) & HunterGaze.FLAG_STARTLED) != 0;
        if (startled && !this.wasStartled) startBlink(random);
        this.wasStartled = startled;
    }

    private static float evokedChance(float amplitude) {
        return Mth.clamp((amplitude - MIN_EVOKED_ANGLE) / (FULL_EVOKED_ANGLE - MIN_EVOKED_ANGLE), 0.0F, 1.0F) * MAX_EVOKED_CHANCE;
    }

    private void evokedBlink(RandomSource random) {
        if (this.age - this.blinkStart < MIN_BLINK_GAP) return;
        startBlink(random);
        this.nextBlink = this.age + Mth.nextInt(random, mind().minBlink(), mind().maxBlink());
    }

    private void blink(RandomSource random, boolean focused) {
        MindState mind = mind();
        int interval = Mth.nextInt(random, mind.minBlink(), mind.maxBlink());
        if (isTired(mind)) interval = Math.round(interval * TIRED_INTERVAL_FACTOR);
        if (focused) interval = Math.max(interval, Mth.nextInt(random, MIN_FOCUSED_BLINK_INTERVAL, MAX_FOCUSED_BLINK_INTERVAL));
        interval = Math.round(interval / Math.max(MIN_BLINK_FACTOR, this.hunter.getExpressions().blinkRate()));
        this.nextBlink = this.age + interval;
        startBlink(random);
    }

    private boolean isTired(MindState mind) {
        return mind.isIdle() && this.hunter.level().isDarkOutside();
    }

    private MindState mind() {
        return MindState.of(this.hunter.getEntityData().get(Hunter.DATA_GAZE_MIND));
    }

    private void startBlink(RandomSource random) {
        if (this.hunter.getExpressions().blinkRate() < MIN_BLINK_FACTOR) return;
        if (this.age - this.blinkStart < BLINK_CLOSE_TICKS + this.blinkHold + BLINK_OPEN_TICKS) return;
        this.blinkStart = this.age;
        MindState mind = mind();
        this.blinkHold = Mth.nextFloat(random, mind.minBlinkHold(), mind.maxBlinkHold()) + (isTired(mind) ? TIRED_HOLD_BONUS : 0.0F);
    }

    private float blinkClosure(float partialTick) {
        float time = this.age - 1 + partialTick - this.blinkStart;
        if (time <= 0.0F) return 0.0F;
        if (time < BLINK_CLOSE_TICKS) return smooth(time / BLINK_CLOSE_TICKS);
        time -= BLINK_CLOSE_TICKS;
        if (time < this.blinkHold) return 1.0F;
        time -= this.blinkHold;
        return time < BLINK_OPEN_TICKS ? 1.0F - smooth(time / BLINK_OPEN_TICKS) : 0.0F;
    }

    private static float smooth(float x) {
        return x * x * (3.0F - 2.0F * x);
    }

    public State state(float partialTick) {
        float blink = blinkClosure(partialTick) * Math.min(1.0F, this.hunter.getExpressions().blinkRate() / MIN_BLINK_FACTOR);
        float headYaw = Mth.rotLerp(partialTick, this.hunter.yHeadRotO, this.hunter.yHeadRot);
        float headPitch = Mth.lerp(partialTick, this.hunter.xRotO, this.hunter.getXRot());
        float yaw = Mth.wrapDegrees(Mth.rotLerp(partialTick, this.yawO, this.yaw) - headYaw);
        if (Math.abs(yaw) > BEHIND_ANGLE && this.lastRelativeYaw != 0.0F) yaw = Math.copySign(Math.abs(yaw), this.lastRelativeYaw);
        float pitch = Mth.lerp(partialTick, this.pitchO, this.pitch) - headPitch;
        float inverse = Mth.lerp(partialTick, this.inverseDistanceO, this.inverseDistance);
        float distance = inverse > 1.0E-3F ? 1.0F / inverse : Float.POSITIVE_INFINITY;
        return new State(clampYaw(yaw), clampPitch(pitch), blink, distance);
    }

    private @Nullable Vec3 resolve(float partialTick) {
        if (this.aimCentered) return null;
        Entity entity = aimEntity();
        if (entity != null) return GazeAnchor.byId(this.aimAnchor).resolve(entity, partialTick);
        if (this.point == null || this.pointO == null) return null;
        return this.pointO.lerp(this.point, partialTick);
    }

    private @Nullable Entity aimEntity() {
        return this.aimEntity == HunterGaze.NO_ENTITY ? null : this.hunter.level().getEntity(this.aimEntity);
    }

    public static float yawTo(Vec3 from, Vec3 to) {
        return (float) (Mth.atan2(to.z - from.z, to.x - from.x) * Mth.RAD_TO_DEG) - 90.0F;
    }

    public static float pitchTo(Vec3 from, Vec3 to) {
        double dx = to.x - from.x;
        double dz = to.z - from.z;
        return (float) -(Mth.atan2(to.y - from.y, Math.sqrt(dx * dx + dz * dz)) * Mth.RAD_TO_DEG);
    }

    public static float clampYaw(float yaw) {
        return Mth.clamp(yaw, -MAX_YAW, MAX_YAW);
    }

    public static float clampPitch(float pitch) {
        return Mth.clamp(pitch, -MAX_UP, MAX_DOWN);
    }

    public record State(float yaw, float pitch, float blink, float distance) {

        public boolean closed() {
            return this.blink >= 0.5F;
        }

        public float x() {
            return this.yaw / MAX_YAW;
        }

        public float y() {
            return this.pitch < 0.0F ? this.pitch / MAX_UP : this.pitch / MAX_DOWN;
        }
    }
}
