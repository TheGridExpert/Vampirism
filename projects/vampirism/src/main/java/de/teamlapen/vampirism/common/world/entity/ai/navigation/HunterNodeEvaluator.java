package de.teamlapen.vampirism.common.world.entity.ai.navigation;

import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import de.teamlapen.vampirism.common.world.entity.hunter.brain.HunterMoveControl;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.PathNavigationRegion;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.PowderSnowBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.pathfinder.PathfindingContext;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import net.minecraft.world.phys.AABB;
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
import java.util.Objects;

public class HunterNodeEvaluator extends WalkNodeEvaluator {

    private static final float FORD_MALUS = 1.0F;
    private static final float CORNER_STEP_MALUS = 1.0F;
    private static final double MAX_CORNER_RISE = 1.1D;
    private static final float RELAXED_FORD_MALUS = 4.0F;
    private static final float RELAXED_WATER_MALUS = 16.0F;
    public static final float WATER_MALUS = 2.0F;
    private static final float WATER_ENTRY_MALUS = 6.0F;
    private static final float RELAXED_WATER_ENTRY_MALUS = 48.0F;
    private static final float CURRENT_MALUS = 4.0F;
    private static final double START_FLOOR_TOLERANCE = 0.05D;
    private static final double START_LOW_FLOOR = 0.5D;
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
    private static final float WEB_MALUS = 4.0F;
    private static final float UNCUTTABLE_WEB_MALUS = 16.0F;
    private static final float RELAXED_HAZARD_MALUS = 48.0F;
    private static final float COMBAT_HAZARD_MALUS = 24.0F;
    private static final float FLIP_MALUS = 2.0F;
    private static final double PLANNED_FLIP_REACH = 4.0D;
    private static final double STEP_CLEARANCE = 0.6D;
    private static final double HEAD_CLEARANCE = 0.05D;

    private final List<StepMalus> stepMaluses = new ArrayList<>();
    private final Map<LeapKey, BlockedLeap> blockedLeaps = new HashMap<>();
    private final Long2ObjectMap<Doubt> doubtedPassages = new Long2ObjectOpenHashMap<>();
    private final LeapAssessment.Cache leapCache = new LeapAssessment.Cache();
    private final Long2ObjectMap<BlockProfile> positionProfiles = new Long2ObjectOpenHashMap<>();
    private final Long2ObjectMap<List<PassageNode.Flip>> nodeFlips = new Long2ObjectOpenHashMap<>();
    private final Long2ObjectMap<BlockState> hypothetical = new Long2ObjectOpenHashMap<>();
    private boolean relaxed;
    private boolean avoidingWater;
    private boolean ignoringWaterAvoidance;
    private boolean probing;
    private boolean canDive;
    private boolean cutsWebs;
    private boolean hazardsAllowed;
    private boolean hazardSeen;
    private boolean flipping;
    private boolean slowFalling;
    private float dropBudget;
    private long gameTime;
    private ThreatField threatField = ThreatField.EMPTY;
    private GroupRules groupRules = GroupRules.NONE;

    @Override
    public void prepare(@NotNull PathNavigationRegion level, @NotNull Mob mob) {
        super.prepare(level, mob);
        this.stepMaluses.clear();
        this.nodeFlips.clear();
        this.relaxed = mob instanceof Hunter hunter && hunter.isRelaxed();
        this.avoidingWater = this.relaxed && !this.ignoringWaterAvoidance;
        this.canDive = !this.avoidingWater && mob instanceof Hunter hunter && hunter.isMeleeClass();
        this.cutsWebs = HunterPathNavigation.canCutWebs(mob);
        this.hazardSeen = false;
        this.flipping = mob instanceof Hunter && mob.getMoveControl() instanceof HunterMoveControl;
        this.dropBudget = mob instanceof Hunter hunter && hunter.isAllowingDrops() ? hunter.getDescent().damageBudget() : 0.0F;
        this.slowFalling = mob.hasEffect(MobEffects.SLOW_FALLING);
        this.gameTime = mob.level().getGameTime();
        forgetExpiredDoubts(this.gameTime);
    }

    public void setIgnoringWaterAvoidance(boolean ignoring) {
        this.ignoringWaterAvoidance = ignoring;
    }

    public void setProbing(boolean probing) {
        this.probing = probing;
    }

