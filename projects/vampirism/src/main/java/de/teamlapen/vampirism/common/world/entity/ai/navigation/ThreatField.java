package de.teamlapen.vampirism.common.world.entity.ai.navigation;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;
import java.util.List;
import java.util.function.ToDoubleFunction;

public record ThreatField(List<Source> sources) {

    public static final ThreatField EMPTY = new ThreatField(List.of());

    private static final int MAX_SOURCES = 4;
    private static final double WEIGHT = 12.0D;
    private static final float MAX_MALUS = 16.0F;
    private static final double ROUTE_CLEARANCE = 6.0D;
    private static final int ROUTE_NODES = 8;
    private static final double MOVED_DISTANCE = 4.0D;
    public static final double RISK_LIMIT = 0.5D;

    public static ThreatField of(Vec3 origin, List<LivingEntity> threats, ToDoubleFunction<LivingEntity> radius) {
        List<Source> sources = threats.stream()
                .filter(LivingEntity::isAlive)
                .sorted(Comparator.comparingDouble(threat -> threat.position().distanceToSqr(origin)))
                .limit(MAX_SOURCES)
                .map(threat -> new Source(threat, threat.position(), radius.applyAsDouble(threat)))
                .toList();
        return sources.isEmpty() ? EMPTY : new ThreatField(sources);
    }

    public boolean isEmpty() {
        return this.sources.isEmpty();
    }

    public float malusAt(double x, double y, double z) {
        double total = 0.0D;
        for (Source source : this.sources) {
            double dx = x - source.position.x;
            double dy = y - source.position.y;
            double dz = z - source.position.z;
            double distance = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (distance >= source.radius) continue;
            double closeness = 1.0D - distance / source.radius;
            total += WEIGHT * closeness * closeness;
        }
        return (float) Math.min(MAX_MALUS, total);
    }

    public boolean needsReroute(Mob mob, Path path) {
        for (Source source : this.sources) {
            LivingEntity threat = source.entity;
            if (!threat.isAlive() || threat.level() != mob.level()) continue;
            if (routeRisk(mob.position(), path, threat.position()) <= RISK_LIMIT) continue;
            boolean moved = threat.position().distanceTo(source.position) > MOVED_DISTANCE;
            boolean chasing = threat instanceof Mob chaser && chaser.getTarget() == mob;
            if (moved || chasing) return true;
        }
        return false;
    }

    public static double routeRisk(Vec3 from, Path path, Vec3 threat) {
        double current = horizontalDistance(from, threat);
        double closest = current;
        Vec3 previous = from;
        int last = Math.min(path.getNodeCount(), path.getNextNodeIndex() + ROUTE_NODES);
        for (int i = path.getNextNodeIndex(); i < last; i++) {
            Node node = path.getNode(i);
            Vec3 point = new Vec3(node.x + 0.5D, node.y, node.z + 0.5D);
            closest = Math.min(closest, distanceToSegment(threat, previous, point));
            previous = point;
        }
        return Math.max(0.0D, Math.min(current, ROUTE_CLEARANCE) - closest);
    }

    private static double distanceToSegment(Vec3 point, Vec3 start, Vec3 end) {
        double dx = end.x - start.x;
        double dz = end.z - start.z;
        double lengthSqr = dx * dx + dz * dz;
        double t = lengthSqr < 1.0E-6 ? 0.0D : Mth.clamp(((point.x - start.x) * dx + (point.z - start.z) * dz) / lengthSqr, 0.0D, 1.0D);
        double px = start.x + dx * t - point.x;
        double pz = start.z + dz * t - point.z;
        return Math.sqrt(px * px + pz * pz);
    }

    private static double horizontalDistance(Vec3 first, Vec3 second) {
        double dx = first.x - second.x;
        double dz = first.z - second.z;
        return Math.sqrt(dx * dx + dz * dz);
    }

    public record Source(LivingEntity entity, Vec3 position, double radius) {
    }
}
