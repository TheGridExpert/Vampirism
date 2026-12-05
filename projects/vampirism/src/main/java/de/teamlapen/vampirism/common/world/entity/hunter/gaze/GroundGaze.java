package de.teamlapen.vampirism.common.world.entity.hunter.gaze;

import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

public class GroundGaze {

    private static final int ANALYSIS_INTERVAL = 10;
    private static final int SHARE_WINDOW = 200;
    private static final int LOOK_EXPIRY = 40;
    private static final int STAGE_MEMORY = 1200;
    private static final double COMBAT_CHANCE = 0.5D;

    private static final double FLAT_LIMIT = 0.03D;
    private static final double CLIMB_LIMIT = 0.15D;
    private static final double DESCENT_LIMIT = 0.30D;
    private static final float FLAT_HEAD_DOWN = 10.0F;
    private static final float HEAD_DOWN = 15.0F;
    private static final int MIN_FLAT_COOLDOWN = 200;
    private static final int MAX_FLAT_COOLDOWN = 300;

    private static final PathGaze.Ahead FLAT_AHEAD = new PathGaze.Ahead(50.0D, 8.0D, 16.0D, 1.2D, null);
    private static final PathGaze.Ahead ASCENT_AHEAD = new PathGaze.Ahead(30.0D, 4.0D, 8.0D, 1.0D, null);
    private static final PathGaze.Ahead DESCENT_AHEAD = new PathGaze.Ahead(30.0D, 3.0D, 6.0D, 0.0D, null);
    private static final PathGaze.Ahead ROUGH_AHEAD = new PathGaze.Ahead(30.0D, 6.0D, 10.0D, 0.5D, null);
    private static final double LADDER_EXIT_HEIGHT = 1.0D;

    private static final double STEP_NEAR = 1.5D;
    private static final double STEP_FAR = 2.5D;
    private static final double STEP_CHANCE = 0.4D;
    private static final int MIN_STEP_TICKS = 4;
    private static final int MAX_STEP_TICKS = 6;

    private static final double CLIMB_ASSESS_NEAR = 6.0D;
    private static final double CLIMB_ASSESS_FAR = 10.0D;
    private static final double LONG_CLIMB = 4.0D;
    private static final int MIN_ASSESS_PART = 8;
    private static final int MAX_ASSESS_PART = 15;
    private static final int MIN_CLIMB_ASSESS = 15;
    private static final int MAX_CLIMB_ASSESS = 30;
    private static final double FIRST_STEP_NEAR = 0.5D;
    private static final double FIRST_STEP_FAR = 3.0D;
    private static final int MIN_FIRST_STEP = 6;
    private static final int MAX_FIRST_STEP = 10;
    private static final double TOP_BEFORE = 0.5D;
    private static final double TOP_AFTER = 2.0D;
    private static final int MIN_TOP = 15;
    private static final int MAX_TOP = 25;
    private static final float MIN_TOP_ANGLE = 30.0F;
    private static final float MAX_TOP_ANGLE = 60.0F;
    private static final double TOP_LOOK_DISTANCE = 8.0D;
    private static final int VISIBILITY_STEPS = 2;

    private static final double DESCENT_ASSESS_NEAR = 4.0D;
    private static final double DESCENT_ASSESS_FAR = 6.0D;
    private static final int MIN_DESCENT_ASSESS = 10;
    private static final int MAX_DESCENT_ASSESS = 20;
    private static final double EDGE_NEAR = 0.3D;
    private static final double EDGE_FAR = 2.0D;
    private static final int MIN_EDGE = 6;
    private static final int MAX_EDGE = 12;

    private static final int MIN_GLANCE = 5;
    private static final int MAX_GLANCE = 8;
    private static final int MIN_CLIMB_INTERVAL = 40;
    private static final int MAX_CLIMB_INTERVAL = 80;
    private static final int MIN_DESCENT_INTERVAL = 30;
    private static final int MAX_DESCENT_INTERVAL = 60;
    private static final int MIN_ROUGH_INTERVAL = 60;
    private static final int MAX_ROUGH_INTERVAL = 120;
    private static final int MIN_EDGE_INTERVAL = 60;
    private static final int MAX_EDGE_INTERVAL = 100;

