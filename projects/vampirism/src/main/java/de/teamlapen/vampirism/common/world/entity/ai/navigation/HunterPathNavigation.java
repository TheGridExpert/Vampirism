package de.teamlapen.vampirism.common.world.entity.ai.navigation;

import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import de.teamlapen.vampirism.common.world.entity.hunter.brain.HunterMoveControl;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.PatrolZone;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.PathNavigationRegion;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.pathfinder.PathFinder;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.pathfinder.PathfindingContext;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;
import org.jspecify.annotations.Nullable;

import java.util.Set;

public class HunterPathNavigation extends GroundPathNavigation {

    private static final int PROBE_RADIUS_OFFSET = 16;
    private static final double MIN_PROGRESS = 2.0D;
    private static final double LADDER_NODE_TOLERANCE = 0.25D;
    private static final double EDGE_NODE_TOLERANCE = 0.25D;
    private static final double FALL_TOLERANCE = 0.5D;
    private static final double LEAP_TAKEOFF_RANGE = 1.0D;
    private static final double LEAP_HEIGHT_TOLERANCE = 0.5D;
    private static final int MAX_SKIP_NODES = 10;
    private static final int SMOOTH_INTERVAL = 5;
    private static final double STRAIGHT_SAMPLE_STEP = 0.3D;
    private static final double STRAIGHT_HEIGHT_TOLERANCE = 0.5D;

    private PathFinder probeFinder;
    private @Nullable Path dropPath;
    private int lastSmoothIndex = -1;
    private int nextSmoothTick;
    private String followMode = "idle";

    public HunterPathNavigation(Mob mob, Level level) {
        super(mob, level);
    }

    @Override
    protected @NotNull PathFinder createPathFinder(int pMaxVisitedNodes) {
        HunterNodeEvaluator evaluator = new HunterNodeEvaluator();
        evaluator.setCanPassDoors(true);
        this.nodeEvaluator = evaluator;
        this.probeFinder = new PathFinder(evaluator, pMaxVisitedNodes);
        return this.probeFinder;
    }

    public void onLeapFailed(BlockPos from, BlockPos to) {
        ((HunterNodeEvaluator) this.nodeEvaluator).rememberFailedLeap(from, to, this.level.getGameTime());
        stop();
    }

    @Override
    protected @NotNull Vec3 getTempMobPos() {
        return this.mob.isUnderWater() ? this.mob.position() : super.getTempMobPos();
    }

    @Override
    protected boolean canUpdatePath() {
        return super.canUpdatePath() || isOnLadder();
    }

    public boolean isFollowingDropPath() {
        return this.path != null && this.path == this.dropPath;
    }

    @Override
    public void tick() {
        if (!isDone() && hasFallenUnexpectedly()) stop();
        if (isDone()) {
            this.followMode = "idle";
        } else if (!canUpdatePath()) {
            this.followMode = "airborne";
        }
        super.tick();
    }

    public String getFollowMode() {
        return this.followMode;
    }

    private boolean hasFallenUnexpectedly() {
        if (this.mob.onGround() || this.mob.onClimbable() || this.mob.isInLiquid() || isFollowingDropPath() || isLeaping()) return false;
        return this.mob.fallDistance > this.mob.getMaxFallDistance() + FALL_TOLERANCE;
    }

    private boolean isLeaping() {
        return this.mob.getMoveControl() instanceof HunterMoveControl control && control.isLeaping();
    }

    @Override
    protected void followThePath() {
        if (this.path == null) return;
        Node takeoff = getTakeoffNode();
        if (isOnLadder()) {
            this.followMode = "ladder";
            followLadder();
        } else if (takeoff != null) {
            this.followMode = "leap";
            followLeap(takeoff);
        } else if (isNearDrop()) {
            this.followMode = "precise, near drop";
            followPrecisely();
        } else if (isApproachingLeap()) {
            this.followMode = "precise, leap ahead";
            followPrecisely();
        } else if (isApproachingEnd()) {
            this.followMode = "precise, last node";
            followPrecisely();
        } else {
            this.followMode = "walk";
            super.followThePath();
            if (this.path != null && !this.path.isDone()) skipToFarthestReachableNode();
        }
    }

    private void skipToFarthestReachableNode() {
        if (!this.mob.onGround() && !this.mob.isInWater()) return;
        int index = this.path.getNextNodeIndex();
        if (index == this.lastSmoothIndex && this.tick < this.nextSmoothTick) return;
        this.nextSmoothTick = this.tick + SMOOTH_INTERVAL;

        int last = Math.min(this.path.getNodeCount() - 1, index + MAX_SKIP_NODES);
        Vec3 from = this.mob.position();
        PathfindingContext context = new PathfindingContext(this.level, this.mob);
        int best = index;
        for (int i = index + 1; i <= last; i++) {
            Node node = this.path.getNode(i);
            if (!isSmoothStep(this.path.getNode(i - 1), node) || !canMoveStraight(context, from, node)) break;
            best = i;
        }
        if (best > index) {
            this.path.setNextNodeIndex(best);
            this.followMode = "walk, skipped " + (best - index);
        }
        this.lastSmoothIndex = best;
    }

