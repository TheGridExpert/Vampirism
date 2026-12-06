package de.teamlapen.vampirism.common.world.entity.ai.navigation;

import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import de.teamlapen.vampirism.common.world.entity.hunter.brain.HunterMoveControl;
import de.teamlapen.vampirism.common.world.entity.hunter.brain.LeapControl;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.PatrolZone;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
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

import java.util.List;
import java.util.Set;

public class HunterPathNavigation extends GroundPathNavigation {

    private static final int PROBE_RADIUS_OFFSET = 16;
    private static final int AIRBORNE_SCAN_DEPTH = 4;
    private static final double MIN_PROGRESS = 2.0D;
    private static final double LADDER_NODE_TOLERANCE = 0.25D;
    private static final double EDGE_NODE_TOLERANCE = 0.25D;
    private static final double FALL_TOLERANCE = 0.5D;
    private static final double LEAP_TAKEOFF_RANGE = 1.0D;
    private static final double LEAP_HEIGHT_TOLERANCE = 0.5D;
    private static final double UNEVEN_FLOOR_TOLERANCE = 0.55D;
    private static final int LEAP_CORRIDOR_HEIGHT = 3;
    private static final double LEAP_CORRIDOR_RADIUS = 1.0D;
    private static final double LEAP_CORRIDOR_RUN_UP = 3.3D;
    private static final int MAX_SKIP_NODES = 10;
    private static final int SMOOTH_INTERVAL = 5;
    private static final double STRAIGHT_SAMPLE_STEP = 0.3D;
    private static final double STRAIGHT_HEIGHT_TOLERANCE = 0.5D;
    private static final long FAILED_LEAP_MEMORY = 1200L;
    private static final long REFUSED_LEAP_MEMORY = 2400L;
    private static final long ABORTED_LEAP_MEMORY = 600L;

