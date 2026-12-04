package de.teamlapen.vampirism.common.world.entity.ai.navigation;

import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import de.teamlapen.vampirism.common.world.entity.hunter.brain.HunterMoveControl;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.PathNavigationRegion;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.pathfinder.PathfindingContext;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class HunterNodeEvaluator extends WalkNodeEvaluator {

    private static final float FORD_MALUS = 1.0F;
    private static final float RELAXED_FORD_MALUS = 4.0F;
    private static final float RELAXED_WATER_MALUS = 16.0F;
    public static final float WATER_MALUS = 2.0F;
    private static final float WATER_ENTRY_MALUS = 6.0F;
    private static final float RELAXED_WATER_ENTRY_MALUS = 48.0F;
    private static final float CURRENT_MALUS = 4.0F;
    private static final double MIN_CURRENT = 0.05D;
    private static final int MAX_TRACE_STEPS = 1024;
    private static final float CAVE_MALUS = 4.0F;
    private static final int MIN_CAVE_DEPTH = 4;
    private static final float DROP_MALUS = 2.0F;
    private static final float CLIMB_MALUS = 0.5F;
    private static final int MAX_LEAP_STEPS = 4;
    private static final double MAX_LEAP_DISTANCE = 4.5D;
    private static final float LEAP_COST = 2.0F;
    private static final float RISKY_LEAP_COST = 8.0F;
    private static final double SAFE_FALL = 3.0D;
    private static final double ARC_SAMPLE = 0.25D;
    private static final long FAILED_LEAP_MEMORY = 1200L;

    private final List<StepMalus> stepMaluses = new ArrayList<>();
    private final Map<LeapKey, Long> failedLeaps = new HashMap<>();
    private boolean avoidingWater;
    private boolean ignoringWaterAvoidance;
    private boolean canDive;

    @Override
    public void prepare(@NotNull PathNavigationRegion level, @NotNull Mob mob) {
        super.prepare(level, mob);
        this.stepMaluses.clear();
        this.avoidingWater = !this.ignoringWaterAvoidance && mob instanceof Hunter hunter && hunter.isAvoidingWater();
        this.canDive = !this.avoidingWater && mob instanceof Hunter hunter && hunter.isMeleeClass();
    }

    public void setIgnoringWaterAvoidance(boolean ignoring) {
        this.ignoringWaterAvoidance = ignoring;
    }

    @Override
    public void done() {
        restoreStepMaluses();
        super.done();
    }

    @Override
    public @NotNull PathType getPathTypeOfMob(@NotNull PathfindingContext context, int x, int y, int z, @NotNull Mob mob) {
        PathType pathType = super.getPathTypeOfMob(context, x, y, z, mob);

        BlockState blockState = context.level().getBlockState(new BlockPos(x, y, z));
        if (blockState.getBlock() instanceof FenceGateBlock) {
            boolean isOpen = blockState.getValue(FenceGateBlock.OPEN);
            if (isOpen) {
                return PathType.WALKABLE_DOOR;
            } else {
                return this.canOpenDoors() ? PathType.WALKABLE_DOOR : PathType.DOOR_WOOD_CLOSED;
            }
        }

        if (pathType == PathType.WATER && mob instanceof Hunter && Hunter.isShallowWater(mob.level(), new BlockPos(x, y + 1, z))) {
            return PathType.WALKABLE;
        }

        return pathType;
    }

    @Override
    public @NotNull PathType getPathType(@NotNull PathfindingContext context, int x, int y, int z) {
        PathType pathType = super.getPathType(context, x, y, z);

        BlockState blockState = context.level().getBlockState(new BlockPos(x, y, z));
        if (blockState.getBlock() instanceof FenceGateBlock) {
            boolean isOpen = blockState.getValue(FenceGateBlock.OPEN);
            return isOpen ? PathType.WALKABLE_DOOR : PathType.DOOR_WOOD_CLOSED;
        }

        if (pathType == PathType.WATER && this.mob instanceof Hunter && Hunter.isShallowWater(this.mob.level(), new BlockPos(x, y + 1, z))) {
            return PathType.WALKABLE;
        }

        return pathType;
    }

    @Override
    protected @Nullable Node findAcceptedNode(int x, int y, int z, int jumpSize, double nodeHeight, Direction travelDirection, PathType blockPathTypeCurrent) {
        Node node = super.findAcceptedNode(x, y, z, jumpSize, nodeHeight, travelDirection, blockPathTypeCurrent);
        if (node == null || node.costMalus < 0.0F || node.y < y - 1) {
            if (isLadder(x, y, z)) return createClimbNode(x, y, z);
            if (isLadder(x, y - 1, z)) return createClimbNode(x, y - 1, z);
        }
        if (node == null || node.costMalus < 0.0F) return node;
        if (this.entityHeight < 2 && node.type != PathType.WATER && !hasBodySpace(node.x, node.y + 1, node.z)) return null;

        if (node.type == PathType.WALKABLE && this.currentContext.level().getFluidState(node.asBlockPos()).is(FluidTags.WATER)) {
            node.costMalus = Math.max(node.costMalus, this.avoidingWater ? RELAXED_FORD_MALUS : FORD_MALUS);
        } else if (node.type == PathType.WATER && this.avoidingWater) {
            node.costMalus = Math.max(node.costMalus, RELAXED_WATER_MALUS);
        }
        int drop = y - node.y - 1;
        if (drop > 0) {
            node.costMalus = Math.max(node.costMalus, drop * DROP_MALUS);
        }
        if (isUnderground(node.asBlockPos())) {
            node.costMalus = Math.max(node.costMalus, CAVE_MALUS);
        }

        return node;
    }

    @Override
    public Node getStart() {
        BlockPos feet = this.mob.blockPosition();
        if (isLadder(feet.getX(), feet.getY(), feet.getZ())) {
            return this.getStartNode(feet);
        }
        if (!this.mob.onGround() && isLadder(feet.getX(), feet.getY() - 1, feet.getZ())) {
            return this.getStartNode(feet.below());
        }
        if (this.canDive && this.mob.isUnderWater() && isWater(feet.getX(), feet.getY(), feet.getZ())) {
            return this.getStartNode(feet);
        }

        return super.getStart();
    }

    @Override
    public int getNeighbors(Node[] neighbors, Node node) {
        restoreStepMaluses();
        node.walkedDistance = getWalkedDistance(node);
        boolean onLadder = isLadder(node.x, node.y, node.z);
        int count = filterNeighbors(neighbors, super.getNeighbors(neighbors, node), node, onLadder);
        if (this.canDive && node.type == PathType.WATER) {
            count = addSwimNeighbors(neighbors, count, node);
        }
        addWaterEntryMaluses(neighbors, count, node);
        addCurrentMaluses(neighbors, count, node);
        if (!onLadder) {
            return addLeaps(neighbors, count, node);
        }

        if (count < neighbors.length && isLadder(node.x, node.y + 1, node.z) && hasBodySpace(node.x, node.y + 1, node.z)) {
            count = addIfValid(neighbors, count, createClimbNode(node.x, node.y + 1, node.z), node);
        }
        if (count < neighbors.length && (isLadder(node.x, node.y - 1, node.z) || isStandable(node.x, node.y - 1, node.z))) {
            count = addIfValid(neighbors, count, createClimbNode(node.x, node.y - 1, node.z), node);
        }

        return count;
    }

    private int filterNeighbors(Node[] neighbors, int count, Node current, boolean onLadder) {
        int kept = 0;
        for (int i = 0; i < count; i++) {
            Node neighbor = neighbors[i];
            boolean diagonal = neighbor.x != current.x && neighbor.z != current.z;
            if (diagonal && (onLadder || isLadder(neighbor.x, neighbor.y, neighbor.z))) continue;
            if (onLadder && (neighbor.y < current.y || neighbor.costMalus < 0.0F || neighbor.type == PathType.OPEN || neighbor.type == PathType.BLOCKED)) continue;
            neighbors[kept++] = neighbor;
        }
        return kept;
    }

    private int addIfValid(Node[] neighbors, int count, Node candidate, Node current) {
        if (isNeighborValid(candidate, current)) {
            neighbors[count++] = candidate;
        }
        return count;
    }

    private Node createClimbNode(int x, int y, int z) {
        Node node = this.getNode(x, y, z);
        node.type = PathType.WALKABLE;
        node.costMalus = Math.max(node.costMalus, CLIMB_MALUS);

        return node;
    }

    private boolean isLadder(int x, int y, int z) {
        return this.currentContext.level().getBlockState(new BlockPos(x, y, z)).getBlock() instanceof LadderBlock;
    }

    private boolean hasBodySpace(int x, int y, int z) {
        BlockPos feet = new BlockPos(x, y, z);
        return this.currentContext.level().getBlockState(feet).getCollisionShape(this.currentContext.level(), feet).isEmpty() || isLadder(x, y, z);
    }

    private boolean isStandable(int x, int y, int z) {
        BlockPos below = new BlockPos(x, y - 1, z);
        return hasBodySpace(x, y, z) && hasBodySpace(x, y + 1, z) && this.currentContext.level().getBlockState(below).isFaceSturdy(this.currentContext.level(), below, Direction.UP);
    }

    private boolean isUnderground(BlockPos pos) {
        Level level = this.mob.level();
        if (!level.dimensionType().hasSkyLight() || level.getBrightness(LightLayer.SKY, pos) > 0) return false;
        return pos.getY() < level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, pos.getX(), pos.getZ()) - MIN_CAVE_DEPTH;
    }

    public static boolean isLeap(Node from, Node to) {
        return Math.max(Math.abs(to.x - from.x), Math.abs(to.z - from.z)) > 1;
    }

    public void rememberFailedLeap(BlockPos from, BlockPos to, long gameTime) {
        this.failedLeaps.values().removeIf(until -> until <= gameTime);
        this.failedLeaps.put(new LeapKey(from.asLong(), to.asLong()), gameTime + FAILED_LEAP_MEMORY);
    }

    private int addLeaps(Node[] neighbors, int count, Node from) {
        if (!(this.mob instanceof Hunter hunter) || !(hunter.getMoveControl() instanceof HunterMoveControl)) return count;
        BlockPos fromPos = from.asBlockPos();
        if (from.type != PathType.WALKABLE || !this.currentContext.level().getFluidState(fromPos).isEmpty()) return count;

        double fromFloor = getFloorLevel(fromPos);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (count >= neighbors.length) return count;
                if ((dx == 0 && dz == 0) || !isGap(from.x + dx, from.y, from.z + dz)) continue;
                Leap leap = findLanding(hunter, from, fromFloor, dx, dz);
                if (leap != null && isNeighborValid(leap.landing(), from)) {
                    addStepMalus(leap.landing(), leap.cost());
                    neighbors[count] = leap.landing();
                    count++;
                }
            }
        }
        return count;
    }

    private static float getWalkedDistance(Node node) {
        float walked = 0.0F;
        Node step = node;
        for (int i = 0; step.cameFrom != null && i < MAX_TRACE_STEPS; i++) {
            walked += step.distanceTo(step.cameFrom);
            step = step.cameFrom;
        }
        return walked;
    }

    private int addSwimNeighbors(Node[] neighbors, int count, Node from) {
        int top = this.entityHeight < 2 ? 1 : 2;
        if (count < neighbors.length && isWater(from.x, from.y + 1, from.z) && hasBodySpace(from.x, from.y + top, from.z)) {
            count = addIfValid(neighbors, count, createSwimNode(from.x, from.y + 1, from.z), from);
        }
        if (count < neighbors.length && isWater(from.x, from.y - 1, from.z) && hasBodySpace(from.x, from.y - 1, from.z)) {
            count = addIfValid(neighbors, count, createSwimNode(from.x, from.y - 1, from.z), from);
        }
        return count;
    }

    private Node createSwimNode(int x, int y, int z) {
        Node node = this.getNode(x, y, z);
        node.type = PathType.WATER;
        node.costMalus = Math.max(node.costMalus, this.mob.getPathfindingMalus(PathType.WATER));
        return node;
    }

    private boolean isWater(int x, int y, int z) {
        return this.currentContext.level().getFluidState(new BlockPos(x, y, z)).is(FluidTags.WATER);
    }

    private void addCurrentMaluses(Node[] neighbors, int count, Node from) {
        BlockGetter level = this.currentContext.level();
        for (int i = 0; i < count; i++) {
            Node neighbor = neighbors[i];
            BlockPos pos = neighbor.asBlockPos();
            FluidState fluid = level.getFluidState(pos);
            if (!fluid.is(FluidTags.WATER) || fluid.isSource()) continue;

            Vec3 flow = fluid.getFlow(level, pos);
            double flowLength = Math.sqrt(flow.x * flow.x + flow.z * flow.z);
            int dx = neighbor.x - from.x;
            int dz = neighbor.z - from.z;
            double stepLength = Math.sqrt(dx * dx + dz * dz);
            if (flowLength < MIN_CURRENT || stepLength == 0.0D) continue;

            double along = (dx * flow.x + dz * flow.z) / (flowLength * stepLength);
            addStepMalus(neighbor, (float) (CURRENT_MALUS * (1.0D - along) / 2.0D));
        }
    }

    private void addWaterEntryMaluses(Node[] neighbors, int count, Node from) {
        if (from.type == PathType.WATER) return;
        for (int i = 0; i < count; i++) {
            if (neighbors[i].type == PathType.WATER) {
                addStepMalus(neighbors[i], this.avoidingWater ? RELAXED_WATER_ENTRY_MALUS : WATER_ENTRY_MALUS);
            }
        }
    }

    private void addStepMalus(Node node, float cost) {
        this.stepMaluses.add(new StepMalus(node, node.costMalus));
        node.costMalus += cost;
    }

    private void restoreStepMaluses() {
        for (int i = this.stepMaluses.size() - 1; i >= 0; i--) {
            StepMalus malus = this.stepMaluses.get(i);
            malus.node().costMalus = malus.base();
        }
        this.stepMaluses.clear();
    }

    private @Nullable Leap findLanding(Hunter hunter, Node from, double fromFloor, int dx, int dz) {
        double length = Math.sqrt(dx * dx + dz * dz);
        double dirX = dx / length;
        double dirZ = dz / length;
        double halfWidth = hunter.getBbWidth() / 2.0D;
        for (int step = 2; step <= MAX_LEAP_STEPS; step++) {
            int x = from.x + dx * step;
            int z = from.z + dz * step;
            double distance = length * step;
            if (distance > MAX_LEAP_DISTANCE) return null;

            for (int y = from.y + 1; y >= from.y - 1; y--) {
                if (!isLandable(x, y, z)) continue;
                BlockPos pos = new BlockPos(x, y, z);
                double toFloor = getFloorLevel(pos);
                double rise = toFloor - fromFloor;
                if (-rise > hunter.getMaxFallDistance() || fromFloor + LeapPhysics.APEX - toFloor > SAFE_FALL) continue;
                if (!LeapPhysics.canLeap(distance, rise, halfWidth, dirX, dirZ) || isFailedLeap(from, x, y, z)) continue;

                LeapArc arc = traceArc(from, x, y, z, fromFloor, toFloor, hunter.getDropFallDistance());
                if (arc == LeapArc.BLOCKED) continue;

                Node node = this.getNode(x, y, z);
                node.type = PathType.WALKABLE;
                node.costMalus = Math.max(node.costMalus, this.mob.getPathfindingMalus(PathType.WALKABLE));
                if (isUnderground(pos)) {
                    node.costMalus = Math.max(node.costMalus, CAVE_MALUS);
                }
                return new Leap(node, arc == LeapArc.RISKY ? RISKY_LEAP_COST : LEAP_COST);
            }
            if (!isGap(x, from.y, z)) return null;
        }
        return null;
    }

    private LeapArc traceArc(Node from, int toX, int toY, int toZ, double fromFloor, double toFloor, int safeDepth) {
        BlockGetter level = this.currentContext.level();
        double halfWidth = this.mob.getBbWidth() / 2.0D;
        int top = Mth.floor(Math.max(fromFloor, toFloor) + LeapPhysics.APEX + this.mob.getBbHeight());
        int low = Math.min(from.y, toY);
        double dx = toX - from.x;
        double dz = toZ - from.z;
        int samples = Mth.ceil(Math.sqrt(dx * dx + dz * dz) / ARC_SAMPLE);
        LongSet checked = new LongOpenHashSet();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        boolean risky = false;
        for (int i = 0; i <= samples; i++) {
            double part = (double) i / samples;
            double centerX = from.x + 0.5D + dx * part;
            double centerZ = from.z + 0.5D + dz * part;
            for (int x = Mth.floor(centerX - halfWidth); x <= Mth.floor(centerX + halfWidth); x++) {
                for (int z = Mth.floor(centerZ - halfWidth); z <= Mth.floor(centerZ + halfWidth); z++) {
                    if (!checked.add(BlockPos.asLong(x, 0, z))) continue;
                    boolean takeoff = x == from.x && z == from.z;
                    boolean landing = x == toX && z == toZ;
                    int bottom = takeoff ? from.y : landing ? toY : low;
                    for (int y = bottom; y <= top; y++) {
                        cursor.set(x, y, z);
                        if (!level.getBlockState(cursor).getCollisionShape(level, cursor).isEmpty()) return LeapArc.BLOCKED;
                    }
                    if (!takeoff && !landing && isDeepOrHot(level, cursor, x, low, z, safeDepth)) {
                        risky = true;
                    }
                }
            }
        }
        return risky ? LeapArc.RISKY : LeapArc.CLEAR;
    }

    private static boolean isDeepOrHot(BlockGetter level, BlockPos.MutableBlockPos cursor, int x, int low, int z, int safeDepth) {
        for (int y = low - 1; y >= low - safeDepth - 1; y--) {
            cursor.set(x, y, z);
            FluidState fluid = level.getFluidState(cursor);
            if (fluid.is(FluidTags.LAVA)) return true;
            if (!fluid.isEmpty() || !level.getBlockState(cursor).getCollisionShape(level, cursor).isEmpty()) return false;
        }
        return true;
    }

    private boolean isGap(int x, int y, int z) {
        if (isLadder(x, y, z) || isLadder(x, y - 1, z) || !hasBodySpace(x, y, z) || !hasBodySpace(x, y + 1, z)) return false;
        BlockGetter level = this.currentContext.level();
        BlockPos below = new BlockPos(x, y - 1, z);
        return level.getBlockState(below).getCollisionShape(level, below).isEmpty();
    }

    private boolean isLandable(int x, int y, int z) {
        PathType type = this.getCachedPathType(x, y, z);
        if (type != PathType.WALKABLE || this.mob.getPathfindingMalus(type) < 0.0F || isLadder(x, y, z)) return false;
        return this.currentContext.level().getFluidState(new BlockPos(x, y, z)).isEmpty();
    }

    private boolean isFailedLeap(Node from, int x, int y, int z) {
        Long until = this.failedLeaps.get(new LeapKey(BlockPos.asLong(from.x, from.y, from.z), BlockPos.asLong(x, y, z)));
        return until != null && until > this.mob.level().getGameTime();
    }

    private enum LeapArc {
        CLEAR, RISKY, BLOCKED
    }

    private record LeapKey(long from, long to) {}

    private record Leap(Node landing, float cost) {}

    private record StepMalus(Node node, float base) {}
}
