package de.teamlapen.vampirism.common.world.entity.hunter.hearing;

import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

public class HeardSource {

    public static final int NO_WALLS = Integer.MIN_VALUE;
    private static final long NEVER = Long.MIN_VALUE / 2;
    private static final double POSITION_HALF_LIFE = 20.0D;
    private static final double MIN_ERROR = 0.3D;
    private static final int KIND_HOLD_TICKS = 40;
    private static final int WALLS_REUSE_TICKS = 40;
    private static final double WALLS_REUSE_DISTANCE_SQR = 1.5D * 1.5D;
    private static final int NOTIFY_INTERVAL = 60;

    private SoundKind kind;
    private NoiseMaker who;
    private Vec3 position;
    private double weight;
    private int hits;
    private final long firstTime;
    private long lastTime;
    private long kindTime;
    private @Nullable Entity emitter;
    private Concern concern = Concern.NONE;
    private boolean handled;
    private final Map<Hunter, Hearer> hearers = new LinkedHashMap<>();

    HeardSource(HeardMark mark, long now) {
        this.kind = mark.kind();
        this.who = mark.who();
        this.position = mark.estimate();
        this.weight = weightOf(mark);
        this.hits = 1;
        this.firstTime = now;
        this.lastTime = now;
        this.kindTime = now;
        this.emitter = mark.emitter();
    }

    void merge(HeardMark mark, long now) {
        double decay = Math.pow(0.5D, (now - this.lastTime) / POSITION_HALF_LIFE);
        double previous = this.weight * decay;
        double added = weightOf(mark);
        this.position = this.position.scale(previous).add(mark.estimate().scale(added)).scale(1.0D / (previous + added));
        this.weight = previous + added;
        this.hits++;
        this.lastTime = now;
        if (mark.kind().priority() >= this.kind.priority() || now - this.kindTime > KIND_HOLD_TICKS) {
            this.kind = mark.kind();
            this.kindTime = now;
        }
        if (mark.who() != NoiseMaker.UNKNOWN) this.who = mark.who();
        if (mark.emitter() != null) this.emitter = mark.emitter();
    }

    void heardBy(Hunter hunter, HeardMark mark, long now) {
        Hearer previous = this.hearers.get(hunter);
        long notified = previous != null ? previous.notified() : NEVER;
        this.hearers.put(hunter, new Hearer(now, mark.walls(), mark.origin(), notified));
    }

    int wallsFor(Hunter hunter, Vec3 origin, long now) {
        Hearer hearer = this.hearers.get(hunter);
        if (hearer == null || now - hearer.time() > WALLS_REUSE_TICKS) return NO_WALLS;
        return hearer.origin().distanceToSqr(origin) <= WALLS_REUSE_DISTANCE_SQR ? hearer.walls() : NO_WALLS;
    }

    public boolean tryNotify(Hunter hunter, long now, boolean urgent) {
        Hearer hearer = this.hearers.get(hunter);
        if (hearer == null) return false;
        if (!urgent && now - hearer.notified() < NOTIFY_INTERVAL) return false;
        this.hearers.put(hunter, new Hearer(hearer.time(), hearer.walls(), hearer.origin(), now));
        return true;
    }

    void raiseConcern(Concern concern) {
        if (concern.ordinal() > this.concern.ordinal()) this.concern = concern;
    }

    private static double weightOf(HeardMark mark) {
        double error = Math.max(MIN_ERROR, mark.error());
        return 1.0D / (error * error);
    }

    public SoundKind kind() {
        return this.kind;
    }

    public NoiseMaker who() {
        return this.who;
    }

    public Vec3 position() {
        return this.position;
    }

    public double error() {
        return Math.max(MIN_ERROR, Math.sqrt(1.0D / this.weight));
    }

    public int hits() {
        return this.hits;
    }

    public long firstTime() {
        return this.firstTime;
    }

    public long lastTime() {
        return this.lastTime;
    }

    public @Nullable Entity emitter() {
        return this.emitter;
    }

    public Concern concern() {
        return this.concern;
    }

    public boolean isHandled() {
        return this.handled;
    }

    public void markHandled() {
        this.handled = true;
    }

    public Map<Hunter, Hearer> hearers() {
        return Collections.unmodifiableMap(this.hearers);
    }

    public boolean isHostile() {
        return this.who.isHostile() || this.kind == SoundKind.HISS || this.kind == SoundKind.ROAR;
    }

    public record Hearer(long time, int walls, Vec3 origin, long notified) {
    }
}
