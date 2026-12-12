package de.teamlapen.vampirism.common.world.entity.hunter.village;

import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

public final class VillageSweep {

    private static final int CELL = 16;
    private static final double ARRIVAL = 5.0D;
    private static final int MAX_LEG_TICKS = 600;
    private static final long STALE_CAP = 2400L;
    private static final double DISTANCE_COST = 8.0D;
    private static final double OPPONENT_RADIUS = 16.0D;
    private static final double OPPONENT_BONUS = 600.0D;
    private static final double CROWD_RADIUS = 12.0D;
    private static final double CROWD_PENALTY = 400.0D;

    private final BlockPos totem;
    private final List<Vec3> waypoints;
    private final long[] visited;
    private int current = -1;
    private long legStarted;

    private VillageSweep(BlockPos totem, List<Vec3> waypoints) {
        this.totem = totem;
        this.waypoints = waypoints;
        this.visited = new long[waypoints.size()];
    }

    public static VillageSweep create(ServerLevel level, BlockPos totem, AABB area) {
        List<Vec3> waypoints = new ArrayList<>();
        int columns = Math.max(1, Mth.ceil(area.getXsize() / CELL));
        int rows = Math.max(1, Mth.ceil(area.getZsize() / CELL));
        double stepX = area.getXsize() / columns;
        double stepZ = area.getZsize() / rows;
        for (int i = 0; i < columns; i++) {
            for (int j = 0; j < rows; j++) {
                int x = Mth.floor(area.minX + stepX * (i + 0.5D));
                int z = Mth.floor(area.minZ + stepZ * (j + 0.5D));
                waypoints.add(new Vec3(x + 0.5D, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z + 0.5D));
            }
        }
        return new VillageSweep(totem.immutable(), waypoints);
    }

    public boolean isFor(BlockPos totem) {
        return this.totem.equals(totem);
    }

    public Vec3 next(ServerLevel level, Vec3 squadCenter, Set<Hunter> squad, List<LivingEntity> opponents) {
        long now = level.getGameTime();
        for (int i = 0; i < this.waypoints.size(); i++) {
            if (horizontalDistance(squadCenter, this.waypoints.get(i)) <= ARRIVAL) this.visited[i] = now;
        }
        if (this.current >= 0 && now - this.legStarted < MAX_LEG_TICKS && this.visited[this.current] < this.legStarted) {
            return this.waypoints.get(this.current);
        }

        int best = 0;
        double bestScore = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < this.waypoints.size(); i++) {
            Vec3 waypoint = this.waypoints.get(i);
            double score = Math.min(now - this.visited[i], STALE_CAP) - horizontalDistance(squadCenter, waypoint) * DISTANCE_COST;
            if (isNearAny(waypoint, opponents)) score += OPPONENT_BONUS;
            if (isCrowded(level, waypoint, squad)) score -= CROWD_PENALTY;
            if (score > bestScore) {
                bestScore = score;
                best = i;
            }
        }
        this.current = best;
        this.legStarted = now;
        return this.waypoints.get(best);
    }

    private static boolean isNearAny(Vec3 waypoint, List<LivingEntity> opponents) {
        for (LivingEntity opponent : opponents) {
            if (horizontalDistance(waypoint, opponent.position()) <= OPPONENT_RADIUS) return true;
        }
        return false;
    }

    private static boolean isCrowded(ServerLevel level, Vec3 waypoint, Set<Hunter> squad) {
        AABB box = new AABB(waypoint, waypoint).inflate(CROWD_RADIUS, CROWD_RADIUS, CROWD_RADIUS);
        return !level.getEntitiesOfClass(Hunter.class, box, hunter -> hunter.isAlive() && !squad.contains(hunter)).isEmpty();
    }

    private static double horizontalDistance(Vec3 a, Vec3 b) {
        double dx = a.x - b.x;
        double dz = a.z - b.z;
        return Math.sqrt(dx * dx + dz * dz);
    }
}