    public int reachSignature(Mob mob) {
        boolean relaxed = mob instanceof Hunter hunter && hunter.isRelaxed();
        boolean melee = mob instanceof Hunter hunter && hunter.isMeleeClass();
        float drops = mob instanceof Hunter hunter && hunter.isAllowingDrops() ? hunter.getDescent().damageBudget() : 0.0F;
        int landing = relaxed ? Math.max(RELAXED_MAX_LANDING_DAMAGE, (int) drops) : Math.min(COMBAT_MAX_LANDING_DAMAGE, Mth.floor(COMBAT_LANDING_HEALTH_SHARE * mob.getHealth()));
        return Objects.hash(relaxed, melee, HunterPathNavigation.canCutWebs(mob), mob.hasEffect(MobEffects.SLOW_FALLING), drops, landing, this.groupRules);
    }

    public void setHazardsAllowed(boolean allowed) {
        this.hazardsAllowed = allowed;
    }

    public boolean hazardSeen() {
        return this.hazardSeen;
    }

    public static boolean isHazard(BlockGetter level, BlockPos pos, PathType type, Mob mob) {
        return switch (type) {
            case FIRE, DAMAGING, POWDER_SNOW -> true;
            case ON_TOP_OF_POWDER_SNOW -> !PowderSnowBlock.canEntityWalkOnPowderSnow(mob);
            case DAMAGE_CAUTIOUS -> level.getBlockState(pos).is(Blocks.WITHER_ROSE);
            default -> false;
        };
    }

    private boolean isHazardNode(int x, int y, int z, PathType type) {
        return isHazard(this.currentContext.level(), new BlockPos(x, y, z), type, this.mob);
    }

    private boolean rejectsHazard(int x, int y, int z, PathType type) {
        if (!isHazardNode(x, y, z, type)) return false;
        if (this.hazardsAllowed) return false;
        this.hazardSeen = true;
        return true;
    }

    private float hazardMalus() {
        return this.relaxed ? RELAXED_HAZARD_MALUS : COMBAT_HAZARD_MALUS;
    }

    @Override
    public void done() {
        restoreStepMaluses();
        this.leapCache.clear();
        this.positionProfiles.clear();
        this.nodeFlips.clear();
        this.hypothetical.clear();
        super.done();
    }

    @Override
    public @NotNull PathType getPathTypeOfMob(@NotNull PathfindingContext context, int x, int y, int z, @NotNull Mob mob) {
        if (this.entityHeight >= 2 && isClosedHatch(stateAt(context, x, y + 1, z))) return PathType.BLOCKED;
        PathType pathType = super.getPathTypeOfMob(context, x, y, z, mob);

        BlockState blockState = stateAt(context, x, y, z);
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
        if (isStanding(pathType, mob) && standsOnTreachery(context, x, y, z, mob.level().getGameTime())) {
            return PathType.BLOCKED;
        }

        return pathType;
    }

    @Override
    public @NotNull PathType getPathType(@NotNull PathfindingContext context, int x, int y, int z) {
        PathType pathType = adjustForTrapdoors(context, x, y, z, cellType(context, x, y, z));

        BlockState blockState = stateAt(context, x, y, z);
        if (blockState.getBlock() instanceof FenceGateBlock) {
            boolean isOpen = blockState.getValue(FenceGateBlock.OPEN);
            return isOpen ? PathType.WALKABLE_DOOR : PathType.DOOR_WOOD_CLOSED;
        }

        if (pathType == PathType.WATER && this.mob instanceof Hunter && Hunter.isShallowWater(this.mob.level(), new BlockPos(x, y + 1, z))) {
            return PathType.WALKABLE;
        }

        return pathType;
    }

    private PathType cellType(PathfindingContext context, int x, int y, int z) {
        if (this.hypothetical.isEmpty()) return super.getPathType(context, x, y, z);
        PathType own = stateType(context, x, y, z);
        return own == PathType.OPEN && y >= context.level().getMinY() + 1 ? typeAsIfEmpty(context, x, y, z) : own;
    }

    private PathType stateType(PathfindingContext context, int x, int y, int z) {
        BlockState override = this.hypothetical.isEmpty() ? null : this.hypothetical.get(BlockPos.asLong(x, y, z));
        if (override == null) return context.getPathTypeFromState(x, y, z);
        BlockPos pos = new BlockPos(x, y, z);
        return getPathTypeFromState(new OverrideView(context.level(), pos, override), pos);
    }