    private HunterPathFinder probeFinder;
    private @Nullable Path dropPath;
    private ThreatField pendingField = ThreatField.EMPTY;
    private ThreatField pathField = ThreatField.EMPTY;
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
        this.probeFinder = new HunterPathFinder(evaluator, pMaxVisitedNodes);
        return this.probeFinder;
    }

    public void rememberFailedLeap(BlockPos from, BlockPos to) {
        long gameTime = this.level.getGameTime();
        ((HunterNodeEvaluator) this.nodeEvaluator).blockLeap(from, to, HunterNodeEvaluator.LeapBlock.FAILED, gameTime + FAILED_LEAP_MEMORY, gameTime);
    }

    public void rememberRefusedLeap(BlockPos from, BlockPos to) {
        long gameTime = this.level.getGameTime();
        ((HunterNodeEvaluator) this.nodeEvaluator).blockLeap(from, to, HunterNodeEvaluator.LeapBlock.REFUSED, gameTime + REFUSED_LEAP_MEMORY, gameTime);
    }

    public void rememberAbortedLeap(BlockPos from, BlockPos to) {
        long gameTime = this.level.getGameTime();
        ((HunterNodeEvaluator) this.nodeEvaluator).blockLeap(from, to, HunterNodeEvaluator.LeapBlock.ABORTED, gameTime + ABORTED_LEAP_MEMORY, gameTime);
    }

    public boolean isDroppingIntoWater(int x, int z) {
        if (this.path == null || this.path.isDone()) return false;
        Node next = this.path.getNextNode();
        return next.x == x && next.z == z && isDropIntoWater(next);
    }

    private boolean isDropIntoWater(Node node) {
        return node.y < this.mob.getY() - 1.0D && isWater(node.x, node.y, node.z);
    }

    public List<HunterNodeEvaluator.BlockedLeapEntry> getBlockedLeaps() {
        return ((HunterNodeEvaluator) this.nodeEvaluator).getBlockedLeaps(this.level.getGameTime());
    }

    private boolean moveToPath(@Nullable Path newPath, double speedModifier) {
        boolean moving = super.moveTo(newPath, speedModifier);
        if (moving && this.mob.getMoveControl() instanceof HunterMoveControl control) {
            LeapControl.Leap leap = control.getCurrentLeap();
            if (leap != null) resumeLeap(leap);
        }
        return moving;
    }

    private void resumeLeap(LeapControl.Leap leap) {
        for (int i = 1; i < this.path.getNodeCount(); i++) {
            if (this.path.getNode(i - 1).asBlockPos().equals(leap.from()) && this.path.getNode(i).asBlockPos().equals(leap.to())) {
                this.path.setNextNodeIndex(i);
                return;
            }
        }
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
        if (this.path != null && !this.path.isDone() && isDropIntoWater(this.path.getNextNode())) return false;
        return this.mob.fallDistance > this.mob.getMaxFallDistance() + FALL_TOLERANCE;
    }

    private boolean isLeaping() {
        return this.mob.getMoveControl() instanceof HunterMoveControl control && control.isLeaping();
    }

    @Override
    protected void followThePath() {
        if (this.path == null) return;
        LeapStep leap = findLeapStep();
        boolean ladderTakeoff = leap != null && leap.atTakeoff() && isLadder(leap.takeoff().asBlockPos());
        if (isOnLadder() && !ladderTakeoff) {
            this.followMode = "ladder";
            followLadder();
        } else if (leap != null) {
            this.followMode = leap.atTakeoff() ? "leap" : "leap, approaching";
            followLeap(leap);
        } else if (isNearDrop()) {
            this.followMode = "precise, near drop";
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

    private @Nullable LeapStep findLeapStep() {
        int index = this.path.getNextNodeIndex();
        int count = this.path.getNodeCount();
        if (index > 0 && index < count && HunterNodeEvaluator.isLeap(this.path.getNode(index - 1), this.path.getNode(index))) {
            return new LeapStep(this.path.getNode(index - 1), this.path.getNode(index), index, true);
        }
        if (index + 1 < count && HunterNodeEvaluator.isLeap(this.path.getNode(index), this.path.getNode(index + 1))) {
            return new LeapStep(this.path.getNode(index), this.path.getNode(index + 1), index + 1, false);
        }
        return null;
    }

    private boolean isApproachingEnd() {
        return this.path.getNextNodeIndex() == this.path.getNodeCount() - 1;
    }

    private void followLeap(LeapStep leap) {
        double reach = 0.5D + this.mob.getBbWidth() / 2.0D;
        if (hasReachedLanding(leap.landing(), reach)) {
            this.path.setNextNodeIndex(leap.landingIndex() + 1);
            this.doStuckDetection(this.getTempMobPos());
            return;
        }
        BlockPos from = leap.takeoff().asBlockPos();
        BlockPos to = leap.landing().asBlockPos();
        boolean standing = this.mob.onGround() || (this.mob.onClimbable() && isLadder(from));
        if (!standing || !(this.mob.getMoveControl() instanceof HunterMoveControl control)) {
            stop();
            return;
        }
        boolean inProgress = control.isLeapInProgress(from, to);
        if (!inProgress && leap.atTakeoff() && !isOver(leap.takeoff(), LEAP_TAKEOFF_RANGE)) {
            stop();
            return;
        }
        control.leap(from, to);
        if (inProgress) {
            holdStuckDetection();
        } else {
            this.doStuckDetection(this.getTempMobPos());
        }
    }

    private void holdStuckDetection() {
        this.lastStuckCheck = this.tick;
        this.lastStuckCheckPos = this.getTempMobPos();
        this.lastTimeoutCheck = this.level.getGameTime();
    }

    private boolean isOver(Node node, double reach) {
        if (!isAbove(node, reach)) return false;
        double floor = BlockProfiles.floorLevel(this.level, node.asBlockPos());
        return this.mob.getY() > floor - UNEVEN_FLOOR_TOLERANCE && this.mob.getY() < floor + LEAP_HEIGHT_TOLERANCE;
    }

    @Override
    public boolean shouldRecomputePath(@NotNull BlockPos pos) {
        if (super.shouldRecomputePath(pos)) return true;
        if (this.path == null || this.path.isDone()) return false;
        for (int i = Math.max(1, this.path.getNextNodeIndex()); i < this.path.getNodeCount(); i++) {
            Node from = this.path.getNode(i - 1);
            Node to = this.path.getNode(i);
            if (HunterNodeEvaluator.isLeap(from, to) && isInLeapCorridor(pos, from, to)) return true;
        }
        return false;
    }

    private static boolean isInLeapCorridor(BlockPos pos, Node from, Node to) {
        if (pos.getY() < Math.min(from.y, to.y) - 1 || pos.getY() > Math.max(from.y, to.y) + LEAP_CORRIDOR_HEIGHT) return false;
        double lineX = to.x - from.x;
        double lineZ = to.z - from.z;
        double length = Math.sqrt(lineX * lineX + lineZ * lineZ);
        double dirX = lineX / length;
        double dirZ = lineZ / length;
        double offsetX = pos.getX() - from.x;
        double offsetZ = pos.getZ() - from.z;
        double along = Mth.clamp(offsetX * dirX + offsetZ * dirZ, -LEAP_CORRIDOR_RUN_UP, length);
        double sideX = offsetX - dirX * along;
        double sideZ = offsetZ - dirZ * along;
        return sideX * sideX + sideZ * sideZ <= LEAP_CORRIDOR_RADIUS * LEAP_CORRIDOR_RADIUS;
    }

    private boolean isAbove(Node node, double reach) {
        return Math.abs(this.mob.getX() - (node.x + 0.5D)) <= reach && Math.abs(this.mob.getZ() - (node.z + 0.5D)) <= reach;
    }

    private boolean hasReachedLanding(Node landing, double reach) {
        if (isOver(landing, reach)) return true;
        if (isLadder(landing.asBlockPos())) {
            return this.mob.onClimbable() && this.mob.getBlockX() == landing.x && this.mob.getBlockZ() == landing.z && Math.abs(this.mob.getBlockY() - landing.y) <= 1;
        }
        return this.mob.isInWater() && isWater(landing.x, landing.y, landing.z) && isAbove(landing, reach);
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
        ThreatField field = ThreatField.EMPTY;
        if (this.mob instanceof Hunter hunter && hunter.getSquad() != null) {
            field = hunter.isWithdrawing() ? hunter.getSquad().retreat().fieldFor(hunter) : hunter.getSquad().retreat().invincibleFieldFor(hunter);
        }
        HunterNodeEvaluator evaluator = (HunterNodeEvaluator) this.nodeEvaluator;
        evaluator.setThreatField(field);
        try {
            Path path = createPathAvoidingStrands(targets, radiusOffset, above, reachRange, maxPathLength);
            this.pendingField = field;
            return path;
        } finally {
            evaluator.setThreatField(ThreatField.EMPTY);
        }
    }

    public @Nullable Path createGroupPath(BlockPos target, HunterNodeEvaluator.GroupRules rules) {
        HunterNodeEvaluator evaluator = (HunterNodeEvaluator) this.nodeEvaluator;
        evaluator.setGroupRules(rules);
        try {
            return createPath(target, 0);
        } finally {
            evaluator.setGroupRules(HunterNodeEvaluator.GroupRules.NONE);
        }
    }

    public boolean isFollowingPlainly() {
        return this.followMode.startsWith("walk");
    }

    @Override
    public boolean moveTo(@Nullable Path newPath, double speedModifier) {
        boolean moving = moveToPath(newPath, speedModifier);
        if (moving) this.pathField = newPath != null && newPath.getNodeCount() > 0 ? this.pendingField : ThreatField.EMPTY;
        return moving;
    }

    public boolean needsReroute() {
        return this.path != null && !this.path.isDone() && !this.pathField.isEmpty() && this.pathField.needsReroute(this.mob, this.path);
    }

    public ThreatField getPathField() {
        return isDone() ? ThreatField.EMPTY : this.pathField;
    }

    private @Nullable Path createPathAvoidingStrands(Set<BlockPos> targets, int radiusOffset, boolean above, int reachRange, float maxPathLength) {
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
        if (path == null || path.canReach() || !(this.mob instanceof Hunter hunter) || !hunter.isRelaxed()) return path;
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
        return probe(standingBlock(target), reachRange, 1.0F).reached();
    }

    public static BlockPos standingBlock(Entity entity) {
        BlockPos pos = entity.blockPosition();
        if (entity.onGround() || entity.isInLiquid() || (entity instanceof LivingEntity living && living.onClimbable())) return pos;
        Level level = entity.level();
        BlockPos.MutableBlockPos cursor = pos.mutable();
        for (int i = 0; i < AIRBORNE_SCAN_DEPTH && cursor.getY() > level.getMinY(); i++) {
            cursor.move(Direction.DOWN);
            if (!level.getBlockState(cursor).getCollisionShape(level, cursor).isEmpty()) return cursor.above();
        }
        return pos;
    }

    public Probe probe(BlockPos target, int reachRange, float scale) {
        return probe(target, reachRange, scale, ThreatField.EMPTY);
    }

    public Probe probe(BlockPos target, int reachRange, float scale, ThreatField field) {
        if (this.mob.getY() < this.level.getMinY()) return new Probe(null, HunterPathFinder.Outcome.CLOSED);
        if (!this.canUpdatePath()) return new Probe(null, HunterPathFinder.Outcome.REACHED);

        float maxPathLength = (float) this.mob.getAttributeValue(Attributes.FOLLOW_RANGE) * scale;
        BlockPos from = this.mob.blockPosition().above();
        int radius = (int) (maxPathLength + PROBE_RADIUS_OFFSET);
        PathNavigationRegion region = new PathNavigationRegion(this.level, from.offset(-radius, -radius, -radius), from.offset(radius, radius, radius));
        HunterNodeEvaluator evaluator = (HunterNodeEvaluator) this.nodeEvaluator;
        evaluator.setIgnoringWaterAvoidance(true);
        evaluator.setThreatField(field);
        Path path;
        try {
            path = this.probeFinder.findPath(region, this.mob, Set.of(target), maxPathLength, reachRange, scale);
        } finally {
            evaluator.setIgnoringWaterAvoidance(false);
            evaluator.setThreatField(ThreatField.EMPTY);
        }
        return new Probe(path, this.probeFinder.lastOutcome());
    }

    public record Probe(@Nullable Path path, HunterPathFinder.Outcome outcome) {

        public boolean reached() {
            return this.outcome == HunterPathFinder.Outcome.REACHED;
        }

        public boolean isKnown() {
            return this.path != null || this.outcome != HunterPathFinder.Outcome.REACHED;
        }

        public @Nullable BlockPos end() {
            Node end = this.path != null ? this.path.getEndNode() : null;
            return end != null ? end.asBlockPos() : null;
        }
    }

    private record LeapStep(Node takeoff, Node landing, int landingIndex, boolean atTakeoff) {
    }
}