    private static final double BEHIND_DISTANCE_SQR = 2.25D;
    private static final double LOOK_LIFT = 0.5D;
    private static final double BOTTOM_LIFT = 0.2D;

    public enum Stage {
        STEP, ASSESS, FIRST_STEP, TOP, EDGE
    }

    public record Look(GazeInterest interest, int ticks, boolean mandatory, long expires) {
    }

    private record StageKey(PathTerrain.Type type, long origin, Stage stage) {
    }

    private final Hunter hunter;
    private final boolean[] feetTicks = new boolean[SHARE_WINDOW];
    private final Map<StageKey, Long> done = new HashMap<>();
    private final Deque<Look> queue = new ArrayDeque<>();
    private @Nullable PathTerrain terrain;
    private long nextAnalysis;
    private int feetIndex;
    private int feetCount;
    private double progress;
    private long nextFlatFeet;
    private @Nullable BlockPos slopeOrigin;
    private long nextSlopeLook;
    private @Nullable BlockPos edgeOrigin;
    private long nextEdgeLook;
    private String lastStage = "none";

    public GroundGaze(Hunter hunter) {
        this.hunter = hunter;
    }

    public void tick(long now, boolean lookingAtFeet, PathGaze.@Nullable View view, boolean fighting, boolean fleeing) {
        if (this.feetTicks[this.feetIndex]) this.feetCount--;
        this.feetTicks[this.feetIndex] = lookingAtFeet;
        if (lookingAtFeet) this.feetCount++;
        this.feetIndex = (this.feetIndex + 1) % SHARE_WINDOW;
        if (now % STAGE_MEMORY == 0) this.done.values().removeIf(until -> until <= now);

        Path path = this.hunter.getNavigation().getPath();
        if (path == null || path.isDone()) {
            this.terrain = null;
            this.queue.clear();
            return;
        }
        if (this.terrain == null || !this.terrain.isFor(path) || now >= this.nextAnalysis) {
            this.terrain = PathTerrain.analyze(this.hunter);
            this.nextAnalysis = now + ANALYSIS_INTERVAL;
        }
        PathTerrain terrain = this.terrain;
        if (terrain == null) return;
        this.progress = terrain.progress(this.hunter);
        this.queue.removeIf(look -> look.expires() < now);
        for (PathTerrain.Segment segment : terrain.segments()) {
            switch (segment.type()) {
                case STEP -> step(terrain, segment, now, fighting, fleeing);
                case ASCENT -> {
                    if (segment.leap()) descent(terrain, segment, now, fighting, fleeing);
                    else ascent(terrain, segment, now, fighting, fleeing);
                }
                case DESCENT -> descent(terrain, segment, now, fighting, fleeing);
                default -> {
                }
            }
        }
        slopeGlances(terrain, now, view, fighting, fleeing);
        edgeGlances(terrain, now, fighting, fleeing);
    }

    private void step(PathTerrain terrain, PathTerrain.Segment segment, long now, boolean fighting, boolean fleeing) {
        double distance = terrain.distance(segment.to()) - this.progress;
        if (distance < STEP_NEAR || distance > STEP_FAR || !once(segment, Stage.STEP, now)) return;
        double chance = fighting ? STEP_CHANCE * COMBAT_CHANCE : STEP_CHANCE;
        if (fleeing || feetShare() >= limit() || this.hunter.getRandom().nextDouble() >= chance) return;
        enqueue(GazeInterest.at(GazeKind.FEET, terrain.floor(segment.to())), ticks(MIN_STEP_TICKS, MAX_STEP_TICKS), false, now, "step");
    }

