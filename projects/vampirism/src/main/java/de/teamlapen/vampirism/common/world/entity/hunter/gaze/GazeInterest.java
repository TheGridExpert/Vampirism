package de.teamlapen.vampirism.common.world.entity.hunter.gaze;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

public record GazeInterest(GazeKind kind, @Nullable Entity entity, Vec3 point, @Nullable Vec3 sweepEnd, Object key, double weight) {

    private static final double MAX_DISTANCE_SQR = 32.0D * 32.0D;
    private static final double MAX_THREAT_DISTANCE_SQR = 48.0D * 48.0D;

    public static GazeInterest of(GazeKind kind, Entity entity) {
        return new GazeInterest(kind, entity, GazeAnchor.of(entity).resolve(entity, 1.0F), null, entity.getUUID(), 1.0D);
    }

    public static GazeInterest at(GazeKind kind, Vec3 point) {
        return new GazeInterest(kind, null, point, null, BlockPos.containing(point), 1.0D);
    }

    public static GazeInterest sweep(GazeKind kind, Vec3 from, Vec3 to, Object key) {
        return new GazeInterest(kind, null, from, to, key, 1.0D);
    }

    public GazeInterest withWeight(double weight) {
        return new GazeInterest(this.kind, this.entity, this.point, this.sweepEnd, this.key, weight);
    }

    public GazeInterest withKey(Object key) {
        return new GazeInterest(this.kind, this.entity, this.point, this.sweepEnd, key, this.weight);
    }

    public Vec3 pointAt(double progress) {
        if (this.entity != null) return GazeAnchor.of(this.entity).resolve(this.entity, 1.0F);
        if (this.sweepEnd != null) return this.point.lerp(this.sweepEnd, progress);
        return this.point;
    }

    public boolean isValidFor(Entity viewer) {
        double max = this.kind.isThreat() ? MAX_THREAT_DISTANCE_SQR : MAX_DISTANCE_SQR;
        if (this.entity == null) return viewer.position().distanceToSqr(this.point) < max;
        return this.entity.isAlive() && !this.entity.isRemoved() && this.entity.level() == viewer.level() && this.entity.distanceToSqr(viewer) < max;
    }

    public boolean isSameAs(GazeInterest other) {
        return this.kind == other.kind && this.key.equals(other.key);
    }
}
