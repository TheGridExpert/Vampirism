package de.teamlapen.vampirism.common.world.entity.ai.navigation;

import com.mojang.logging.LogUtils;
import de.teamlapen.vampirism.REFERENCE;
import de.teamlapen.vampirism.common.core.ModDataMaps;
import de.teamlapen.vampirism.common.datamaps.HunterLanding;
import de.teamlapen.vampirism.common.tags.ModBlockTags;
import de.teamlapen.vampirism.misc.mixin.accessor.TrapDoorBlockAccessor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import java.io.IOException;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

public final class BlockProfiles {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int GRID = 16;
    private static final int CELLS_PER_MAP_CELL = GRID / BlockProfile.MAP_SIZE;
    private static final float MAX_FLOOR = 1.5F;
    private static final float HALF = 0.5F;
    private static final float THIN_COVERAGE = 0.5F;
    private static final double EPSILON = 1.0E-6D;
    private static final Set<String> STATIC_NAMESPACES = Set.of("minecraft", REFERENCE.MODID);
    private static final BlockProfile EMPTY = new BlockProfile(BlockProfile.Shape.EMPTY, 0.0F, 0.0F, 0.0F, 0.0F, null,
            false, false, false, false, false, false, false, 1.0F, 1.0F, 0.6F, 1.0F, 1.0F, BlockProfile.Volatility.NONE);

    private static final AABB[] NO_BOXES = new AABB[0];
    private static final AABB[] FULL_BOXES = {new AABB(0.0D, 0.0D, 0.0D, 1.0D, 1.0D, 1.0D)};

    private static volatile BlockProfile @Nullable [] cache;
    private static volatile AABB @Nullable [] @Nullable [] boxCache;

    public enum Hazard {
        NONE, MILD, SEVERE, LETHAL;

        public Hazard worst(Hazard other) {
            return ordinal() >= other.ordinal() ? this : other;
        }
    }

    public static BlockProfile of(BlockState state) {
        int id = Block.getId(state);
        BlockProfile[] profiles = cache;
        if (profiles == null || id >= profiles.length) {
            profiles = new BlockProfile[Math.max(id + 1, Block.BLOCK_STATE_REGISTRY.size())];
            cache = profiles;
        }
        BlockProfile profile = profiles[id];
        if (profile == null) {
            profile = computeForState(state);
            profiles[id] = profile;
        }
        return profile;
    }

    public static BlockProfile at(BlockGetter level, BlockPos pos) {
        return at(level, pos, level.getBlockState(pos), CollisionContext.empty());
    }

    public static BlockProfile at(BlockGetter level, BlockPos pos, BlockState state, CollisionContext context) {
        BlockProfile profile = of(state);
        if (profile.isStatic()) return profile;
        return compute(state, state.getCollisionShape(level, pos, context), profile.volatility());
    }

    public static VoxelShape collisionShape(BlockGetter level, BlockPos pos, BlockState state, CollisionContext context) {
        BlockProfile profile = of(state);
        if (!profile.isStatic()) return state.getCollisionShape(level, pos, context);
        return switch (profile.shape()) {
            case EMPTY -> Shapes.empty();
            case FULL -> Shapes.block();
            default -> state.getCollisionShape(level, pos, context);
        };
    }

    public static AABB[] collisionBoxes(BlockGetter level, BlockPos pos, BlockState state, CollisionContext context) {
        BlockProfile profile = of(state);
        if (!profile.isStatic()) return state.getCollisionShape(level, pos, context).toAabbs().toArray(AABB[]::new);
        return switch (profile.shape()) {
            case EMPTY -> NO_BOXES;
            case FULL -> FULL_BOXES;
            default -> cachedBoxes(level, pos, state, context);
        };
    }

    private static AABB[] cachedBoxes(BlockGetter level, BlockPos pos, BlockState state, CollisionContext context) {
        int id = Block.getId(state);
        AABB[][] boxes = boxCache;
        if (boxes == null || id >= boxes.length) {
            boxes = new AABB[Math.max(id + 1, Block.BLOCK_STATE_REGISTRY.size())][];
            boxCache = boxes;
        }
        AABB[] cached = boxes[id];
        if (cached == null) {
            cached = state.getCollisionShape(level, pos, context).toAabbs().toArray(AABB[]::new);
            boxes[id] = cached;
        }
        return cached;
    }

