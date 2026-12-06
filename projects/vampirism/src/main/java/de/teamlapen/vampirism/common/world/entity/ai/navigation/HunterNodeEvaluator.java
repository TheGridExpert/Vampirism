package de.teamlapen.vampirism.common.world.entity.ai.navigation;

import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import de.teamlapen.vampirism.common.world.entity.hunter.brain.HunterMoveControl;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.PathNavigationRegion;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.pathfinder.PathfindingContext;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.jetbrains.annotations.NotNull;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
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
    private static final double MIN_LEAP_DISTANCE = 1.5D;
    private static final double MAX_LEAP_DISTANCE = 5.5D;
    private static final int MAX_LEAP_OFFSET = 5;
    private static final int MAX_LEAP_RISE = 1;
    private static final int MAX_LEAP_DROP = 4;
    private static final int LEAP_SECTORS = 16;
    private static final double LEAP_SECTOR_ANGLE = Math.PI * 2.0D / LEAP_SECTORS;
    private static final int LEAPS_PER_SECTOR = 2;
    private static final int MAX_LEAP_CANDIDATES = 12;
    private static final double LADDER_LEAP_ALIGNMENT = 0.5D;
    public static final double RUN_UP_ROOM = 2.0D;
    private static final double RUN_UP_ROOM_STEP = 0.25D;
    public static final double MAX_RUN_UP = 3.0D;
    public static final double RUN_UP_MARGIN = 0.3D;
    private static final float HALF_BLOCK = 0.5F;
    private static final int RELAXED_MAX_LANDING_DAMAGE = 1;
    private static final int COMBAT_MAX_LANDING_DAMAGE = 3;
    private static final float COMBAT_LANDING_HEALTH_SHARE = 0.2F;
    private static final float RELAXED_LEAP_COST = 4.0F;
    private static final float COMBAT_LEAP_COST = 1.0F;
    private static final float RELAXED_LEAP_DIFFICULTY_COST = 4.0F;
    private static final float COMBAT_LEAP_DIFFICULTY_COST = 2.0F;
    private static final float RELAXED_LANDING_DAMAGE_COST = 2.0F;
    private static final float COMBAT_LANDING_DAMAGE_COST = 1.0F;

    private final List<StepMalus> stepMaluses = new ArrayList<>();
    private final Map<LeapKey, BlockedLeap> blockedLeaps = new HashMap<>();
    private final LeapAssessment.Cache leapCache = new LeapAssessment.Cache();
    private final Long2ObjectMap<BlockProfile> positionProfiles = new Long2ObjectOpenHashMap<>();
    private boolean relaxed;
    private boolean avoidingWater;
    private boolean ignoringWaterAvoidance;
    private boolean canDive;
    private ThreatField threatField = ThreatField.EMPTY;
    private GroupRules groupRules = GroupRules.NONE;

    @Override
    public void prepare(@NotNull PathNavigationRegion level, @NotNull Mob mob) {
        super.prepare(level, mob);
        this.stepMaluses.clear();
        this.relaxed = mob instanceof Hunter hunter && hunter.isRelaxed();
        this.avoidingWater = this.relaxed && !this.ignoringWaterAvoidance;
        this.canDive = !this.avoidingWater && mob instanceof Hunter hunter && hunter.isMeleeClass();
    }

    public void setIgnoringWaterAvoidance(boolean ignoring) {
        this.ignoringWaterAvoidance = ignoring;
    }

    @Override
    public void done() {
        restoreStepMaluses();
        this.leapCache.clear();
        this.positionProfiles.clear();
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
        PathType pathType = adjustForTrapdoors(context, x, y, z, super.getPathType(context, x, y, z));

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

    private static PathType adjustForTrapdoors(PathfindingContext context, int x, int y, int z, PathType pathType) {
        if (pathType == PathType.ON_TOP_OF_TRAPDOOR) {
            BlockState below = context.level().getBlockState(new BlockPos(x, y - 1, z));
            if (!(below.getBlock() instanceof TrapDoorBlock)) return pathType;
            return BlockProfiles.of(below).shape() == BlockProfile.Shape.TOP ? checkNeighbourBlocks(context, x, y, z, PathType.WALKABLE) : PathType.OPEN;
        }
        if (pathType != PathType.TRAPDOOR) return pathType;
        BlockState state = context.level().getBlockState(new BlockPos(x, y, z));
        if (!(state.getBlock() instanceof TrapDoorBlock)) return pathType;
        return switch (BlockProfiles.of(state).shape()) {
            case THIN -> adjustForTrapdoors(context, x, y, z, typeAsIfEmpty(context, x, y, z));
            case TOP -> PathType.BLOCKED;
            default -> checkNeighbourBlocks(context, x, y, z, PathType.WALKABLE);
        };
    }

    private static boolean isGroundType(PathType type) {
        return switch (type) {
            case WALKABLE, WATER_BORDER, FIRE_IN_NEIGHBOR, DAMAGING_IN_NEIGHBOR, BIG_MOBS_CLOSE_TO_DANGER -> true;
            default -> false;
        };
    }

    private static PathType typeAsIfEmpty(PathfindingContext context, int x, int y, int z) {
        return switch (context.getPathTypeFromState(x, y - 1, z)) {
            case OPEN, WATER, LAVA, WALKABLE -> PathType.OPEN;
            case FIRE -> PathType.FIRE;
            case DAMAGING -> PathType.DAMAGING;
            case STICKY_HONEY -> PathType.STICKY_HONEY;
            case POWDER_SNOW -> PathType.ON_TOP_OF_POWDER_SNOW;
            case DAMAGE_CAUTIOUS -> PathType.DAMAGE_CAUTIOUS;
            case TRAPDOOR -> PathType.ON_TOP_OF_TRAPDOOR;
            default -> checkNeighbourBlocks(context, x, y, z, PathType.WALKABLE);
        };
    }

    @Override
    protected @Nullable Node findAcceptedNode(int x, int y, int z, int jumpSize, double nodeHeight, Direction travelDirection, PathType blockPathTypeCurrent) {
        Node node = super.findAcceptedNode(x, y, z, jumpSize, nodeHeight, travelDirection, blockPathTypeCurrent);
        if (node == null || node.costMalus < 0.0F || node.y < y - 1) {
            if (isLadder(x, y, z)) return createClimbNode(x, y, z);
            if (isLadder(x, y - 1, z)) return createClimbNode(x, y - 1, z);
        }
        if (node != null && node.type == PathType.BLOCKED && node.y < y && this.getCachedPathType(x, y, z) == PathType.OPEN) {
            Node water = findWaterBelow(x, y, z);
            if (water != null) node = water;
        }
        if (node == null || node.costMalus < 0.0F) return node;
        if (this.entityHeight < 2 && node.type != PathType.WATER && !hasBodySpace(node.x, node.y + 1, node.z)) return null;

        if (node.type == PathType.WALKABLE && this.currentContext.level().getFluidState(node.asBlockPos()).is(FluidTags.WATER)) {
            node.costMalus = Math.max(node.costMalus, this.avoidingWater ? RELAXED_FORD_MALUS : FORD_MALUS);
        } else if (node.type == PathType.WATER && this.avoidingWater) {
            node.costMalus = Math.max(node.costMalus, RELAXED_WATER_MALUS);
        }
        int drop = y - node.y - 1;
        if (drop > 0 && !isWater(node.x, node.y, node.z)) {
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

    public void setThreatField(ThreatField field) {
        this.threatField = field;
    }

    public void setGroupRules(GroupRules rules) {
        this.groupRules = rules;
    }

    @Override
    public int getNeighbors(Node[] neighbors, Node node) {
        int count = collectNeighbors(neighbors, node);
        if (!this.threatField.isEmpty()) addThreatMaluses(neighbors, count);
        if (this.groupRules.edgeMalus() > 0.0F) addEdgeMaluses(neighbors, count);
        return count;
    }

    private void addEdgeMaluses(Node[] neighbors, int count) {
        for (int i = 0; i < count; i++) {
            Node neighbor = neighbors[i];
            if (neighbor.costMalus < 0.0F || neighbor.type == PathType.WATER || isLadder(neighbor.x, neighbor.y, neighbor.z)) continue;
            for (Direction direction : Direction.Plane.HORIZONTAL) {
                if (findEdge(neighbor.x + direction.getStepX(), neighbor.y, neighbor.z + direction.getStepZ()) == Edge.GAP) {
                    addStepMalus(neighbor, this.groupRules.edgeMalus());
                    break;
                }
            }
        }
    }

    private void addThreatMaluses(Node[] neighbors, int count) {
        for (int i = 0; i < count; i++) {
            Node neighbor = neighbors[i];
            if (neighbor.costMalus < 0.0F) continue;
            float malus = this.threatField.malusAt(neighbor.x + 0.5D, neighbor.y, neighbor.z + 0.5D);
            if (malus > 0.0F) addStepMalus(neighbor, malus);
        }
    }

    private int collectNeighbors(Node[] neighbors, Node node) {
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
            return addLeaps(neighbors, count, node, false);
        }

        if (count < neighbors.length && isLadder(node.x, node.y + 1, node.z) && hasBodySpace(node.x, node.y + 1, node.z)) {
            count = addIfValid(neighbors, count, createClimbNode(node.x, node.y + 1, node.z), node);
        }
        if (count < neighbors.length && (isLadder(node.x, node.y - 1, node.z) || isStandable(node.x, node.y - 1, node.z))) {
            count = addIfValid(neighbors, count, createClimbNode(node.x, node.y - 1, node.z), node);
        }

        return this.relaxed ? count : addLeaps(neighbors, count, node, true);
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

    public static PathType pathTypeOf(BlockGetter level, BlockPos pos) {
        return getPathTypeFromState(level, pos);
    }

    public static boolean isLeap(Node from, Node to) {
        return Math.max(Math.abs(to.x - from.x), Math.abs(to.z - from.z)) > 1;
    }

    public void blockLeap(BlockPos from, BlockPos to, LeapBlock reason, long until, long gameTime) {
        forgetExpiredLeaps(gameTime);
        this.blockedLeaps.merge(new LeapKey(from.asLong(), to.asLong()), new BlockedLeap(reason, until), (old, added) -> old.until() >= added.until() ? old : added);
    }

    public List<BlockedLeapEntry> getBlockedLeaps(long gameTime) {
        forgetExpiredLeaps(gameTime);
        List<BlockedLeapEntry> entries = new ArrayList<>();
        this.blockedLeaps.forEach((key, blocked) -> entries.add(new BlockedLeapEntry(BlockPos.of(key.from()), BlockPos.of(key.to()), blocked.reason())));
        return entries;
    }

    private void forgetExpiredLeaps(long gameTime) {
        this.blockedLeaps.values().removeIf(blocked -> blocked.until() <= gameTime);
    }

    private int addLeaps(Node[] neighbors, int count, Node from, boolean onLadder) {
        if (!(this.mob instanceof Hunter hunter) || !(hunter.getMoveControl() instanceof HunterMoveControl)) return count;
        BlockGetter level = this.currentContext.level();
        BlockPos fromPos = from.asBlockPos();
        Direction facing = null;
        int gaps = 0;
        int dips = 0;
        if (onLadder) {
            facing = level.getBlockState(fromPos).getValue(LadderBlock.FACING);
        } else {
            if (!isGroundType(from.type) || !level.getFluidState(fromPos).isEmpty()) return count;
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (dx == 0 && dz == 0) continue;
                    Edge edge = findEdge(from.x + dx, from.y, from.z + dz);
                    if (edge == Edge.GAP) gaps |= edgeBit(dx, dz);
                    if (edge == Edge.DIP) dips |= edgeBit(dx, dz);
                }
            }
            if (gaps == 0 && dips == 0) return count;
        }

        LeapSimulator.Jumper jumper = LeapSimulator.Jumper.of(hunter);
        double fromFloor = onLadder ? from.y : BlockProfiles.floorLevel(level, fromPos);
        for (LeapCandidate candidate : collectLeapCandidates(from, fromFloor, jumper, gaps, dips, facing)) {
            if (count >= neighbors.length) return count;
            Leap leap = evaluateLeap(hunter, jumper, from, candidate);
            if (leap != null && isNeighborValid(leap.landing(), from)) {
                addStepMalus(leap.landing(), leap.cost());
                neighbors[count] = leap.landing();
                count++;
            }
        }
        return count;
    }

    public List<String> explainLeap(PathNavigationRegion region, Hunter hunter, BlockPos fromPos, BlockPos toPos) {
        List<String> lines = new ArrayList<>();
        prepare(region, hunter);
        try {
            BlockGetter level = this.currentContext.level();
            PathType fromType = this.getCachedPathType(fromPos.getX(), fromPos.getY(), fromPos.getZ());
            double fromFloor = BlockProfiles.floorLevel(level, fromPos);
            lines.add(String.format(Locale.ROOT, "Takeoff %s: %s, floor %.3f%s%s", fromPos.toShortString(), fromType, fromFloor,
                    isGroundType(fromType) ? "" : " - not ground, no leaps from here", level.getFluidState(fromPos).isEmpty() ? "" : " - in fluid, no leaps from here"));

            int gaps = 0;
            int dips = 0;
            StringBuilder edges = new StringBuilder("Edges:");
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (dx == 0 && dz == 0) continue;
                    Edge edge = findEdge(fromPos.getX() + dx, fromPos.getY(), fromPos.getZ() + dz);
                    if (edge == Edge.GAP) gaps |= edgeBit(dx, dz);
                    if (edge == Edge.DIP) dips |= edgeBit(dx, dz);
                    edges.append(' ').append(dx).append(',').append(dz).append('=').append(edge.name().toLowerCase(Locale.ROOT));
                }
            }
            lines.add(edges.toString());

            int offsetX = toPos.getX() - fromPos.getX();
            int offsetZ = toPos.getZ() - fromPos.getZ();
            double distance = Math.sqrt(offsetX * offsetX + offsetZ * offsetZ);
            int exit = exitBit(offsetX, offsetZ);
            String exitKind = (gaps & exit) != 0 ? "gap" : (dips & exit) != 0 ? "dip, only landings not lower than the takeoff node" : "none - this direction is not searched";
            lines.add(String.format(Locale.ROOT, "Target %s: distance %.2f%s, first cell is %s", toPos.toShortString(), distance,
                    distance < MIN_LEAP_DISTANCE || distance > MAX_LEAP_DISTANCE ? " - outside the 1.5-5.5 ring" : "", exitKind));

            PathType toType = this.getCachedPathType(toPos.getX(), toPos.getY(), toPos.getZ());
            BlockPos support = BlockProfiles.supportPos(level, toPos);
            BlockProfile supportProfile = profile(support.getX(), support.getY(), support.getZ());
            lines.add(String.format(Locale.ROOT, "Landing node: %s, landable %s, floor %.3f, support %s is %s%s", toType, isLandable(toPos.getX(), toPos.getY(), toPos.getZ()),
                    BlockProfiles.floorLevel(level, toPos), support.toShortString(), supportProfile.shapeName(), supportProfile.isUnsafeToLand() ? " (no_landing/bouncy)" : ""));

            LeapSimulator.Jumper jumper = LeapSimulator.Jumper.of(hunter);
            Node from = this.getNode(fromPos.getX(), fromPos.getY(), fromPos.getZ());
            from.type = fromType;
            List<LeapCandidate> candidates = collectLeapCandidates(from, fromFloor, jumper, gaps, dips, null);
            boolean listed = candidates.stream().anyMatch(candidate -> candidate.pos().getX() == toPos.getX() && candidate.pos().getZ() == toPos.getZ() && candidate.pos().getY() == toPos.getY());
            lines.add(String.format(Locale.ROOT, "Candidates kept after sectors: %d, target %s; quick reach check %s, remembered as blocked %s",
                    candidates.size(), listed ? "included" : "NOT included",
                    LeapSimulator.isReachable(distance, offsetX / distance, offsetZ / distance, BlockProfiles.floorLevel(level, toPos) - fromFloor, jumper, false),
                    isBlockedLeap(from, toPos.getX(), toPos.getY(), toPos.getZ())));

            double runUp = runUpSpeed(fromPos, toPos, jumper);
            lines.add(String.format(Locale.ROOT, "Run speed %.3f, after the available run-up %.3f", jumper.runSpeed(), runUp));
            lines.addAll(LeapSimulator.explain(level, fromPos, toPos, jumper, runUp));
            LeapSimulator.Plan plan = LeapSimulator.plan(level, fromPos, toPos, jumper, () -> runUp);
            if (plan != null) {
                int damage = plan.landingDamage(jumper);
                LeapAssessment assessment = LeapAssessment.assess(level, fromPos, toPos, plan, jumper.halfWidth(), hunter.getHealth(), null);
                lines.add(String.format(Locale.ROOT, "Plan: %s%s, landing damage %d%s, %s%s, S %.2f, cost +%.1f", plan.mode().name().toLowerCase(Locale.ROOT), plan.precise() ? ", precise" : "", damage,
                        isLandingDamageAllowed(damage, hunter.getHealth()) ? "" : " (too much)", assessment.danger().name().toLowerCase(Locale.ROOT),
                        assessment.danger().isAllowed(this.relaxed) ? "" : " (not allowed while relaxed)", assessment.difficulty(), calculateLeapCost(assessment, damage, plan.landing())));
            }
        } finally {
            done();
        }
        return lines;
    }

    private static int edgeBit(int dx, int dz) {
        return 1 << ((dx + 1) * 3 + dz + 1);
    }

    private static int exitBit(int offsetX, int offsetZ) {
        int absX = Math.abs(offsetX);
        int absZ = Math.abs(offsetZ);
        return edgeBit(absX >= absZ ? Integer.signum(offsetX) : 0, absZ >= absX ? Integer.signum(offsetZ) : 0);
    }

    private List<LeapCandidate> collectLeapCandidates(Node from, double fromFloor, LeapSimulator.Jumper jumper, int gaps, int dips, @Nullable Direction facing) {
        List<LeapCandidate> found = new ArrayList<>();
        for (int offsetX = -MAX_LEAP_OFFSET; offsetX <= MAX_LEAP_OFFSET; offsetX++) {
            for (int offsetZ = -MAX_LEAP_OFFSET; offsetZ <= MAX_LEAP_OFFSET; offsetZ++) {
                double distance = Math.sqrt(offsetX * offsetX + offsetZ * offsetZ);
                if (distance < MIN_LEAP_DISTANCE || distance > MAX_LEAP_DISTANCE) continue;
                if (facing != null) {
                    if ((offsetX * facing.getStepX() + offsetZ * facing.getStepZ()) / distance >= LADDER_LEAP_ALIGNMENT) {
                        scanLeapColumn(from, fromFloor, offsetX, offsetZ, distance, jumper, true, from.y - LeapSimulator.MAX_WATER_DROP, found);
                    }
                    continue;
                }
                int exit = exitBit(offsetX, offsetZ);
                if ((gaps & exit) != 0) {
                    scanLeapColumn(from, fromFloor, offsetX, offsetZ, distance, jumper, false, from.y - LeapSimulator.MAX_WATER_DROP, found);
                } else if ((dips & exit) != 0) {
                    scanLeapColumn(from, fromFloor, offsetX, offsetZ, distance, jumper, false, from.y, found);
                }
            }
        }

        found.sort(Comparator.comparingDouble(LeapCandidate::need));
        int[] taken = new int[LEAP_SECTORS];
        int[] takenY = new int[LEAP_SECTORS];
        List<LeapCandidate> chosen = new ArrayList<>();
        for (LeapCandidate candidate : found) {
            int sector = candidate.sector();
            if (taken[sector] >= LEAPS_PER_SECTOR || (taken[sector] > 0 && takenY[sector] == candidate.pos().getY())) continue;
            takenY[sector] = candidate.pos().getY();
            taken[sector]++;
            chosen.add(candidate);
            if (chosen.size() >= MAX_LEAP_CANDIDATES) break;
        }
        return chosen;
    }

    private void scanLeapColumn(Node from, double fromFloor, int offsetX, int offsetZ, double distance, LeapSimulator.Jumper jumper, boolean climbing, int lowestY, List<LeapCandidate> found) {
        int x = from.x + offsetX;
        int z = from.z + offsetZ;
        double dirX = offsetX / distance;
        double dirZ = offsetZ / distance;
        double edge = climbing ? 0.0D : LeapPhysics.takeoffEdge(jumper.halfWidth(), dirX, dirZ);
        double need = distance - edge - LeapPhysics.landingReach(jumper.halfWidth(), dirX, dirZ);
        int sector = Math.floorMod((int) Math.round(Math.atan2(offsetZ, offsetX) / LEAP_SECTOR_ANGLE), LEAP_SECTORS);
        BlockGetter level = this.currentContext.level();
        boolean clear = true;
        boolean ladderFound = false;
        for (int y = from.y + MAX_LEAP_RISE; y >= lowestY; y--) {
            boolean near = y >= from.y - MAX_LEAP_DROP;
            if (!near && !clear) return;
            BlockPos pos = new BlockPos(x, y, z);
            if (isLadder(x, y, z)) {
                if (near && !climbing && !ladderFound) {
                    ladderFound = true;
                    found.add(new LeapCandidate(pos, need, sector));
                }
            } else if (isWater(x, y, z)) {
                double surface = y + level.getFluidState(pos).getHeight(level, pos);
                if (!isWater(x, y + 1, z) && hasBodySpace(x, y + 1, z) && isLeapCandidate(from, pos, distance, dirX, dirZ, surface - fromFloor, jumper, climbing)) {
                    found.add(new LeapCandidate(pos, need, sector));
                }
            } else if (near && isLandable(x, y, z) && isLeapCandidate(from, pos, distance, dirX, dirZ, BlockProfiles.floorLevel(level, pos) - fromFloor, jumper, climbing)) {
                found.add(new LeapCandidate(pos, need, sector));
            }
            if (!isPassable(x, y, z)) clear = false;
        }
    }

    private boolean isLeapCandidate(Node from, BlockPos pos, double distance, double dirX, double dirZ, double rise, LeapSimulator.Jumper jumper, boolean climbing) {
        return LeapSimulator.isReachable(distance, dirX, dirZ, rise, jumper, climbing) && !isBlockedLeap(from, pos.getX(), pos.getY(), pos.getZ());
    }

    private @Nullable Leap evaluateLeap(Hunter hunter, LeapSimulator.Jumper jumper, Node from, LeapCandidate candidate) {
        BlockGetter level = this.currentContext.level();
        BlockPos fromPos = from.asBlockPos();
        LeapSimulator.Plan plan = LeapSimulator.plan(level, fromPos, candidate.pos(), jumper, () -> runUpSpeed(fromPos, candidate.pos(), jumper));
        if (plan == null) return null;
        BlockPos landing = candidate.pos();
        if (plan.landing() == LeapSimulator.Landing.LADDER) {
            BlockPos ladder = new BlockPos(landing.getX(), plan.landingY(), landing.getZ());
            if (isBlockedLeap(from, ladder.getX(), ladder.getY(), ladder.getZ())) return null;
            plan = LeapSimulator.plan(level, fromPos, ladder, jumper, () -> 0.0D);
            if (plan == null || plan.landingY() != ladder.getY()) return null;
            landing = ladder;
        }
        int damage = plan.landingDamage(jumper);
        if (!isLandingDamageAllowed(damage, hunter.getHealth())) return null;
        LeapAssessment assessment = LeapAssessment.assess(level, fromPos, landing, plan, jumper.halfWidth(), hunter.getHealth(), this.leapCache);
        if (!assessment.danger().isAllowed(this.relaxed) || assessment.difficulty() > this.groupRules.maxLeapDifficulty()) return null;
        return new Leap(createLandingNode(plan.landing(), landing), calculateLeapCost(assessment, damage, plan.landing()));
    }

    private double runUpSpeed(BlockPos from, BlockPos to, LeapSimulator.Jumper jumper) {
        LeapSimulator.Line line = LeapSimulator.line(this.currentContext.level(), from, to, jumper);
        if (line == null) return 0.0D;
        LeapSimulator.RunUpGround ground = LeapSimulator.scanRunUp(this.currentContext, from, line, jumper.halfWidth(), RUN_UP_ROOM_STEP, MAX_RUN_UP + RUN_UP_MARGIN);
        if (ground.room() < RUN_UP_ROOM) return 0.0D;
        return ground.speedAfter(0.0D, jumper.runSpeed(), Math.min(MAX_RUN_UP, ground.room() - RUN_UP_MARGIN));
    }

    private boolean isLandingDamageAllowed(int damage, float health) {
        if (this.relaxed) return damage <= RELAXED_MAX_LANDING_DAMAGE;
        return damage <= COMBAT_MAX_LANDING_DAMAGE && damage <= COMBAT_LANDING_HEALTH_SHARE * health;
    }

    private Node createLandingNode(LeapSimulator.Landing landing, BlockPos pos) {
        if (landing == LeapSimulator.Landing.LADDER) return createClimbNode(pos.getX(), pos.getY(), pos.getZ());
        Node node = this.getNode(pos.getX(), pos.getY(), pos.getZ());
        if (landing == LeapSimulator.Landing.WATER && this.getCachedPathType(pos.getX(), pos.getY(), pos.getZ()) == PathType.WATER) {
            node.type = PathType.WATER;
            node.costMalus = Math.max(node.costMalus, this.avoidingWater ? RELAXED_WATER_MALUS : this.mob.getPathfindingMalus(PathType.WATER));
        } else {
            PathType type = this.getCachedPathType(pos.getX(), pos.getY(), pos.getZ());
            node.type = isGroundType(type) ? type : PathType.WALKABLE;
            node.costMalus = Math.max(node.costMalus, this.mob.getPathfindingMalus(node.type));
            if (landing == LeapSimulator.Landing.WATER) {
                node.costMalus = Math.max(node.costMalus, this.avoidingWater ? RELAXED_FORD_MALUS : FORD_MALUS);
            }
        }
        if (isUnderground(pos)) {
            node.costMalus = Math.max(node.costMalus, CAVE_MALUS);
        }
        return node;
    }

    private @Nullable Node findWaterBelow(int x, int y, int z) {
        for (int currentY = y - 1; currentY >= y - LeapSimulator.MAX_WATER_DROP; currentY--) {
            if (isWater(x, currentY, z)) {
                PathType type = this.getCachedPathType(x, currentY, z);
                float malus = this.mob.getPathfindingMalus(type);
                if (malus < 0.0F) return null;
                Node node = this.getNode(x, currentY, z);
                node.type = type;
                node.costMalus = Math.max(node.costMalus, malus);
                return node;
            }
            if (!isPassable(x, currentY, z)) return null;
        }
        return null;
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

    private Edge findEdge(int x, int y, int z) {
        if (isLadder(x, y, z) || isLadder(x, y - 1, z)) return Edge.NONE;
        if (isHazardStrip(x, y, z)) return Edge.GAP;
        BlockProfile feet = profile(x, y, z);
        if (!feet.isPassable() || feet.hasFloor() || !profile(x, y + 1, z).isPassable()) return Edge.NONE;
        BlockProfile below = profile(x, y - 1, z);
        if (below.floor() > 1.0F || (below.hasFloor() && below.floor() >= HALF_BLOCK)) return Edge.NONE;
        if (!this.currentContext.level().getFluidState(new BlockPos(x, y - 1, z)).isEmpty() || isHazardStrip(x, y - 1, z)) return Edge.GAP;
        if (below.hasFloor()) return Edge.DIP;
        BlockProfile deeper = profile(x, y - 2, z);
        return deeper.hasFloor() && deeper.floor() >= HALF_BLOCK ? Edge.DIP : Edge.GAP;
    }

    private boolean isHazardStrip(int x, int y, int z) {
        BlockGetter level = this.currentContext.level();
        BlockPos feet = new BlockPos(x, y, z);
        BlockState state = level.getBlockState(feet);
        if (!state.getFluidState().isEmpty()) return true;
        if (BlockProfiles.hazardOf(this.currentContext.getPathTypeFromState(x, y, z), state) != BlockProfiles.Hazard.NONE) return true;
        return this.currentContext.getPathTypeFromState(x, y - 1, z) == PathType.FIRE;
    }

    private BlockProfile profile(int x, int y, int z) {
        BlockGetter level = this.currentContext.level();
        BlockPos pos = new BlockPos(x, y, z);
        BlockState state = level.getBlockState(pos);
        BlockProfile profile = BlockProfiles.of(state);
        if (profile.isStatic()) return profile;
        return this.positionProfiles.computeIfAbsent(pos.asLong(), _ -> BlockProfiles.at(level, pos, state, CollisionContext.of(this.mob)));
    }

    private boolean isPassable(int x, int y, int z) {
        return profile(x, y, z).shape() == BlockProfile.Shape.EMPTY && this.currentContext.level().getFluidState(new BlockPos(x, y, z)).isEmpty();
    }

    private boolean isLandable(int x, int y, int z) {
        PathType type = this.getCachedPathType(x, y, z);
        if (!isGroundType(type) || this.mob.getPathfindingMalus(type) < 0.0F || isLadder(x, y, z)) return false;
        BlockGetter level = this.currentContext.level();
        BlockPos pos = new BlockPos(x, y, z);
        if (!level.getFluidState(pos).isEmpty()) return false;
        BlockPos support = BlockProfiles.supportPos(level, pos);
        return !profile(support.getX(), support.getY(), support.getZ()).isUnsafeToLand();
    }

    private float calculateLeapCost(LeapAssessment assessment, int landingDamage, LeapSimulator.Landing landing) {
        float base = this.relaxed ? RELAXED_LEAP_COST : COMBAT_LEAP_COST;
        float difficulty = this.relaxed ? RELAXED_LEAP_DIFFICULTY_COST : COMBAT_LEAP_DIFFICULTY_COST;
        float damage = this.relaxed ? RELAXED_LANDING_DAMAGE_COST : COMBAT_LANDING_DAMAGE_COST;
        float cost = base + difficulty * (float) assessment.difficulty() + assessment.danger().cost(this.relaxed) + damage * landingDamage;
        if (landing == LeapSimulator.Landing.WATER) {
            cost += this.avoidingWater ? RELAXED_WATER_ENTRY_MALUS : WATER_ENTRY_MALUS;
        }
        return cost * this.groupRules.leapCostFactor();
    }

    private boolean isBlockedLeap(Node from, int x, int y, int z) {
        BlockedLeap blocked = this.blockedLeaps.get(new LeapKey(BlockPos.asLong(from.x, from.y, from.z), BlockPos.asLong(x, y, z)));
        return blocked != null && blocked.until() > this.mob.level().getGameTime();
    }

    public enum LeapBlock {
        FAILED, REFUSED, ABORTED
    }

    private enum Edge {
        NONE, DIP, GAP
    }

    public record BlockedLeapEntry(BlockPos from, BlockPos to, LeapBlock reason) {}

    public record GroupRules(float leapCostFactor, double maxLeapDifficulty, float edgeMalus) {

        public static final GroupRules NONE = new GroupRules(1.0F, Double.MAX_VALUE, 0.0F);
    }

    private record BlockedLeap(LeapBlock reason, long until) {}

    private record LeapKey(long from, long to) {}

    private record Leap(Node landing, float cost) {}

    private record LeapCandidate(BlockPos pos, double need, int sector) {}

    private record StepMalus(Node node, float base) {}
}