    private void ascent(PathTerrain terrain, PathTerrain.Segment segment, long now, boolean fighting, boolean fleeing) {
        double start = terrain.distance(segment.from()) - this.progress;
        if (start >= CLIMB_ASSESS_NEAR && start <= CLIMB_ASSESS_FAR && once(segment, Stage.ASSESS, now) && !fleeing) {
            if (segment.ladder()) {
                Vec3 bottom = terrain.floor(segment.from()).add(0.0D, BOTTOM_LIFT, 0.0D);
                Vec3 top = terrain.floor(segment.to()).add(0.0D, LOOK_LIFT, 0.0D);
                enqueue(GazeInterest.sweep(GazeKind.TRAIL, bottom, top, segment.origin()), assess(MIN_CLIMB_ASSESS, MAX_CLIMB_ASSESS, fighting), false, now, "ascent: assess");
            } else {
                Vec3 top = farthestVisible(terrain, segment.from(), segment.peak());
                if (terrain.distance(segment.peak()) - terrain.distance(segment.from()) > LONG_CLIMB) {
                    Vec3 base = terrain.floor(segment.from() + 1).add(0.0D, LOOK_LIFT, 0.0D);
                    enqueue(GazeInterest.at(GazeKind.TRAIL, base), assess(MIN_ASSESS_PART, MAX_ASSESS_PART, fighting), false, now, "ascent: assess");
                    enqueue(GazeInterest.at(GazeKind.TRAIL, top), assess(MIN_ASSESS_PART, MAX_ASSESS_PART, fighting), false, now, "ascent: assess");
                } else {
                    enqueue(GazeInterest.at(GazeKind.TRAIL, top), assess(MIN_CLIMB_ASSESS, MAX_CLIMB_ASSESS, fighting), false, now, "ascent: assess");
                }
            }
        }
        if (start >= FIRST_STEP_NEAR && start <= FIRST_STEP_FAR && once(segment, Stage.FIRST_STEP, now)) {
            Vec3 point = segment.ladder() ? terrain.floor(segment.from()).add(0.0D, BOTTOM_LIFT, 0.0D) : terrain.floor(segment.from() + 1);
            enqueue(GazeInterest.at(GazeKind.FEET, point), ticks(MIN_FIRST_STEP, MAX_FIRST_STEP), true, now, "ascent: first step");
        }
        double top = terrain.distance(segment.peak()) - this.progress;
        if (top <= TOP_BEFORE && top >= -TOP_AFTER && once(segment, Stage.TOP, now) && !fleeing) {
            GazeInterest look = segment.ladder()
                    ? GazeInterest.at(GazeKind.TRAIL, terrain.floor(segment.peak() + 1).add(0.0D, BOTTOM_LIFT, 0.0D))
                    : lookAround();
            enqueue(look, ticks(MIN_TOP, MAX_TOP), false, now, "ascent: top");
        }
    }

    private void descent(PathTerrain terrain, PathTerrain.Segment segment, long now, boolean fighting, boolean fleeing) {
        double start = terrain.distance(segment.from()) - this.progress;
        boolean mandatory = segment.leap() || segment.drop();
        double near = mandatory ? EDGE_FAR : DESCENT_ASSESS_NEAR;
        String name = segment.type() == PathTerrain.Type.ASCENT ? "leap" : "descent";
        if (start >= near && start <= DESCENT_ASSESS_FAR && once(segment, Stage.ASSESS, now) && (mandatory || !fleeing)) {
            Vec3 bottom = terrain.floor(segment.peak()).add(0.0D, BOTTOM_LIFT, 0.0D);
            enqueue(GazeInterest.at(GazeKind.TRAIL, bottom), assess(MIN_DESCENT_ASSESS, MAX_DESCENT_ASSESS, fighting), mandatory, now, name + ": assess");
        }
        if (start >= EDGE_NEAR && start <= EDGE_FAR && once(segment, Stage.EDGE, now)) {
            Vec3 lip = terrain.lip(segment.from());
            Vec3 below = segment.leap() ? terrain.gapBottom(segment.from()) : terrain.floor(segment.from() + 1);
            enqueue(GazeInterest.sweep(GazeKind.FEET, lip, below, segment.origin()), ticks(MIN_EDGE, MAX_EDGE), true, now, name + ": edge");
        }
    }