    private boolean isSmoothStep(Node previous, Node node) {
        if (HunterNodeEvaluator.isLeap(previous, node) || isLadder(node.asBlockPos())) return false;
        if (node.type == PathType.WATER) return previous.type == PathType.WATER;
        return node.type == PathType.WALKABLE && previous.type == PathType.WALKABLE && node.y == previous.y;
    }

    private boolean canMoveStraight(PathfindingContext context, Vec3 from, Node node) {
        boolean swimming = node.type == PathType.WATER;
        if (!swimming && Math.abs(from.y - node.y) >= STRAIGHT_HEIGHT_TOLERANCE) return false;

        Vec3 to = swimming ? new Vec3(node.x + 0.5D, isWater(node.x, node.y + 1, node.z) ? node.y : from.y, node.z + 0.5D) : Vec3.atBottomCenterOf(node.asBlockPos());
        double distance = swimming ? from.distanceTo(to) : Math.sqrt(from.distanceToSqr(to.x, from.y, to.z));
        int samples = Math.max(1, Mth.ceil(distance / STRAIGHT_SAMPLE_STEP));
        double halfWidth = this.mob.getBbWidth() / 2.0D;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int s = 1; s <= samples; s++) {
            Vec3 point = from.lerp(to, (double) s / samples);
            for (int corner = 0; corner < 4; corner++) {
                int x = Mth.floor(point.x + ((corner & 1) == 0 ? -halfWidth : halfWidth));
                int z = Mth.floor(point.z + ((corner & 2) == 0 ? -halfWidth : halfWidth));
                if (swimming ? !isSwimmable(x, point.y, z) : !isWalkable(x, node.y, z)) return false;
            }
            if (!swimming && !isCheapGround(context, cursor.set(Mth.floor(point.x), node.y, Mth.floor(point.z)), node)) return false;
        }
        return true;
    }

    private boolean isWalkable(int x, int y, int z) {
        return isOpen(x, y, z) && isOpen(x, y + 1, z) && !isOpen(x, y - 1, z);
    }

    private boolean isSwimmable(int x, double y, int z) {
        int feet = Mth.floor(y);
        int head = Mth.floor(y + this.mob.getBbHeight() - 0.01D);
        if (!isWater(x, feet, z)) return false;
        for (int cell = feet; cell <= head; cell++) {
            if (!isOpen(x, cell, z)) return false;
        }
        return true;
    }

    private boolean isCheapGround(PathfindingContext context, BlockPos.MutableBlockPos pos, Node node) {
        PathType type = WalkNodeEvaluator.getPathTypeStatic(context, pos);
        if (type == PathType.WATER) return isWater(node.x, node.y, node.z);
        return type == PathType.WALKABLE || type == PathType.WATER_BORDER;
    }

    private boolean isOpen(int x, int y, int z) {
        BlockPos pos = new BlockPos(x, y, z);
        return this.level.getBlockState(pos).getCollisionShape(this.level, pos).isEmpty();
    }

    private boolean isWater(int x, int y, int z) {
        return this.level.getFluidState(new BlockPos(x, y, z)).is(FluidTags.WATER);
    }

    private boolean isLadder(BlockPos pos) {
        return this.level.getBlockState(pos).getBlock() instanceof LadderBlock;
    }

    private @Nullable Node getTakeoffNode() {
        int index = this.path.getNextNodeIndex();
        if (index <= 0 || index >= this.path.getNodeCount()) return null;
        Node from = this.path.getNode(index - 1);
        return HunterNodeEvaluator.isLeap(from, this.path.getNextNode()) ? from : null;
    }

    private boolean isApproachingLeap() {
        int index = this.path.getNextNodeIndex();
        return index + 1 < this.path.getNodeCount() && HunterNodeEvaluator.isLeap(this.path.getNode(index), this.path.getNode(index + 1));
    }

    private boolean isApproachingEnd() {
        return this.path.getNextNodeIndex() == this.path.getNodeCount() - 1;
    }

    private void followLeap(Node takeoff) {
        Node landing = this.path.getNextNode();
        double reach = 0.5D + this.mob.getBbWidth() / 2.0D;
        if (isOver(landing, reach)) {
            this.path.advance();
        } else if (this.mob.onGround() && isOver(takeoff, LEAP_TAKEOFF_RANGE) && this.mob.getMoveControl() instanceof HunterMoveControl control) {
            control.leap(takeoff.asBlockPos(), landing.asBlockPos());
        } else {
            stop();
            return;
        }
        this.doStuckDetection(this.getTempMobPos());
    }

    private boolean isOver(Node node, double reach) {
        double dx = Math.abs(this.mob.getX() - (node.x + 0.5D));
        double dz = Math.abs(this.mob.getZ() - (node.z + 0.5D));
        return dx <= reach && dz <= reach && Math.abs(this.mob.getY() - node.y) < LEAP_HEIGHT_TOLERANCE;
    }

    private void followLadder() {
        BlockPos feet = this.mob.blockPosition();
        while (!this.path.isDone()) {
            Node next = this.path.getNextNode();
            boolean inColumn = next.x == feet.getX() && next.z == feet.getZ();
            if (!inColumn || Math.abs(this.mob.getY() - next.y) >= LADDER_NODE_TOLERANCE) break;
            this.path.advance();
        }
        this.doStuckDetection(this.getTempMobPos());
    }

    private void followPrecisely() {
        Vec3 mobPos = this.getTempMobPos();
        Node next = this.path.getNextNode();
        double dx = Math.abs(this.mob.getX() - (next.x + 0.5D));
        double dz = Math.abs(this.mob.getZ() - (next.z + 0.5D));
        if (dx <= EDGE_NODE_TOLERANCE && dz <= EDGE_NODE_TOLERANCE && Math.abs(this.mob.getY() - next.y) < 1.0D) {
            this.path.advance();
        }
        this.doStuckDetection(mobPos);
    }

    private boolean isNearDrop() {
        if (!(this.mob instanceof Hunter hunter) || isFollowingDropPath()) return false;
        BlockPos feet = this.mob.blockPosition();
        int maxFall = hunter.getMaxFallDistance();
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            if (!HunterMoveControl.hasSupport(this.level, feet.getX() + direction.getStepX(), feet.getY(), feet.getZ() + direction.getStepZ(), maxFall)) return true;
        }
        return false;
    }

    private boolean isOnLadder() {
        BlockPos feet = this.mob.blockPosition();
        return this.level.getBlockState(feet).getBlock() instanceof LadderBlock || this.level.getBlockState(feet.below()).getBlock() instanceof LadderBlock;
    }

    @Override
    protected @Nullable Path createPath(Set<BlockPos> targets, int radiusOffset, boolean above, int reachRange, float maxPathLength) {
        Path path = trimWetEnd(super.createPath(targets, radiusOffset, above, reachRange, maxPathLength));
        if (!(this.mob instanceof Hunter hunter) || !hunter.isAvoidingDrops() || !isStranded(hunter, path, targets)) return path;

        hunter.setAllowingDrops(true);
        try {
            Path fallback = trimWetEnd(super.createPath(targets, radiusOffset, above, reachRange, maxPathLength));
            if (fallback == null) return path;
            this.dropPath = fallback;
            return fallback;
        } finally {
            hunter.setAllowingDrops(false);
        }
    }

    private @Nullable Path trimWetEnd(@Nullable Path path) {
        if (path == null || path.canReach() || !(this.mob instanceof Hunter hunter) || !hunter.isAvoidingWater()) return path;
        for (int i = path.getNodeCount() - 1; i >= 0; i--) {
            if (this.level.getFluidState(path.getNodePos(i)).isEmpty()) {
                path.truncateNodes(i + 1);
                return path;
            }
        }
        return path;
    }

    private boolean isStranded(Hunter hunter, @Nullable Path path, Set<BlockPos> targets) {
        if (makesProgress(path, targets)) return false;
        PatrolZone zone = hunter.getPatrolZone();
        return zone == null || zone.size() <= 1 || !zone.contains(hunter.blockPosition());
    }

    private boolean makesProgress(@Nullable Path path, Set<BlockPos> targets) {
        if (path == null) return false;
        if (path.canReach()) return true;

        Node end = path.getEndNode();
        if (end == null) return false;
        BlockPos start = this.mob.blockPosition();
        return targets.stream().anyMatch(target -> Math.sqrt(end.asBlockPos().distSqr(target)) + MIN_PROGRESS <= Math.sqrt(start.distSqr(target)));
    }

    public boolean canReach(Entity target, int reachRange) {
        if (this.mob.getY() < this.level.getMinY()) return false;
        if (!this.canUpdatePath()) return true;

        float maxPathLength = (float) this.mob.getAttributeValue(Attributes.FOLLOW_RANGE);
        BlockPos from = this.mob.blockPosition().above();
        int radius = (int) (maxPathLength + PROBE_RADIUS_OFFSET);
        PathNavigationRegion region = new PathNavigationRegion(this.level, from.offset(-radius, -radius, -radius), from.offset(radius, radius, radius));
        HunterNodeEvaluator evaluator = (HunterNodeEvaluator) this.nodeEvaluator;
        evaluator.setIgnoringWaterAvoidance(true);
        Path path;
        try {
            path = this.probeFinder.findPath(region, this.mob, Set.of(target.blockPosition()), maxPathLength, reachRange, 1.0F);
        } finally {
            evaluator.setIgnoringWaterAvoidance(false);
        }
        return path != null && path.canReach();
    }
}