    public static double floorLevel(BlockGetter level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (!state.isAir()) {
            BlockProfile profile = at(level, pos, state, CollisionContext.empty());
            if (profile.isLowFloor()) return pos.getY() + profile.floor();
        }
        return WalkNodeEvaluator.getFloorLevel(level, pos);
    }

    public static BlockPos supportPos(BlockGetter level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return !state.isAir() && at(level, pos, state, CollisionContext.empty()).isLowFloor() ? pos : pos.below();
    }

    public static Hazard hazardOf(BlockGetter level, BlockPos pos) {
        return hazardOf(HunterNodeEvaluator.pathTypeOf(level, pos), level.getBlockState(pos));
    }

    public static Hazard hazardOf(PathType type, BlockState state) {
        Hazard hazard = switch (type) {
            case LAVA -> Hazard.LETHAL;
            case FIRE -> Hazard.SEVERE;
            case DAMAGING, DAMAGE_CAUTIOUS, POWDER_SNOW -> Hazard.MILD;
            default -> Hazard.NONE;
        };
        return hazard == Hazard.NONE && of(state).hazard() ? Hazard.MILD : hazard;
    }

    public static void reset() {
        cache = null;
        boxCache = null;
    }

    public static List<String> selfCheck() {
        List<String> problems = new ArrayList<>();
        for (Block block : BuiltInRegistries.BLOCK) {
            for (BlockState state : block.getStateDefinition().getPossibleStates()) {
                BlockProfile profile = of(state);
                if ((state.is(BlockTags.FENCES) || state.is(BlockTags.WALLS)) && profile.shape() != BlockProfile.Shape.TALL) {
                    problems.add(state + " is a fence or wall but profiled as " + profile.shapeName());
                }
                if (block instanceof SlabBlock && state.getValue(SlabBlock.TYPE) == SlabType.BOTTOM && (profile.shape() != BlockProfile.Shape.LOW_FLOOR || Math.abs(profile.floor() - HALF) > EPSILON)) {
                    problems.add(state + " is a bottom slab but profiled as " + profile.shapeName() + " " + profile.floor());
                }
                if (block instanceof TrapDoorBlock) {
                    BlockProfile.Shape expected = state.getValue(TrapDoorBlock.OPEN) ? BlockProfile.Shape.THIN : state.getValue(TrapDoorBlock.HALF) == Half.TOP ? BlockProfile.Shape.TOP : BlockProfile.Shape.LOW_FLOOR;
                    if (profile.shape() != expected) problems.add(state + " should be " + expected.name().toLowerCase(Locale.ROOT) + " but is " + profile.shapeName());
                }
                if (state.is(BlockTags.CLIMBABLE) && !profile.climbable()) {
                    problems.add(state + " is climbable but not flagged");
                }
            }
        }
        return problems;
    }

    public static void logSelfCheck() {
        List<String> problems = selfCheck();
        if (problems.isEmpty()) {
            LOGGER.info("Hunter block profiles: self-check passed");
            return;
        }
        LOGGER.warn("Hunter block profiles: {} mismatches", problems.size());
        problems.forEach(LOGGER::warn);
    }

    public static int dump(Path file) throws IOException {
        Files.createDirectories(file.getParent());
        int count = 0;
        try (Writer writer = Files.newBufferedWriter(file)) {
            writer.write("state,shape,floor,bottom,support,coverage,flags,fall_distance,fall_damage,friction,speed,jump,cache\n");
            for (BlockState state : Block.BLOCK_STATE_REGISTRY) {
                BlockProfile profile = of(state);
                writer.write(String.format(Locale.ROOT, "\"%s\",%s,%.4f,%.4f,%.4f,%.4f,%s,%.2f,%.2f,%.3f,%.2f,%.2f,%s%n",
                        state, profile.shapeName(), profile.floor(), profile.bottom(), profile.support(), profile.coverage(),
                        String.join("|", profile.flagNames()), profile.fallDistanceMultiplier(), profile.fallDamageMultiplier(),
                        profile.friction(), profile.speedFactor(), profile.jumpFactor(), profile.volatilityName()));
                count++;
            }
        }
        return count;
    }