    private BlockState stateAt(PathfindingContext context, int x, int y, int z) {
        BlockState override = this.hypothetical.isEmpty() ? null : this.hypothetical.get(BlockPos.asLong(x, y, z));
        return override != null ? override : context.level().getBlockState(new BlockPos(x, y, z));
    }

    private static boolean isClosedHatch(BlockState state) {
        return state.getBlock() instanceof TrapDoorBlock && !Passages.isOpen(state);
    }

    private PathType adjustForTrapdoors(PathfindingContext context, int x, int y, int z, PathType pathType) {
        if (pathType == PathType.ON_TOP_OF_TRAPDOOR) {
            BlockState below = stateAt(context, x, y - 1, z);
            if (!(below.getBlock() instanceof TrapDoorBlock)) return pathType;
            return BlockProfiles.of(below).shape() == BlockProfile.Shape.TOP ? checkNeighbourBlocks(context, x, y, z, PathType.WALKABLE) : PathType.OPEN;
        }
        if (pathType != PathType.TRAPDOOR) return pathType;
        BlockState state = stateAt(context, x, y, z);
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

    private static boolean isStanding(PathType type, Mob mob) {
        return (isGroundType(type) || type == PathType.WALKABLE_DOOR) && mob.getPathfindingMalus(type) >= 0.0F;
    }

    private PathType typeAsIfEmpty(PathfindingContext context, int x, int y, int z) {
        return switch (stateType(context, x, y - 1, z)) {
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
        if (rejectsHazard(node.x, node.y, node.z, node.type)) return null;
        if (isHazardNode(node.x, node.y, node.z, node.type)) node.costMalus = Math.max(node.costMalus, hazardMalus());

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
        if (this.mob.onGround() && !this.mob.isInWater()) {
            double floor = BlockProfiles.floorLevel(this.currentContext.level(), feet);
            if (floor - feet.getY() <= START_LOW_FLOOR && Math.abs(floor - this.mob.getY()) < START_FLOOR_TOLERANCE) {
                return this.getStartNode(feet);
            }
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
        addWebMaluses(neighbors, count);
        return count;
    }

    private void addWebMaluses(Node[] neighbors, int count) {
        BlockGetter level = this.currentContext.level();
        for (int i = 0; i < count; i++) {
            Node neighbor = neighbors[i];
            if (neighbor.costMalus < 0.0F) continue;
            if (HunterPathNavigation.isWeb(level, new BlockPos(neighbor.x, neighbor.y, neighbor.z)) || HunterPathNavigation.isWeb(level, new BlockPos(neighbor.x, neighbor.y + 1, neighbor.z))) {
                addStepMalus(neighbor, this.cutsWebs ? WEB_MALUS : UNCUTTABLE_WEB_MALUS);
            }
        }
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
        if (!onLadder && node.type != PathType.WATER) count = addCornerSteps(neighbors, count, node);
        if (this.canDive && node.type == PathType.WATER) {
            count = addSwimNeighbors(neighbors, count, node);
        }
        if (this.flipping) {
            if (!onLadder) count = addFlipNeighbors(neighbors, count, node);
            count = checkPassages(neighbors, count, node);
        }
        addWaterEntryMaluses(neighbors, count, node);
        addCurrentMaluses(neighbors, count, node);
        if (!onLadder) {
            count = addLadderGrabs(neighbors, count, node);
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

    private int addLadderGrabs(Node[] neighbors, int count, Node from) {
        if (!isStandable(from.x, from.y, from.z) || !hasBodySpace(from.x, from.y + 2, from.z)) return count;
        if (count < neighbors.length && isLadder(from.x, from.y + 1, from.z)) {
            count = addIfValid(neighbors, count, createClimbNode(from.x, from.y + 1, from.z), from);
        }
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            if (count >= neighbors.length) break;
            int x = from.x + direction.getStepX();
            int z = from.z + direction.getStepZ();
            if (!isLadder(x, from.y + 1, z) || isStandable(x, from.y, z)) continue;
            if (!hasBodySpace(x, from.y, z) || !hasBodySpace(x, from.y + 2, z)) continue;
            count = addIfValid(neighbors, count, createClimbNode(x, from.y + 1, z), from);
        }
        return count;
    }

    private int addFlipNeighbors(Node[] neighbors, int count, Node from) {
        if (from.type == PathType.WATER) return count;
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            if (count >= neighbors.length) return count;
            int x = from.x + direction.getStepX();
            int z = from.z + direction.getStepZ();
            if (hasNeighborAt(neighbors, count, x, from.y, z) || nodeFlipsAt(x, from.y, z).isEmpty()) continue;
            Node node = this.getNode(x, from.y, z);
            node.type = PathType.WALKABLE_DOOR;
            node.costMalus = Math.max(node.costMalus, FLIP_MALUS);
            count = addIfValid(neighbors, count, node, from);
        }
        return count;
    }

    private static boolean hasNeighborAt(Node[] neighbors, int count, int x, int y, int z) {
        for (int i = 0; i < count; i++) {
            if (neighbors[i].x == x && neighbors[i].y == y && neighbors[i].z == z) return true;
        }
        return false;
    }

    private int checkPassages(Node[] neighbors, int count, Node from) {
        int kept = 0;
        for (int i = 0; i < count; i++) {
            Node neighbor = neighbors[i];
            int dx = Math.abs(neighbor.x - from.x);
            int dz = Math.abs(neighbor.z - from.z);
            if (dx + dz == 1) {
                List<PassageNode.Flip> flips = edgeFlips(from, neighbor);
                if (flips == null) continue;
                if (!flips.isEmpty()) addStepMalus(neighbor, FLIP_MALUS);
                if (!nodeFlipsAt(neighbor.x, neighbor.y, neighbor.z).isEmpty()) neighbor.type = PathType.WALKABLE_DOOR;
            } else if (dx == 1 && dz == 1 && crossesPassage(from, neighbor)) {
                continue;
            }
            neighbors[kept++] = neighbor;
        }
        return kept;
    }

    private boolean crossesPassage(Node from, Node to) {
        if (!nodeFlipsAt(to.x, to.y, to.z).isEmpty()) return true;
        BlockGetter level = this.currentContext.level();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        int top = Math.max(from.y, to.y) + 1;
        for (int y = Math.min(from.y, to.y); y <= top; y++) {
            if (obstructsCorner(level, cursor.set(from.x, y, from.z)) || obstructsCorner(level, cursor.set(to.x, y, to.z))
                    || obstructsCorner(level, cursor.set(to.x, y, from.z)) || obstructsCorner(level, cursor.set(from.x, y, to.z))) return true;
        }
        return false;
    }

    private static boolean obstructsCorner(BlockGetter level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return Passages.isPassage(state) && !isClosedHatch(state);
    }

    private List<PassageNode.Flip> nodeFlipsAt(int x, int y, int z) {
        if (!this.flipping) return List.of();
        return this.nodeFlips.computeIfAbsent(BlockPos.asLong(x, y, z), _ -> findNodeFlips(x, y, z));
    }

    private List<PassageNode.Flip> findNodeFlips(int x, int y, int z) {
        if (isStanding(this.getCachedPathType(x, y, z), this.mob) || isLadder(x, y, z)) return List.of();
        List<PassageNode.Flip> candidates = new ArrayList<>(3);
        addHatchFlip(candidates, x, y - 1, z, Half.TOP, false);
        addHatchFlip(candidates, x, y, z, Half.BOTTOM, false);
        if (this.entityHeight >= 2) addHatchFlip(candidates, x, y + 1, z, null, true);
        addGateFloorFlip(candidates, x, y - 1, z);
        for (PassageNode.Flip candidate : candidates) {
            if (isStandingWith(List.of(candidate), x, y, z)) return List.of(candidate);
        }
        return candidates.size() > 1 && isStandingWith(candidates, x, y, z) ? List.copyOf(candidates) : List.of();
    }

    private void addHatchFlip(List<PassageNode.Flip> flips, int x, int y, int z, @Nullable Half half, boolean open) {
        BlockPos pos = new BlockPos(x, y, z);
        BlockState state = this.currentContext.level().getBlockState(pos);
        if (!(state.getBlock() instanceof TrapDoorBlock) || Passages.isOpen(state) == open || !Passages.isFlippable(state) || isDoubted(pos.asLong())) return;
        if (half != null && state.getValue(TrapDoorBlock.HALF) != half) return;
        flips.add(new PassageNode.Flip(pos, open));
    }

    private void addGateFloorFlip(List<PassageNode.Flip> flips, int x, int y, int z) {
        BlockPos pos = new BlockPos(x, y, z);
        BlockState state = this.currentContext.level().getBlockState(pos);
        if (!(state.getBlock() instanceof FenceGateBlock) || !Passages.isOpen(state) || !Passages.isFlippable(state) || isDoubted(pos.asLong())) return;
        flips.add(new PassageNode.Flip(pos, false));
    }

    private BlockGetter flippedView(List<PassageNode.Flip> flips) {
        BlockGetter level = this.currentContext.level();
        for (PassageNode.Flip flip : flips) {
            level = new OverrideView(level, flip.pos(), Passages.withOpen(level.getBlockState(flip.pos()), flip.open()));
        }
        return level;
    }

    private boolean canFlipFrom(Node from, double fromFloor, List<PassageNode.Flip> flips) {
        Vec3 eye = new Vec3(from.x + 0.5D, fromFloor + this.mob.getEyeHeight(), from.z + 0.5D);
        BlockGetter level = this.currentContext.level();
        CollisionContext context = CollisionContext.of(this.mob);
        for (PassageNode.Flip flip : flips) {
            BlockState state = level.getBlockState(flip.pos());
            if (!Passages.isInHandReach(eye, flip.pos(), state, PLANNED_FLIP_REACH) || !Passages.isInSight(level, eye, flip.pos(), state, context)) return false;
        }
        return true;
    }

    private boolean isStandingWith(List<PassageNode.Flip> flips, int x, int y, int z) {
        BlockGetter level = this.currentContext.level();
        for (PassageNode.Flip flip : flips) {
            this.hypothetical.put(flip.pos().asLong(), Passages.withOpen(level.getBlockState(flip.pos()), flip.open()));
        }
        try {
            return isStanding(getPathTypeOfMob(this.currentContext, x, y, z, this.mob), this.mob);
        } finally {
            this.hypothetical.clear();
        }
    }

    private @Nullable List<PassageNode.Flip> edgeFlips(Node from, Node to) {
        List<PassageNode.Flip> fixed = new ArrayList<>(nodeFlipsAt(from.x, from.y, from.z));
        fixed.addAll(nodeFlipsAt(to.x, to.y, to.z));
        int dx = to.x - from.x;
        int dz = to.z - from.z;
        double top = Math.max(from.y, to.y) + this.mob.getBbHeight() - HEAD_CLEARANCE;
        List<PassageNode.Flip> flips = new ArrayList<>();
        if (!sweepColumn(from, true, dx, dz, top, fixed, flips) || !sweepColumn(to, false, dx, dz, top, fixed, flips)) return null;
        return flips;
    }

    private boolean sweepColumn(Node column, boolean leaving, int dx, int dz, double top, List<PassageNode.Flip> fixed, List<PassageNode.Flip> flips) {
        BlockGetter level = this.currentContext.level();
        for (int y = column.y; y < top; y++) {
            BlockPos pos = new BlockPos(column.x, y, column.z);
            BlockState real = level.getBlockState(pos);
            if (!Passages.isPassage(real)) continue;
            BlockPos anchor = Passages.anchor(pos, real);
            PassageNode.Flip planned = findFlip(fixed, anchor);
            BlockState state = planned != null ? Passages.withOpen(real, planned.open()) : real;
            AABB sweep = sweepBox(leaving, dx, dz, Math.max(0.0D, column.y + STEP_CLEARANCE - y), top - y);
            if (!Passages.obstructs(state, level, pos, sweep)) continue;
            if (planned != null || !Passages.isFlippable(real) || isDoubted(anchor.asLong())) return false;
            if (Passages.obstructs(Passages.withOpen(real, !Passages.isOpen(real)), level, pos, sweep)) return false;
            if (findFlip(flips, anchor) == null) flips.add(new PassageNode.Flip(anchor, !Passages.isOpen(real)));
        }
        return true;
    }

    private AABB sweepBox(boolean leaving, int dx, int dz, double low, double high) {
        double half = this.mob.getBbWidth() / 2.0D;
        boolean towardsFar = leaving == (dx + dz > 0);
        double alongMin = towardsFar ? 0.5D - half : 0.0D;
        double alongMax = towardsFar ? 1.0D : 0.5D + half;
        return dx != 0 ? new AABB(alongMin, low, 0.5D - half, alongMax, high, 0.5D + half) : new AABB(0.5D - half, low, alongMin, 0.5D + half, high, alongMax);
    }

    private static PassageNode.@Nullable Flip findFlip(List<PassageNode.Flip> flips, BlockPos pos) {
        for (PassageNode.Flip flip : flips) {
            if (flip.pos().equals(pos)) return flip;
        }
        return null;
    }

    public void annotatePassages(Path path) {
        if (!this.flipping) return;
        for (int i = 1; i < path.getNodeCount(); i++) {
            Node from = path.getNode(i - 1);
            Node to = path.getNode(i);
            if (isLeap(from, to)) {
                List<PassageNode.Flip> landing = nodeFlipsAt(to.x, to.y, to.z);
                if (!landing.isEmpty()) path.replaceNode(i, new PassageNode(to, landing));
                continue;
            }
            if (Math.abs(to.x - from.x) + Math.abs(to.z - from.z) != 1) continue;
            List<PassageNode.Flip> flips = new ArrayList<>(nodeFlipsAt(to.x, to.y, to.z));
            List<PassageNode.Flip> edge = edgeFlips(from, to);
            if (edge != null) {
                for (PassageNode.Flip flip : edge) {
                    if (findFlip(flips, flip.pos()) == null) flips.add(flip);
                }
            }
            if (!flips.isEmpty()) path.replaceNode(i, new PassageNode(to, flips));
        }
    }

    public void doubtPassage(BlockPos pos, PassageDoubt reason, long until, long gameTime) {
        forgetExpiredDoubts(gameTime);
        this.doubtedPassages.merge(pos.asLong(), new Doubt(reason, until), (old, added) -> new Doubt(old.reason().compareTo(added.reason()) >= 0 ? old.reason() : added.reason(), Math.max(old.until(), added.until())));
    }

    public void forgetContest(BlockPos pos) {
        Doubt doubt = this.doubtedPassages.get(pos.asLong());
        if (doubt != null && doubt.reason() == PassageDoubt.CONTESTED) this.doubtedPassages.remove(pos.asLong());
    }

    public List<DoubtedPassage> getDoubtedPassages(long gameTime) {
        forgetExpiredDoubts(gameTime);
        List<DoubtedPassage> entries = new ArrayList<>();
        this.doubtedPassages.forEach((key, doubt) -> entries.add(new DoubtedPassage(BlockPos.of(key), doubt.reason())));
        return entries;
    }

    private void forgetExpiredDoubts(long gameTime) {
        this.doubtedPassages.values().removeIf(doubt -> doubt.until() <= gameTime);
    }

    private boolean isDoubted(long key) {
        Doubt doubt = this.doubtedPassages.get(key);
        return doubt != null && doubt.until() > this.gameTime;
    }

    private boolean standsOnTreachery(PathfindingContext context, int x, int y, int z, long gameTime) {
        if (this.doubtedPassages.isEmpty()) return false;
        return isTreacherousFloor(context, x, y, z, Half.BOTTOM, gameTime) || isTreacherousFloor(context, x, y - 1, z, Half.TOP, gameTime);
    }

    private boolean isTreacherousFloor(PathfindingContext context, int x, int y, int z, Half half, long gameTime) {
        Doubt doubt = this.doubtedPassages.get(BlockPos.asLong(x, y, z));
        if (doubt == null || doubt.reason() != PassageDoubt.TREACHEROUS || doubt.until() <= gameTime) return false;
        BlockState state = stateAt(context, x, y, z);
        return state.getBlock() instanceof TrapDoorBlock && state.getValue(TrapDoorBlock.HALF) == half;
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

    private int addCornerSteps(Node[] neighbors, int count, Node node) {
        double floor = getFloorLevel(node.asBlockPos());
        int bottom = Mth.floor(floor);
        if (!hasBodySpace(node.x, node.y + 2, node.z)) return count;
        PathType current = getCachedPathType(node.x, node.y, node.z);
        for (int dx = -1; dx <= 1; dx += 2) {
            for (int dz = -1; dz <= 1; dz += 2) {
                if (count >= neighbors.length) return count;
                if (hasNeighborColumn(neighbors, count, node.x + dx, node.z + dz)) continue;
                boolean openX = isColumnClear(node.x + dx, bottom, node.y + 2, node.z);
                boolean openZ = isColumnClear(node.x, bottom, node.y + 2, node.z + dz);
                if (openX == openZ) continue;
                Direction travel = openX ? Direction.getApproximateNearest(0, 0, dz) : Direction.getApproximateNearest(dx, 0, 0);
                Node target = findAcceptedNode(node.x + dx, node.y, node.z + dz, 1, floor, travel, current);
                if (target == null || target.closed || target.costMalus < 0.0F || target.y != node.y + 1 || target.type == PathType.WATER) continue;
                double rise = getFloorLevel(target.asBlockPos()) - floor;
                if (rise <= this.mob.maxUpStep() || rise > MAX_CORNER_RISE) continue;
                addStepMalus(target, CORNER_STEP_MALUS);
                neighbors[count++] = target;
            }
        }
        return count;
    }

    private static boolean hasNeighborColumn(Node[] neighbors, int count, int x, int z) {
        for (int i = 0; i < count; i++) {
            if (neighbors[i].x == x && neighbors[i].z == z) return true;
        }
        return false;
    }

    private boolean isColumnClear(int x, int fromY, int toY, int z) {
        for (int y = fromY; y <= toY; y++) {
            if (!hasBodySpace(x, y, z)) return false;
        }
        return true;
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
        if (!(this.mob instanceof Hunter hunter) || !(hunter.getMoveControl() instanceof HunterMoveControl) || this.slowFalling) return count;
        BlockGetter level = this.currentContext.level();
        BlockPos fromPos = from.asBlockPos();
        Direction facing = null;
        int gaps = 0;
        int dips = 0;
        List<PassageNode.Flip> fromFlips = onLadder ? List.of() : nodeFlipsAt(from.x, from.y, from.z);
        if (onLadder) {
            facing = level.getBlockState(fromPos).getValue(LadderBlock.FACING);
        } else {
            boolean standing = isGroundType(from.type) || isHazardNode(from.x, from.y, from.z, from.type) || !fromFlips.isEmpty();
            if (!standing || !level.getFluidState(fromPos).isEmpty()) return count;
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (dx == 0 && dz == 0) continue;
                    Edge edge = findEdge(from.x + dx, from.y, from.z + dz);
                    if (edge == Edge.GAP) gaps |= edgeBit(dx, dz);
                    if (edge == Edge.DIP && !(this.probing && isWalkableDip(from.x + dx, from.y, from.z + dz))) dips |= edgeBit(dx, dz);
                }
            }
            if (gaps == 0 && dips == 0) return count;
        }

        LeapSimulator.Jumper jumper = LeapSimulator.Jumper.of(hunter);
        double fromFloor = onLadder ? from.y : BlockProfiles.floorLevel(fromFlips.isEmpty() ? level : flippedView(fromFlips), fromPos);
        for (LeapCandidate candidate : collectLeapCandidates(from, fromFloor, jumper, gaps, dips, facing)) {
            if (count >= neighbors.length) return count;
            Leap leap = evaluateLeap(hunter, jumper, from, fromFlips, candidate);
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
            boolean listed = candidates.stream().anyMatch(candidate -> candidate.pos().equals(toPos));
            candidates.stream().filter(candidate -> candidate.pos().equals(toPos) && !candidate.flips().isEmpty())
                    .forEach(candidate -> lines.add("Landing needs flips: " + String.join(", ", candidate.flips().stream().map(flip -> flip.pos().toShortString() + (flip.open() ? " open" : " close")).toList())));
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
                    found.add(new LeapCandidate(pos, need, sector, List.of()));
                }
            } else if (isWater(x, y, z)) {
                double surface = y + level.getFluidState(pos).getHeight(level, pos);
                if (!isWater(x, y + 1, z) && hasBodySpace(x, y + 1, z) && isLeapCandidate(from, pos, distance, dirX, dirZ, surface - fromFloor, jumper, climbing)) {
                    found.add(new LeapCandidate(pos, need, sector, List.of()));
                }
            } else if (near && isLandable(x, y, z)) {
                if (isLeapCandidate(from, pos, distance, dirX, dirZ, BlockProfiles.floorLevel(level, pos) - fromFloor, jumper, climbing)) {
                    found.add(new LeapCandidate(pos, need, sector, List.of()));
                }
            } else if (near && !climbing) {
                List<PassageNode.Flip> flips = landingFlips(x, y, z);
                if (!flips.isEmpty() && canFlipFrom(from, fromFloor, flips)
                        && isLeapCandidate(from, pos, distance, dirX, dirZ, BlockProfiles.floorLevel(flippedView(flips), pos) - fromFloor, jumper, false)) {
                    found.add(new LeapCandidate(pos, need, sector, flips));
                }
            }
            if (!isPassable(x, y, z)) clear = false;
        }
    }