    private void slopeGlances(PathTerrain terrain, long now, PathGaze.@Nullable View view, boolean fighting, boolean fleeing) {
        PathTerrain.Segment slope = terrain.slopeAt(this.progress);
        BlockPos origin = slope != null ? slope.origin() : null;
        if (!Objects.equals(origin, this.slopeOrigin)) {
            this.slopeOrigin = origin;
            if (slope != null) this.nextSlopeLook = now + firstDelay(minInterval(slope), maxInterval(slope));
        }
        if (slope == null || !hasGlances(slope) || now < this.nextSlopeLook) return;
        this.nextSlopeLook = now + ticks(minInterval(slope), maxInterval(slope));
        if (view == null || view.feet() == null || !allowOptionalFeet(fighting, fleeing)) return;
        enqueue(GazeInterest.at(GazeKind.FEET, view.feet()), ticks(MIN_GLANCE, MAX_GLANCE), false, now, slope.type().name().toLowerCase(Locale.ROOT) + ": glance");
    }

    private void edgeGlances(PathTerrain terrain, long now, boolean fighting, boolean fleeing) {
        PathTerrain.Segment edge = terrain.edgeAt(this.progress);
        BlockPos origin = edge != null ? edge.origin() : null;
        if (!Objects.equals(origin, this.edgeOrigin)) {
            this.edgeOrigin = origin;
            if (edge != null) this.nextEdgeLook = now + firstDelay(MIN_EDGE_INTERVAL, MAX_EDGE_INTERVAL);
        }
        if (edge == null || now < this.nextEdgeLook) return;
        this.nextEdgeLook = now + ticks(MIN_EDGE_INTERVAL, MAX_EDGE_INTERVAL);
        Vec3 point = nearestEdge(terrain, edge);
        if (point == null || !allowOptionalFeet(fighting, fleeing)) return;
        enqueue(GazeInterest.at(GazeKind.FEET, point), ticks(MIN_GLANCE, MAX_GLANCE), false, now, "edge: glance");
    }

    private @Nullable Vec3 nearestEdge(PathTerrain terrain, PathTerrain.Segment edge) {
        for (int i = edge.from(); i <= edge.to(); i++) {
            if (terrain.distance(i) >= this.progress - 0.5D && terrain.edge(i) != null) return terrain.edge(i);
        }
        return terrain.edge(edge.to());
    }

    private static boolean hasGlances(PathTerrain.Segment slope) {
        return switch (slope.type()) {
            case ASCENT -> slope.rough() && !slope.ladder() && !slope.leap();
            case DESCENT -> !slope.ladder() && !slope.leap() && !slope.drop();
            case ROUGH -> true;
            default -> false;
        };
    }

    private static int minInterval(PathTerrain.Segment slope) {
        return switch (slope.type()) {
            case ASCENT -> MIN_CLIMB_INTERVAL;
            case DESCENT -> MIN_DESCENT_INTERVAL;
            default -> MIN_ROUGH_INTERVAL;
        };
    }

    private static int maxInterval(PathTerrain.Segment slope) {
        return switch (slope.type()) {
            case ASCENT -> MAX_CLIMB_INTERVAL;
            case DESCENT -> MAX_DESCENT_INTERVAL;
            default -> MAX_ROUGH_INTERVAL;
        };
    }

    private boolean allowOptionalFeet(boolean fighting, boolean fleeing) {
        if (fleeing || feetShare() >= limit()) return false;
        return !fighting || this.hunter.getRandom().nextDouble() < COMBAT_CHANCE;
    }

    private Vec3 farthestVisible(PathTerrain terrain, int from, int peak) {
        Vec3 top = terrain.floor(peak).add(0.0D, LOOK_LIFT, 0.0D);
        if (PathGaze.canSee(this.hunter, top)) return top;
        int visible = from;
        int hidden = peak;
        for (int step = 0; step < VISIBILITY_STEPS && hidden - visible > 1; step++) {
            int middle = (visible + hidden) >>> 1;
            if (PathGaze.canSee(this.hunter, terrain.floor(middle).add(0.0D, LOOK_LIFT, 0.0D))) {
                visible = middle;
            } else {
                hidden = middle;
            }
        }
        return terrain.floor(visible).add(0.0D, LOOK_LIFT, 0.0D);
    }

