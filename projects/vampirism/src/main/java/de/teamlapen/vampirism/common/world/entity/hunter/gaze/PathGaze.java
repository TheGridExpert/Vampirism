package de.teamlapen.vampirism.common.world.entity.hunter.gaze;

import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

public final class PathGaze {

    private static final double MIN_SPEED = 0.15D;
    private static final double KEY_RANGE = 6.0D;
    private static final double MIN_FEET = 1.5D;
    private static final double MAX_FEET = 2.5D;
    private static final int BINARY_STEPS = 2;
    private static final double DOOR_HEIGHT = 1.0D;
    private static final double GATE_HEIGHT = 0.5D;

    public record Ahead(double ticks, double min, double max, double height, @Nullable Vec3 override) {
    }

    public record KeyPoint(Vec3 point, double distance, long key) {

        public GazeInterest interest() {
            return GazeInterest.at(GazeKind.KEY_POINT, this.point).withKey(this.key);
        }
    }

    public record View(Vec3 ahead, @Nullable KeyPoint key, @Nullable Vec3 feet) {
    }

    private PathGaze() {
    }

    public static @Nullable View compute(Hunter hunter, Ahead params) {
        Path path = hunter.getNavigation().getPath();
        if (path == null || path.isDone()) return null;
        Level level = hunter.level();
        double speed = Math.max(Math.sqrt(hunter.getDeltaMovement().horizontalDistanceSqr()), MIN_SPEED);
        double aheadDistance = Mth.clamp(speed * params.ticks(), params.min(), params.max());
        double feetDistance = Mth.nextDouble(hunter.getRandom(), MIN_FEET, MAX_FEET);

        int start = path.getNextNodeIndex();
        int count = path.getNodeCount();
        Vec3 previous = hunter.position();
        double travelled = 0.0D;
        Vec3 ahead = null;
        int aheadIndex = count - 1;
        Vec3 feet = null;
        KeyPoint key = null;
        for (int i = start; i < count; i++) {
            Vec3 point = PathTerrain.floorPoint(level, path.getNode(i));
            double length = previous.distanceTo(point);
            double reached = travelled + length;
            if (key == null && reached <= KEY_RANGE) key = findDoor(level, path.getNode(i).asBlockPos(), reached);
            if (feet == null && reached >= feetDistance) feet = along(previous, point, feetDistance - travelled, length);
            if (ahead == null && reached >= aheadDistance) {
                ahead = along(previous, point, aheadDistance - travelled, length);
                aheadIndex = i;
            }
            travelled = reached;
            previous = point;
            if (ahead != null && feet != null && travelled > KEY_RANGE) break;
        }
        if (ahead == null) ahead = previous;
        if (feet == null) feet = previous;
        ahead = params.override() != null ? params.override() : visiblePart(hunter, path, start, aheadIndex, ahead.add(0.0D, params.height(), 0.0D), params.height());
        return new View(ahead, key, feet);
    }

    private static Vec3 along(Vec3 from, Vec3 to, double distance, double length) {
        return length < 1.0E-6D ? to : from.lerp(to, Mth.clamp(distance / length, 0.0D, 1.0D));
    }

    private static Vec3 visiblePart(Hunter hunter, Path path, int start, int aheadIndex, Vec3 ahead, double height) {
        if (canSee(hunter, ahead)) return ahead;
        Level level = hunter.level();
        int visible = start;
        int hidden = aheadIndex;
        for (int step = 0; step < BINARY_STEPS && hidden - visible > 1; step++) {
            int middle = (visible + hidden) >>> 1;
            if (canSee(hunter, PathTerrain.floorPoint(level, path.getNode(middle)).add(0.0D, height, 0.0D))) {
                visible = middle;
            } else {
                hidden = middle;
            }
        }
        return PathTerrain.floorPoint(level, path.getNode(Math.min(visible, path.getNodeCount() - 1))).add(0.0D, height, 0.0D);
    }

    public static boolean canSee(Hunter hunter, Vec3 point) {
        return hunter.level().clip(new ClipContext(hunter.getEyePosition(), point, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, hunter)).getType() == HitResult.Type.MISS;
    }

    private static @Nullable KeyPoint findDoor(Level level, BlockPos pos, double distance) {
        Block block = level.getBlockState(pos).getBlock();
        if (!(block instanceof DoorBlock) && !(block instanceof FenceGateBlock)) return null;
        Vec3 door = new Vec3(pos.getX() + 0.5D, pos.getY() + (block instanceof DoorBlock ? DOOR_HEIGHT : GATE_HEIGHT), pos.getZ() + 0.5D);
        return new KeyPoint(door, distance, pos.asLong());
    }
}