    private List<PassageNode.Flip> landingFlips(int x, int y, int z) {
        BlockGetter level = this.currentContext.level();
        BlockPos pos = new BlockPos(x, y, z);
        if (!level.getFluidState(pos).isEmpty() || isLadder(x, y, z)) return List.of();
        if (!Passages.isPassage(level.getBlockState(pos.below())) && !Passages.isPassage(level.getBlockState(pos)) && !Passages.isPassage(level.getBlockState(pos.above()))) return List.of();
        return nodeFlipsAt(x, y, z);
    }

    private boolean isLeapCandidate(Node from, BlockPos pos, double distance, double dirX, double dirZ, double rise, LeapSimulator.Jumper jumper, boolean climbing) {
        return LeapSimulator.isReachable(distance, dirX, dirZ, rise, jumper, climbing) && !isBlockedLeap(from, pos.getX(), pos.getY(), pos.getZ());
    }

    private @Nullable Leap evaluateLeap(Hunter hunter, LeapSimulator.Jumper jumper, Node from, List<PassageNode.Flip> fromFlips, LeapCandidate candidate) {
        List<PassageNode.Flip> flips = new ArrayList<>(fromFlips);
        flips.addAll(candidate.flips());
        BlockGetter level = flips.isEmpty() ? this.currentContext.level() : flippedView(flips);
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
        LeapAssessment assessment = LeapAssessment.assess(level, fromPos, landing, plan, jumper.halfWidth(), hunter.getHealth(), flips.isEmpty() ? this.leapCache : null);
        if (!assessment.danger().isAllowed(this.relaxed) || assessment.difficulty() > this.groupRules.maxLeapDifficulty()) return null;
        float cost = calculateLeapCost(assessment, damage, plan.landing()) + (candidate.flips().isEmpty() ? 0.0F : FLIP_MALUS);
        return new Leap(createLandingNode(plan.landing(), landing), cost);
    }