    private GazeInterest lookAround() {
        RandomSource random = this.hunter.getRandom();
        float side = random.nextBoolean() ? 1.0F : -1.0F;
        float yaw = this.hunter.yBodyRot + side * Mth.nextFloat(random, MIN_TOP_ANGLE, MAX_TOP_ANGLE);
        Vec3 point = this.hunter.getEyePosition().add(Vec3.directionFromRotation(0.0F, yaw).scale(TOP_LOOK_DISTANCE));
        return GazeInterest.at(GazeKind.LOOK_AROUND, point).withKey(GazeKind.LOOK_AROUND);
    }

    private boolean once(PathTerrain.Segment segment, Stage stage, long now) {
        StageKey key = new StageKey(segment.type(), segment.origin().asLong(), stage);
        Long until = this.done.get(key);
        if (until != null && until > now) return false;
        this.done.put(key, now + STAGE_MEMORY);
        return true;
    }

    private void enqueue(GazeInterest interest, int ticks, boolean mandatory, long now, String stage) {
        this.queue.add(new Look(interest, ticks, mandatory, now + LOOK_EXPIRY));
        this.lastStage = stage;
    }

    private int ticks(int min, int max) {
        return Mth.nextInt(this.hunter.getRandom(), min, max);
    }

    private int assess(int min, int max, boolean fighting) {
        int ticks = ticks(min, max);
        return fighting ? Math.max(1, ticks / 2) : ticks;
    }

    private long firstDelay(int min, int max) {
        return Mth.nextInt(this.hunter.getRandom(), min / 2, max);
    }

    public @Nullable Look poll() {
        while (!this.queue.isEmpty()) {
            Look look = this.queue.poll();
            if (!isBehind(look.interest().pointAt(0.0D))) return look;
        }
        return null;
    }

    private boolean isBehind(Vec3 point) {
        Vec3 offset = point.subtract(this.hunter.position());
        if (offset.horizontalDistanceSqr() < BEHIND_DISTANCE_SQR) return false;
        Vec3 forward = Vec3.directionFromRotation(0.0F, this.hunter.yBodyRot);
        return offset.x * forward.x + offset.z * forward.z < 0.0D;
    }

    public boolean allowsFlatFeet(long now, boolean fleeing) {
        return !fleeing && this.terrain != null && currentType() == PathTerrain.Type.FLAT && now >= this.nextFlatFeet && feetShare() < FLAT_LIMIT;
    }

    public void flatFeetStarted(long now) {
        this.nextFlatFeet = now + ticks(MIN_FLAT_COOLDOWN, MAX_FLAT_COOLDOWN);
    }

    public PathGaze.Ahead ahead() {
        PathTerrain terrain = this.terrain;
        PathTerrain.Segment slope = terrain != null ? terrain.slopeAt(this.progress) : null;
        if (slope == null) return FLAT_AHEAD;
        if (slope.ladder() && slope.type() == PathTerrain.Type.ASCENT) {
            Vec3 exit = terrain.floor(slope.to()).add(0.0D, LADDER_EXIT_HEIGHT, 0.0D);
            return new PathGaze.Ahead(ASCENT_AHEAD.ticks(), ASCENT_AHEAD.min(), ASCENT_AHEAD.max(), ASCENT_AHEAD.height(), exit);
        }
        return switch (slope.type()) {
            case ASCENT -> ASCENT_AHEAD;
            case DESCENT -> DESCENT_AHEAD;
            case ROUGH -> ROUGH_AHEAD;
            default -> FLAT_AHEAD;
        };
    }

    public float headDownLimit() {
        return currentType() == PathTerrain.Type.FLAT ? FLAT_HEAD_DOWN : HEAD_DOWN;
    }

    public PathTerrain.Type currentType() {
        PathTerrain terrain = this.terrain;
        PathTerrain.Segment slope = terrain != null ? terrain.slopeAt(this.progress) : null;
        return slope != null ? slope.type() : PathTerrain.Type.FLAT;
    }

    public double limit() {
        return switch (currentType()) {
            case ASCENT, ROUGH -> CLIMB_LIMIT;
            case DESCENT -> DESCENT_LIMIT;
            default -> FLAT_LIMIT;
        };
    }

    public double feetShare() {
        return this.feetCount / (double) SHARE_WINDOW;
    }

    public @Nullable PathTerrain terrain() {
        return this.terrain;
    }

    public String lastStage() {
        return this.lastStage;
    }
}