    private static BlockProfile computeForState(BlockState state) {
        BlockProfile.Volatility volatility = volatility(state);
        VoxelShape shape;
        try {
            shape = state.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
        } catch (RuntimeException e) {
            LOGGER.debug("Could not compute the collision shape of {} without a level", state, e);
            return withVolatility(EMPTY, BlockProfile.Volatility.DYNAMIC_SHAPE);
        }
        if (volatility == BlockProfile.Volatility.OFFSET && shape.isEmpty()) {
            volatility = BlockProfile.Volatility.NONE;
        }
        return compute(state, shape, volatility);
    }

    private static BlockProfile withVolatility(BlockProfile profile, BlockProfile.Volatility volatility) {
        return new BlockProfile(profile.shape(), profile.floor(), profile.bottom(), profile.support(), profile.coverage(), profile.heights(),
                profile.fluid(), profile.climbable(), profile.climbableByPosition(), profile.openable(), profile.noLanding(), profile.bouncy(), profile.hazard(),
                profile.fallDistanceMultiplier(), profile.fallDamageMultiplier(), profile.friction(), profile.speedFactor(), profile.jumpFactor(), volatility);
    }

    private static BlockProfile.Volatility volatility(BlockState state) {
        if (state.is(ModBlockTags.HUNTER_FORCE_STATIC)) return BlockProfile.Volatility.NONE;
        if (state.is(ModBlockTags.HUNTER_FORCE_DYNAMIC)) return BlockProfile.Volatility.FORCED;
        if (state.is(ModBlockTags.HUNTER_CONTEXT_SHAPE)) return BlockProfile.Volatility.CONTEXT;
        if (state.hasOffsetFunction()) return BlockProfile.Volatility.OFFSET;
        if (state.getBlock().hasDynamicShape()) return BlockProfile.Volatility.DYNAMIC_SHAPE;
        if (state.hasBlockEntity() && !STATIC_NAMESPACES.contains(BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace())) return BlockProfile.Volatility.BLOCK_ENTITY;
        return BlockProfile.Volatility.NONE;
    }

