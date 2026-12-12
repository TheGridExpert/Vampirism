package de.teamlapen.vampirism.common.world.entity.hunter.gaze;

import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.Arrays;

public class GazeSectors {

    public static final int COUNT = 8;
    public static final float WIDTH = 360.0F / COUNT;

    private static final double RANGE = 16.0D;
    private static final double WALL_GAP = 0.3D;
    private static final double BEHIND_FACTOR = 2.0D;
    private static final double FLANK_FACTOR = 1.5D;
    private static final double WATCH_FACTOR = 2.0D;
    private static final double AHEAD_FACTOR = 0.5D;
    private static final float FLANK_MIN = 45.0F;
    private static final float FLANK_MAX = 135.0F;
    private static final double CLOSED_DEPTH = 3.0D;
    private static final double MIN_OPENNESS = 0.2D;
    private static final long DEPTH_TTL = 40L;
    private static final float[] PROBE_OFFSETS = {-18.0F, -9.0F, 0.0F, 9.0F, 18.0F};
    private static final double EDGE_WEIGHT = 0.5D;

    private final long[] lastLook = new long[COUNT];
    private final double[] depths = new double[COUNT];
    private @Nullable BlockPos depthPos;
    private long depthTime;
    private boolean initialized;

    public void record(float yaw, long now) {
        if (!this.initialized) {
            Arrays.fill(this.lastLook, now);
            this.initialized = true;
        }
        this.lastLook[index(yaw)] = now;
    }

    public @Nullable GazeInterest pick(Entity viewer, long now, @Nullable Float moveYaw, boolean fleeing, @Nullable Float frontYaw, @Nullable Float watchYaw, @Nullable Float rearYaw) {
        if (!this.initialized) return null;
        refreshDepths(viewer, now);
        int best = -1;
        double bestScore = 0.0D;
        for (int i = 0; i < COUNT; i++) {
            if (rearYaw != null && !isNear(i, rearYaw) && (watchYaw == null || !isNear(i, watchYaw))) continue;
            if (this.depths[i] < CLOSED_DEPTH) {
                this.lastLook[i] = now;
                continue;
            }
            double openness = Mth.clamp(this.depths[i] / RANGE, MIN_OPENNESS, 1.0D);
            double score = (now - this.lastLook[i]) * openness * factor(i, moveYaw, fleeing, frontYaw, watchYaw);
            if (score > bestScore) {
                bestScore = score;
                best = i;
            }
        }
        if (best < 0) return null;
        return GazeInterest.at(GazeKind.SCAN, farthestVisible(viewer, mostInterestingYaw(viewer, center(best)))).withKey(new SectorKey(best));
    }

    private void refreshDepths(Entity viewer, long now) {
        BlockPos pos = viewer.blockPosition();
        if (pos.equals(this.depthPos) && now - this.depthTime < DEPTH_TTL) return;
        this.depthPos = pos;
        this.depthTime = now;
        for (int i = 0; i < COUNT; i++) {
            this.depths[i] = depth(viewer, center(i));
        }
    }

    private static float mostInterestingYaw(Entity viewer, float center) {
        double[] depths = new double[PROBE_OFFSETS.length];
        for (int i = 0; i < PROBE_OFFSETS.length; i++) {
            depths[i] = depth(viewer, center + PROBE_OFFSETS[i]);
        }
        int best = 0;
        double bestScore = -1.0D;
        for (int i = 0; i < depths.length; i++) {
            double edge = 0.0D;
            if (i > 0) edge = Math.max(edge, depths[i] - depths[i - 1]);
            if (i + 1 < depths.length) edge = Math.max(edge, depths[i] - depths[i + 1]);
            double score = depths[i] + EDGE_WEIGHT * edge;
            if (score > bestScore) {
                bestScore = score;
                best = i;
            }
        }
        return center + PROBE_OFFSETS[best];
    }

    private static double depth(Entity viewer, float yaw) {
        Vec3 eye = viewer.getEyePosition();
        Vec3 end = eye.add(Vec3.directionFromRotation(0.0F, yaw).scale(RANGE));
        HitResult hit = viewer.level().clip(new ClipContext(eye, end, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, viewer));
        return hit.getType() == HitResult.Type.MISS ? RANGE : hit.getLocation().distanceTo(eye);
    }

    public static Vec3 farthestVisible(Entity viewer, float yaw) {
        Vec3 eye = viewer.getEyePosition();
        Vec3 direction = Vec3.directionFromRotation(0.0F, yaw);
        Vec3 end = eye.add(direction.scale(RANGE));
        HitResult hit = viewer.level().clip(new ClipContext(eye, end, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, viewer));
        if (hit.getType() == HitResult.Type.MISS) return end;
        Vec3 point = hit.getLocation().subtract(direction.scale(WALL_GAP));
        return point.distanceToSqr(eye) < WALL_GAP * WALL_GAP ? hit.getLocation() : point;
    }

    private static double factor(int sector, @Nullable Float moveYaw, boolean fleeing, @Nullable Float frontYaw, @Nullable Float watchYaw) {
        double factor = 1.0D;
        if (moveYaw != null) {
            if (index(moveYaw) == sector) factor *= AHEAD_FACTOR;
            if (fleeing && index(moveYaw + 180.0F) == sector) factor *= BEHIND_FACTOR;
        }
        if (frontYaw != null) {
            float offset = Math.abs(Mth.wrapDegrees(center(sector) - frontYaw));
            if (offset >= FLANK_MIN && offset <= FLANK_MAX) factor *= FLANK_FACTOR;
        }
        if (watchYaw != null && index(watchYaw) == sector) factor *= WATCH_FACTOR;
        return factor;
    }

    private static boolean isNear(int sector, float yaw) {
        int offset = Math.floorMod(sector - index(yaw), COUNT);
        return offset <= 1 || offset >= COUNT - 1;
    }

    public float staleness(int sector, long now, long scale) {
        if (!this.initialized) return 0.0F;
        return Mth.clamp((now - this.lastLook[sector]) / (float) scale, 0.0F, 1.0F);
    }

    public static int index(float yaw) {
        return Math.floorMod(Math.round(Mth.wrapDegrees(yaw) / WIDTH), COUNT);
    }

    public static float center(int sector) {
        return Mth.wrapDegrees(sector * WIDTH);
    }

    private record SectorKey(int sector) {
    }
}
