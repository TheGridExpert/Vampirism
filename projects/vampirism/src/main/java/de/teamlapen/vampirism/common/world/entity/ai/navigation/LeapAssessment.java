package de.teamlapen.vampirism.common.world.entity.ai.navigation;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.material.FluidState;
import org.jspecify.annotations.Nullable;

public record LeapAssessment(LeapDanger danger, int depth, @Nullable BlockPos bottom, double speedShare, double difficulty) {

    public static final int MAX_SCAN_DEPTH = 32;
    private static final double SAFE_FALL = 3.0D;
    private static final double SAFE_DAMAGE = 1.0D;
    private static final double RISKY_HEALTH_SHARE = 0.3D;
    private static final double MIN_REQUIRED_SPEED = 0.15D;
    private static final double REQUIRED_SPEED_RANGE = 0.15D;
    private static final double SPEED_WEIGHT = 0.8D;
    private static final double RISE_WEIGHT = 0.25D;
    private static final double DIAGONAL_WEIGHT = 0.15D;
    private static final double NARROW_WEIGHT = 0.2D;
    private static final double PRECISE_WEIGHT = 0.3D;
    private static final double RISE_THRESHOLD = 0.5D;
    private static final int MIN_STANDABLE_NEIGHBOURS = 2;

    public static LeapAssessment assess(BlockGetter level, BlockPos from, BlockPos to, LeapSimulator.Plan plan, double halfWidth, float health, @Nullable Cache cache) {
        int dx = to.getX() - from.getX();
        int dz = to.getZ() - from.getZ();
        double speedShare = 1.0D;
        double difficulty = 1.0D;
        int airTicks = LeapPhysics.airTicks(plan.rise());
        if (!plan.requiresRunUp() && airTicks > 0) {
            double distance = Math.sqrt(dx * dx + dz * dz);
            double edge = LeapPhysics.takeoffEdge(halfWidth, dx / distance, dz / distance);
            double requiredSpeed = (distance - 1.5D * edge) / airTicks;
            speedShare = Mth.clamp((requiredSpeed - MIN_REQUIRED_SPEED) / REQUIRED_SPEED_RANGE, 0.0D, 1.0D);
            difficulty = SPEED_WEIGHT * speedShare
                    + (plan.rise() > RISE_THRESHOLD ? RISE_WEIGHT : 0.0D)
                    + (dx != 0 && dz != 0 ? DIAGONAL_WEIGHT : 0.0D)
                    + (plan.landing() == LeapSimulator.Landing.GROUND && isNarrowLanding(level, to) ? NARROW_WEIGHT : 0.0D)
                    + (plan.precise() ? PRECISE_WEIGHT : 0.0D);
        }

        LeapDanger danger = LeapDanger.SAFE;
        int depth = 0;
        BlockPos bottom = null;
        LongList columns = LeapPhysics.sweptColumns(from.getX(), from.getZ(), to.getX(), to.getZ(), halfWidth);
        for (int i = 0; i < columns.size(); i++) {
            int x = BlockPos.getX(columns.getLong(i));
            int z = BlockPos.getZ(columns.getLong(i));
            if ((x == from.getX() && z == from.getZ()) || (x == to.getX() && z == to.getZ())) continue;
            Bottom column = cache != null ? cache.get(level, x, from.getY(), z) : Bottom.scan(level, x, from.getY(), z);
            LeapDanger columnDanger = column.classify(from.getY(), health);
            int columnDepth = column.depth(from.getY());
            if (bottom == null || columnDanger.isWorseThan(danger) || (columnDanger == danger && columnDepth > depth)) {
                danger = columnDanger;
                depth = columnDepth;
                bottom = new BlockPos(x, from.getY() - columnDepth, z);
            }
        }
        return new LeapAssessment(danger, depth, bottom, speedShare, Mth.clamp(difficulty, 0.0D, 1.0D));
    }