    private static BlockProfile compute(BlockState state, VoxelShape shape, BlockProfile.Volatility volatility) {
        float[] tops = new float[GRID * GRID];
        float[] bottoms = new float[GRID * GRID];
        Arrays.fill(tops, Float.NaN);
        Arrays.fill(bottoms, Float.NaN);
        if (!shape.isEmpty()) {
            for (AABB part : shape.toAabbs()) {
                int minX = cell(part.minX, true);
                int maxX = cell(part.maxX, false);
                int minZ = cell(part.minZ, true);
                int maxZ = cell(part.maxZ, false);
                for (int x = minX; x < maxX; x++) {
                    for (int z = minZ; z < maxZ; z++) {
                        int index = x * GRID + z;
                        tops[index] = Float.isNaN(tops[index]) ? (float) part.maxY : Math.max(tops[index], (float) part.maxY);
                        bottoms[index] = Float.isNaN(bottoms[index]) ? (float) part.minY : Math.min(bottoms[index], (float) part.minY);
                    }
                }
            }
        }

        int covered = 0;
        float floor = 0.0F;
        float bottom = Float.MAX_VALUE;
        for (int i = 0; i < tops.length; i++) {
            if (Float.isNaN(tops[i])) continue;
            covered++;
            floor = Math.max(floor, tops[i]);
            bottom = Math.min(bottom, bottoms[i]);
        }
        floor = Math.min(floor, MAX_FLOOR);
        if (covered == 0) bottom = 0.0F;

        int supported = 0;
        boolean full = covered == tops.length;
        for (int i = 0; i < tops.length; i++) {
            if (Float.isNaN(tops[i])) continue;
            if (Math.abs(tops[i] - floor) < EPSILON) supported++;
            if (Math.abs(tops[i] - 1.0F) > EPSILON || bottoms[i] > EPSILON) full = false;
        }
        float coverage = covered / (float) tops.length;
        float support = supported / (float) tops.length;

        BlockProfile.Shape kind;
        if (covered == 0) {
            kind = BlockProfile.Shape.EMPTY;
        } else if (floor > 1.0F + EPSILON) {
            kind = BlockProfile.Shape.TALL;
        } else if (coverage < THIN_COVERAGE) {
            kind = BlockProfile.Shape.THIN;
        } else if (bottom > EPSILON) {
            kind = BlockProfile.Shape.TOP;
        } else if (full) {
            kind = BlockProfile.Shape.FULL;
        } else if (supported == covered) {
            kind = floor <= HALF + EPSILON ? BlockProfile.Shape.LOW_FLOOR : BlockProfile.Shape.NEAR_FULL;
        } else {
            kind = BlockProfile.Shape.UNEVEN;
        }

        Block block = state.getBlock();
        HunterLanding landing = Objects.requireNonNullElse(state.typeHolder().getData(ModDataMaps.HUNTER_LANDING_MAP), HunterLanding.DEFAULT);
        boolean openable = state.is(BlockTags.FENCE_GATES) || state.is(BlockTags.WOODEN_DOORS) || state.is(BlockTags.WOODEN_TRAPDOORS)
                || (block instanceof DoorBlock door && door.type().canOpenByHand())
                || (block instanceof TrapDoorBlock && ((TrapDoorBlockAccessor) block).invokeGetType().canOpenByHand());
        boolean climbableByPosition = block instanceof TrapDoorBlock && state.getValue(TrapDoorBlock.OPEN) && !state.is(BlockTags.CLIMBABLE);
        return new BlockProfile(kind, floor, bottom, support, coverage, kind == BlockProfile.Shape.UNEVEN ? heightMap(tops, bottoms) : null,
                !state.getFluidState().isEmpty(), state.is(BlockTags.CLIMBABLE), climbableByPosition, openable,
                state.is(ModBlockTags.HUNTER_NO_LANDING), state.is(ModBlockTags.HUNTER_BOUNCY), state.is(ModBlockTags.HUNTER_HAZARD),
                landing.fallDistanceMultiplier(), landing.fallDamageMultiplier(),
                block.getFriction(), block.getSpeedFactor(), block.getJumpFactor(), volatility);
    }

    private static byte[] heightMap(float[] tops, float[] bottoms) {
        int size = BlockProfile.MAP_SIZE;
        byte[] heights = new byte[size * size * 2];
        for (int mapX = 0; mapX < size; mapX++) {
            for (int mapZ = 0; mapZ < size; mapZ++) {
                float top = Float.NaN;
                float bottom = Float.NaN;
                for (int x = mapX * CELLS_PER_MAP_CELL; x < (mapX + 1) * CELLS_PER_MAP_CELL; x++) {
                    for (int z = mapZ * CELLS_PER_MAP_CELL; z < (mapZ + 1) * CELLS_PER_MAP_CELL; z++) {
                        int index = x * GRID + z;
                        if (Float.isNaN(tops[index])) continue;
                        top = Float.isNaN(top) ? tops[index] : Math.max(top, tops[index]);
                        bottom = Float.isNaN(bottom) ? bottoms[index] : Math.min(bottom, bottoms[index]);
                    }
                }
                int offset = (mapX * size + mapZ) * 2;
                heights[offset] = toSixteenths(top);
                heights[offset + 1] = toSixteenths(bottom);
            }
        }
        return heights;
    }

    private static byte toSixteenths(float height) {
        return Float.isNaN(height) ? -1 : (byte) Mth.clamp(Math.round(height * GRID), 0, Byte.MAX_VALUE);
    }

    private static int cell(double coordinate, boolean lower) {
        double scaled = coordinate * GRID;
        int index = lower ? Mth.floor(scaled + EPSILON) : Mth.ceil(scaled - EPSILON);
        return Mth.clamp(index, 0, GRID);
    }
}
