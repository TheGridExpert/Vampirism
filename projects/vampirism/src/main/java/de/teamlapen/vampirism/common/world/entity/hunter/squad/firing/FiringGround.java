package de.teamlapen.vampirism.common.world.entity.hunter.squad.firing;

import de.teamlapen.vampirism.common.world.blocks.TentBlock;
import de.teamlapen.vampirism.common.world.entity.ai.navigation.BlockProfile;
import de.teamlapen.vampirism.common.world.entity.ai.navigation.BlockProfiles;
import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.pathfinder.PathfindingContext;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

public final class FiringGround {

    private static final int MAX_SURFACE_HEIGHT_DIFFERENCE = 6;
    private static final int[] VERTICAL_OFFSETS = {0, 1, -1, 2, -2, 3, -3};
    private static final int SAFE_DROP = 2;
    private static final float MIN_COVER_HEIGHT = 0.9F;
    private static final float MAX_COVER_HEIGHT = 1.5F;
    private static final double RETREAT_DISTANCE = 3.0D;
    private static final int RETREAT_HEIGHT = 2;
    private static final double[] RETREAT_ANGLES = {0.0D, Math.PI / 4.0D, -Math.PI / 4.0D};

    private static final byte UNKNOWN = 0;
    private static final byte YES = 1;
    private static final byte NO = 2;

    private final ServerLevel level;
    private final PathfindingContext context;
    private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
    private final Long2ByteOpenHashMap spots = new Long2ByteOpenHashMap();

    public FiringGround(ServerLevel level, PathfindingContext context) {
        this.level = level;
        this.context = context;
    }

    public @Nullable BlockPos findSpot(double x, double z, double referenceY) {
        int blockX = Mth.floor(x);
        int blockZ = Mth.floor(z);
        int baseY = Mth.floor(referenceY + 0.1D);
        int surface = this.level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, blockX, blockZ);
        if (Math.abs(surface - baseY) < MAX_SURFACE_HEIGHT_DIFFERENCE) {
            BlockPos top = new BlockPos(blockX, surface, blockZ);
            if (isFiringSpot(top)) return top;
        }
        for (int dy : VERTICAL_OFFSETS) {
            BlockPos candidate = new BlockPos(blockX, baseY + dy, blockZ);
            if (isFiringSpot(candidate)) return candidate;
        }
        return null;
    }

    public boolean isFiringSpot(BlockPos pos) {
        long key = pos.asLong();
        byte cached = this.spots.get(key);
        if (cached != UNKNOWN) return cached == YES;
        boolean result = evaluate(pos);
        this.spots.put(key, result ? YES : NO);
        return result;
    }

    private boolean evaluate(BlockPos pos) {
        if (!this.level.isLoaded(pos)) return false;
        PathType type = typeAt(pos.getX(), pos.getY(), pos.getZ());
        if (type != PathType.WALKABLE && type != PathType.WATER_BORDER) return false;
        if (!this.level.getFluidState(pos).isEmpty()) return false;
        if (this.context.getPathTypeFromState(pos.getX(), pos.getY() + 1, pos.getZ()) != PathType.OPEN) return false;
        if (this.context.getPathTypeFromState(pos.getX(), pos.getY() - 1, pos.getZ()) == PathType.FENCE) return false;

        BlockState feet = this.level.getBlockState(pos);
        BlockState ground = this.level.getBlockState(pos.below());
        if (feet.is(BlockTags.CLIMBABLE) || ground.is(BlockTags.CLIMBABLE)) return false;
        if (ground.getBlock() instanceof TentBlock || ground.is(BlockTags.CAMPFIRES) || !ground.getFluidState().isEmpty()) return false;
        if (BlockProfiles.hazardOf(this.level, pos) != BlockProfiles.Hazard.NONE || BlockProfiles.hazardOf(this.level, pos.below()) != BlockProfiles.Hazard.NONE) return false;
        return !isNearEdge(pos);
    }

    private boolean isNearEdge(BlockPos pos) {
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            int x = pos.getX() + direction.getStepX();
            int z = pos.getZ() + direction.getStepZ();
            if (typeAt(x, pos.getY(), z) != PathType.OPEN) continue;
            boolean landing = false;
            for (int drop = 1; drop <= SAFE_DROP; drop++) {
                PathType below = typeAt(x, pos.getY() - drop, z);
                if (below != PathType.OPEN) {
                    landing = true;
                    break;
                }
            }
            if (!landing) return true;
        }
        return false;
    }

    public boolean isCover(BlockPos pos, Vec3 threat) {
        double dx = threat.x - (pos.getX() + 0.5D);
        double dz = threat.z - (pos.getZ() + 0.5D);
        if (dx * dx + dz * dz < 1.0E-4D) return false;
        double angle = Math.atan2(dz, dx);
        int stepX = (int) Math.round(Math.cos(angle));
        int stepZ = (int) Math.round(Math.sin(angle));
        BlockPos obstacle = pos.offset(stepX, 0, stepZ);
        if (!this.level.isLoaded(obstacle)) return false;
        BlockProfile profile = BlockProfiles.at(this.level, obstacle);
        if (profile.isPassable() || profile.fluid() || profile.floor() < MIN_COVER_HEIGHT || profile.floor() > MAX_COVER_HEIGHT) return false;
        return this.context.getPathTypeFromState(obstacle.getX(), obstacle.getY() + 1, obstacle.getZ()) == PathType.OPEN;
    }

    public boolean hasRetreat(BlockPos pos, Vec3 away) {
        double base = Math.atan2(away.z, away.x);
        for (double offset : RETREAT_ANGLES) {
            double angle = base + offset;
            int x = Mth.floor(pos.getX() + 0.5D + Math.cos(angle) * RETREAT_DISTANCE);
            int z = Mth.floor(pos.getZ() + 0.5D + Math.sin(angle) * RETREAT_DISTANCE);
            for (int dy = -RETREAT_HEIGHT; dy <= RETREAT_HEIGHT; dy++) {
                PathType type = typeAt(x, pos.getY() + dy, z);
                if (type == PathType.WALKABLE || type == PathType.WATER_BORDER) return true;
            }
        }
        return false;
    }

    private PathType typeAt(int x, int y, int z) {
        return WalkNodeEvaluator.getPathTypeStatic(this.context, this.cursor.set(x, y, z));
    }
}
