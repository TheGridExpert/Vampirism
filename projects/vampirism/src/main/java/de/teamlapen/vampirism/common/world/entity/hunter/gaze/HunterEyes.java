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
    private static final int MIN_SACCADE_TICKS = 1;
    private static final int MAX_SACCADE_TICKS = 2;
    private static final float BLINK_SACCADE = 40.0F;
    private static final int MIN_BLINK_INTERVAL = 60;
    private static final int MAX_BLINK_INTERVAL = 120;
    private static final float BLINK_CLOSE_TICKS = 1.5F;
    private static final float MIN_BLINK_HOLD = 0.5F;
    private static final float MAX_BLINK_HOLD = 1.5F;
    private static final float BLINK_OPEN_TICKS = 3.0F;
    private static final int LONG_FIXATION = 20;
    private static final int MIN_MICRO_INTERVAL = 10;
    private static final int MAX_MICRO_INTERVAL = 30;
    private static final int MIN_ALERT_MICRO_INTERVAL = 6;
    private static final int MAX_ALERT_MICRO_INTERVAL = 15;
    private static final float VIGILANCE_STEPS = 20.0F;
    private static final float MIN_MICRO = 1.0F;
    private static final float MAX_MICRO = 2.0F;

    private final Hunter hunter;
    private int age;
    private byte saccade;
    private int saccadeStart;
    private int saccadeTicks = MIN_SACCADE_TICKS;
    private float fromYaw;
    private float fromPitch;
    private float lastYaw;
    private float lastPitch;
    private @Nullable Vec3 point;
    private @Nullable Vec3 pointO;
    private @Nullable Vec3 lastTarget;
    private boolean followedEntity;
    private float microYaw;
    private float microPitch;
    private int nextMicro;
    private int blinkStart = Integer.MIN_VALUE / 2;
    private float blinkHold;
    private int nextBlink;

    public HunterEyes(Hunter hunter) {
        this.hunter = hunter;
    }

    public void tick() {
        this.age++;
        SynchedEntityData data = this.hunter.getEntityData();
        Vector3fc synced = data.get(Hunter.DATA_GAZE_POINT);
        Vec3 target = new Vec3(synced.x(), synced.y(), synced.z());
        Entity entity = gazeEntity();
        RandomSource random = this.hunter.getRandom();

        byte saccade = data.get(Hunter.DATA_GAZE_SACCADE);
        if (saccade != this.saccade) {
            this.saccade = saccade;
            this.fromYaw = this.lastYaw;
            this.fromPitch = this.lastPitch;
            this.saccadeStart = this.age;
            this.saccadeTicks = Mth.nextInt(random, MIN_SACCADE_TICKS, MAX_SACCADE_TICKS);
            this.point = target;
            this.pointO = target;
            this.microYaw = 0.0F;
            this.microPitch = 0.0F;
            State next = compute(1.0F, false);
            if (Mth.length(next.yaw() - this.fromYaw, next.pitch() - this.fromPitch) > BLINK_SACCADE) blink(random);
        } else {
            Vec3 from = this.followedEntity && entity == null ? this.lastTarget : this.point;
            this.pointO = from == null ? target : from;
            this.point = from == null ? target : from.add(target.subtract(from).scale(SLIDE_SHARE));
        }
        this.followedEntity = entity != null;

        if (this.age >= this.nextBlink) blink(random);
        if (this.age - this.saccadeStart >= LONG_FIXATION && this.age >= this.nextMicro) {
            float angle = random.nextFloat() * Mth.TWO_PI;
            float size = Mth.nextFloat(random, MIN_MICRO, MAX_MICRO);
            this.microYaw = Mth.cos(angle) * size;
            this.microPitch = Mth.sin(angle) * size;
            float alert = Mth.clamp(data.get(Hunter.DATA_GAZE_VIGILANCE) / VIGILANCE_STEPS, 0.0F, 1.0F);
            int minInterval = Math.round(Mth.lerp(alert, MIN_MICRO_INTERVAL, MIN_ALERT_MICRO_INTERVAL));
            int maxInterval = Math.round(Mth.lerp(alert, MAX_MICRO_INTERVAL, MAX_ALERT_MICRO_INTERVAL));
            this.nextMicro = this.age + Mth.nextInt(random, minInterval, maxInterval);
        }

        State now = compute(1.0F, true);
        this.lastYaw = now.yaw();
        this.lastPitch = now.pitch();
        this.lastTarget = resolve(1.0F);
    }

    private void blink(RandomSource random) {
        this.nextBlink = this.age + Mth.nextInt(random, MIN_BLINK_INTERVAL, MAX_BLINK_INTERVAL);
        if (this.age - this.blinkStart < BLINK_CLOSE_TICKS + this.blinkHold + BLINK_OPEN_TICKS) return;
        this.blinkStart = this.age;
        this.blinkHold = Mth.nextFloat(random, MIN_BLINK_HOLD, MAX_BLINK_HOLD);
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
        return compute(partialTick, true);
    }

    private State compute(float partialTick, boolean animated) {
        float blink = blinkClosure(partialTick);
        byte flags = this.hunter.getEntityData().get(Hunter.DATA_GAZE_FLAGS);
        Vec3 target = resolve(partialTick);
        if ((flags & (HunterGaze.FLAG_CAPTURED | HunterGaze.FLAG_NONE)) != 0 || target == null) return new State(0.0F, 0.0F, blink, Float.POSITIVE_INFINITY);

        Vec3 eye = this.hunter.getEyePosition(partialTick);
        float yaw = Mth.wrapDegrees(yawTo(eye, target) - Mth.rotLerp(partialTick, this.hunter.yHeadRotO, this.hunter.yHeadRot));
        float pitch = pitchTo(eye, target) - Mth.lerp(partialTick, this.hunter.xRotO, this.hunter.getXRot());
        if (animated) {
            float progress = (this.age - this.saccadeStart + partialTick) / this.saccadeTicks;
            if (progress < 1.0F) {
                yaw = Mth.lerp(progress, this.fromYaw, yaw);
                pitch = Mth.lerp(progress, this.fromPitch, pitch);
            }
            yaw += this.microYaw;
            pitch += this.microPitch;
        }
        return new State(clampYaw(yaw), clampPitch(pitch), blink, (float) eye.distanceTo(target));
    }

    private @Nullable Vec3 resolve(float partialTick) {
        Entity entity = gazeEntity();
        if (entity != null) return GazeAnchor.byId(this.hunter.getEntityData().get(Hunter.DATA_GAZE_ANCHOR)).resolve(entity, partialTick);
        if (this.point == null || this.pointO == null) return null;
        return this.pointO.lerp(this.point, partialTick);
    }

    private @Nullable Entity gazeEntity() {
        int id = this.hunter.getEntityData().get(Hunter.DATA_GAZE_ENTITY);
        return id == HunterGaze.NO_ENTITY ? null : this.hunter.level().getEntity(id);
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