    private double runUpSpeed(BlockPos from, BlockPos to, LeapSimulator.Jumper jumper) {
        LeapSimulator.Line line = LeapSimulator.line(this.currentContext.level(), from, to, jumper);
        if (line == null) return 0.0D;
        LeapSimulator.RunUpGround ground = LeapSimulator.scanRunUp(this.currentContext, from, line, jumper.halfWidth(), RUN_UP_ROOM_STEP, MAX_RUN_UP + RUN_UP_MARGIN);
        if (ground.room() < RUN_UP_ROOM) return 0.0D;
        return ground.speedAfter(0.0D, jumper.runSpeed(), Math.min(MAX_RUN_UP, ground.room() - RUN_UP_MARGIN));
    }

    private boolean isLandingDamageAllowed(int damage, float health) {
        if (this.relaxed) return damage <= Math.max(RELAXED_MAX_LANDING_DAMAGE, this.dropBudget);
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
            if (isHazardNode(pos.getX(), pos.getY(), pos.getZ(), type)) node.costMalus = Math.max(node.costMalus, hazardMalus());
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

    private boolean isWalkableDip(int x, int y, int z) {
        return profile(x, y - 1, z).hasFloor() || profile(x, y - 2, z).floor() >= 1.0F;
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
        if (rejectsHazard(x, y, z, type)) return false;
        if ((!isGroundType(type) && !isHazardNode(x, y, z, type)) || this.mob.getPathfindingMalus(type) < 0.0F || isLadder(x, y, z)) return false;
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

    private record LeapCandidate(BlockPos pos, double need, int sector, List<PassageNode.Flip> flips) {}

    private record StepMalus(Node node, float base) {}

    public enum PassageDoubt {
        CONTESTED, TREACHEROUS
    }

    public record DoubtedPassage(BlockPos pos, PassageDoubt reason) {}

    private record Doubt(PassageDoubt reason, long until) {}

    private record OverrideView(BlockGetter level, BlockPos pos, BlockState state) implements BlockGetter {

        @Override
        public @Nullable BlockEntity getBlockEntity(@NotNull BlockPos at) {
            return this.level.getBlockEntity(at);
        }

        @Override
        public @NotNull BlockState getBlockState(@NotNull BlockPos at) {
            return at.equals(this.pos) ? this.state : this.level.getBlockState(at);
        }

        @Override
        public @NotNull FluidState getFluidState(@NotNull BlockPos at) {
            return at.equals(this.pos) ? this.state.getFluidState() : this.level.getFluidState(at);
        }

        @Override
        public int getHeight() {
            return this.level.getHeight();
        }

        @Override
        public int getMinY() {
            return this.level.getMinY();
        }
    }
}