    private static boolean isNarrowLanding(BlockGetter level, BlockPos landing) {
        int standable = 0;
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            if (canStandAt(level, landing.relative(direction))) standable++;
        }
        return standable < MIN_STANDABLE_NEIGHBOURS;
    }

    private static boolean canStandAt(BlockGetter level, BlockPos pos) {
        if (!level.getFluidState(pos).isEmpty()) return false;
        BlockProfile feet = BlockProfiles.at(level, pos);
        boolean floor = feet.isLowFloor() || (feet.shape() == BlockProfile.Shape.EMPTY && BlockProfiles.at(level, pos.below()).hasFloor());
        return floor && !feet.isUnsafeToLand() && BlockProfiles.at(level, pos.above()).shape() == BlockProfile.Shape.EMPTY;
    }

    public static class Cache {
        private final Long2ObjectMap<Bottom> bottoms = new Long2ObjectOpenHashMap<>();

        private Bottom get(BlockGetter level, int x, int topY, int z) {
            return this.bottoms.computeIfAbsent(BlockPos.asLong(x, topY, z), _ -> Bottom.scan(level, x, topY, z));
        }

        public void clear() {
            this.bottoms.clear();
        }
    }

    private record Bottom(int supportY, double distanceFactor, double damageFactor, BlockProfiles.Hazard hazard, boolean deadly) {

        private static Bottom scan(BlockGetter level, int x, int topY, int z) {
            BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos(x, topY, z);
            if (BlockProfiles.hazardOf(level, cursor) == BlockProfiles.Hazard.LETHAL) return deadly(topY - 1);
            for (int y = topY - 1; y >= topY - 1 - MAX_SCAN_DEPTH; y--) {
                if (y < level.getMinY()) break;
                cursor.set(x, y, z);
                FluidState fluid = level.getFluidState(cursor);
                if (fluid.is(FluidTags.LAVA)) return deadly(y);
                if (!fluid.isEmpty() && fluid.getFluidType().getIsWaterLike()) return new Bottom(y, 1.0D, 0.0D, BlockProfiles.Hazard.NONE, false);
                BlockProfile profile = BlockProfiles.at(level, cursor);
                if (profile.fallDamageMultiplier() <= 0.0F) return new Bottom(y, 1.0D, 0.0D, BlockProfiles.Hazard.NONE, false);
                if (!profile.hasFloor()) continue;
                BlockProfiles.Hazard hazard = BlockProfiles.hazardOf(level, cursor).worst(BlockProfiles.hazardOf(level, cursor.above()));
                if (hazard == BlockProfiles.Hazard.LETHAL) return deadly(y);
                return new Bottom(y, profile.fallDistanceMultiplier(), profile.fallDamageMultiplier(), hazard, false);
            }
            return deadly(Math.max(level.getMinY(), topY - 1 - MAX_SCAN_DEPTH));
        }

        private static Bottom deadly(int supportY) {
            return new Bottom(supportY, 1.0D, 1.0D, BlockProfiles.Hazard.LETHAL, true);
        }

        private int depth(int topY) {
            return topY - (this.supportY + 1);
        }

        private LeapDanger classify(int topY, float health) {
            if (this.deadly) return LeapDanger.LETHAL;
            double damage = Math.max(0.0D, depth(topY) * this.distanceFactor - SAFE_FALL) * this.damageFactor;
            LeapDanger danger;
            if (damage >= health) {
                danger = LeapDanger.LETHAL;
            } else if (damage <= SAFE_DAMAGE) {
                danger = LeapDanger.SAFE;
            } else if (damage <= RISKY_HEALTH_SHARE * health) {
                danger = LeapDanger.DANGEROUS;
            } else {
                danger = LeapDanger.RISKY;
            }
            return switch (this.hazard) {
                case NONE -> danger;
                case MILD -> danger.raise();
                case SEVERE -> danger.raise().atLeast(LeapDanger.RISKY);
                case LETHAL -> LeapDanger.LETHAL;
            };
        }
    }
}
