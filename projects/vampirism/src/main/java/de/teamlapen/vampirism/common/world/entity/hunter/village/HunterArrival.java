package de.teamlapen.vampirism.common.world.entity.hunter.village;

import de.teamlapen.vampirism.common.world.entity.ai.navigation.HunterPathNavigation;
import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import de.teamlapen.vampirism.common.world.entity.hunter.HunterPost;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public class HunterArrival {

    private static final int BEARINGS = 24;
    private static final double MIN_EDGE_DISTANCE = 14.0D;
    private static final double MAX_EDGE_DISTANCE = 24.0D;
    private static final double MIN_PLAYER_DISTANCE = 16.0D;
    private static final double TURN_AROUND_DISTANCE = 24.0D;
    private static final double PLAYER_SCAN_RANGE = 192.0D;
    private static final double VIEW_CONE_COS = 0.34D;
    private static final double ORIGIN_SCAN_RANGE = 256.0D;
    private static final double ORIGIN_MARGIN = 16.0D;
    private static final double ORIGIN_CONE_COS = 0.7D;
    private static final double ORIGIN_BONUS = 3.0D;
    private static final double AWAY_FROM_PLAYERS_BONUS = 2.0D;
    private static final double DISTANCE_PENALTY = 0.02D;
    private static final double CHEST_HEIGHT = 1.0D;
    private static final double HEAD_HEIGHT = 1.8D;
    private static final int MAX_HEIGHT_DIFFERENCE = 24;
    private static final int PROBES = 6;
    private static final int REACH_RANGE = 6;
    private static final float PROBE_SLACK = 1.5F;

    public static @Nullable Arrival find(ServerLevel level, AABB village, BlockPos destination, Hunter scout, RandomSource random) {
        Vec3 center = village.getCenter();
        double radius = Math.max(village.getXsize(), village.getZsize()) / 2.0D;
        List<ServerPlayer> players = level.getPlayers(player -> !player.isSpectator() && player.position().distanceToSqr(center) < PLAYER_SCAN_RANGE * PLAYER_SCAN_RANGE);
        Vec3 origin = findOrigin(level, village, center);
        Vec3 playerSide = findPlayerSide(players, center);

        List<Candidate> candidates = new ArrayList<>();
        double step = Math.PI * 2.0D / BEARINGS;
        double offset = random.nextDouble() * step;
        for (int i = 0; i < BEARINGS; i++) {
            double angle = offset + i * step;
            Vec3 direction = new Vec3(Math.cos(angle), 0.0D, Math.sin(angle));
            double distance = radius + MIN_EDGE_DISTANCE + random.nextDouble() * (MAX_EDGE_DISTANCE - MIN_EDGE_DISTANCE);
            BlockPos column = BlockPos.containing(center.x + direction.x * distance, center.y, center.z + direction.z * distance);
            if (!level.isPositionEntityTicking(column)) continue;
            BlockPos feet = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
            if (Math.abs(feet.getY() - destination.getY()) > MAX_HEIGHT_DIFFERENCE || !isStandable(level, feet)) continue;
            if (players.stream().anyMatch(player -> canSee(level, player, feet))) continue;

            double score = -DISTANCE_PENALTY * distance;
            if (origin != null && direction.dot(origin) > ORIGIN_CONE_COS) score += ORIGIN_BONUS;
            if (playerSide != null) score -= AWAY_FROM_PLAYERS_BONUS * direction.dot(playerSide);
            candidates.add(new Candidate(feet, score));
        }

        candidates.sort(Comparator.comparingDouble(Candidate::score).reversed());
        for (int i = 0; i < Math.min(PROBES, candidates.size()); i++) {
            Candidate candidate = candidates.get(i);
            Path path = probe(scout, candidate, destination);
            if (path != null) return new Arrival(candidate.feet(), approachLength(path, candidate.feet(), village));
        }
        return null;
    }

    private static double approachLength(Path path, BlockPos start, AABB village) {
        double length = 0.0D;
        Vec3 previous = Vec3.atBottomCenterOf(start);
        for (int i = 0; i < path.getNodeCount(); i++) {
            Vec3 node = Vec3.atBottomCenterOf(path.getNode(i).asBlockPos());
            length += previous.distanceTo(node);
            if (node.x >= village.minX && node.x <= village.maxX && node.z >= village.minZ && node.z <= village.maxZ) break;
            previous = node;
        }
        return length;
    }

    static boolean isStandable(ServerLevel level, BlockPos feet) {
        BlockPos below = feet.below();
        BlockState ground = level.getBlockState(below);
        if (!ground.isFaceSturdy(level, below, Direction.UP) || !ground.getFluidState().isEmpty()) return false;
        return isFree(level, feet) && isFree(level, feet.above());
    }

    private static boolean isFree(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return state.getCollisionShape(level, pos).isEmpty() && state.getFluidState().isEmpty();
    }

    private static boolean canSee(ServerLevel level, ServerPlayer player, BlockPos feet) {
        Vec3 eye = player.getEyePosition();
        Vec3 chest = Vec3.atBottomCenterOf(feet).add(0.0D, CHEST_HEIGHT, 0.0D);
        double distance = eye.distanceTo(chest);
        if (distance < MIN_PLAYER_DISTANCE) return true;
        boolean inView = player.getViewVector(1.0F).dot(chest.subtract(eye).normalize()) > VIEW_CONE_COS;
        if (!inView && distance >= TURN_AROUND_DISTANCE) return false;
        return hasLineOfSight(level, player, eye, chest) || hasLineOfSight(level, player, eye, Vec3.atBottomCenterOf(feet).add(0.0D, HEAD_HEIGHT, 0.0D));
    }

    private static boolean hasLineOfSight(ServerLevel level, ServerPlayer player, Vec3 from, Vec3 to) {
        return level.clip(new ClipContext(from, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, player)).getType() == HitResult.Type.MISS;
    }

    private static @Nullable Vec3 findOrigin(ServerLevel level, AABB village, Vec3 center) {
        AABB home = village.inflate(ORIGIN_MARGIN);
        Vec3 best = null;
        double bestDistance = Double.MAX_VALUE;
        for (Hunter hunter : level.getEntitiesOfClass(Hunter.class, village.inflate(ORIGIN_SCAN_RANGE), Hunter::isAlive)) {
            HunterPost post = hunter.getPost();
            if (post == null) continue;
            Vec3 postCenter = Vec3.atBottomCenterOf(post.center());
            if (home.contains(postCenter)) continue;
            double distance = postCenter.distanceToSqr(center);
            if (distance < bestDistance) {
                bestDistance = distance;
                best = postCenter;
            }
        }
        return best == null ? null : horizontalDirection(center, best);
    }

    private static @Nullable Vec3 findPlayerSide(List<ServerPlayer> players, Vec3 center) {
        if (players.isEmpty()) return null;
        Vec3 sum = Vec3.ZERO;
        for (ServerPlayer player : players) {
            Vec3 direction = horizontalDirection(center, player.position());
            if (direction != null) sum = sum.add(direction);
        }
        return sum.lengthSqr() < 1.0E-4D ? null : sum.normalize();
    }

    private static @Nullable Vec3 horizontalDirection(Vec3 from, Vec3 to) {
        Vec3 delta = new Vec3(to.x - from.x, 0.0D, to.z - from.z);
        return delta.lengthSqr() < 1.0E-4D ? null : delta.normalize();
    }

    private static @Nullable Path probe(Hunter scout, Candidate candidate, BlockPos destination) {
        if (!(scout.getNavigation() instanceof HunterPathNavigation navigation)) return null;
        BlockPos feet = candidate.feet();
        scout.snapTo(feet.getX() + 0.5D, feet.getY(), feet.getZ() + 0.5D, 0.0F, 0.0F);
        scout.setOnGround(true);
        float scale = (float) (Math.sqrt(feet.distSqr(destination)) * PROBE_SLACK / scout.getAttributeValue(Attributes.FOLLOW_RANGE));
        HunterPathNavigation.Probe probe = navigation.probe(destination, REACH_RANGE, Math.max(1.0F, scale));
        return probe.reached() ? probe.path() : null;
    }

    private record Candidate(BlockPos feet, double score) {
    }

    public record Arrival(BlockPos feet, double approachLength) {
    }
}
