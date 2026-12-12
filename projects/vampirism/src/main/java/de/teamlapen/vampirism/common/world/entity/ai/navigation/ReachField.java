package de.teamlapen.vampirism.common.world.entity.ai.navigation;

import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import org.jspecify.annotations.Nullable;

public final class ReachField {

    private static final double DETOUR_FACTOR = 1.5D;
    private static final int CHANGE_MARGIN = 4;

    private final BlockPos start;
    private final LongOpenHashSet cells;
    private final float frontier;
    private final float maxPathLength;
    private final boolean lengthLimited;
    private final boolean hazards;
    private final BoundingBox area;

    ReachField(BlockPos start, LongOpenHashSet cells, float frontier, float maxPathLength, boolean lengthLimited, boolean hazards) {
        this.start = start;
        this.cells = cells;
        this.frontier = frontier;
        this.maxPathLength = maxPathLength;
        this.lengthLimited = lengthLimited;
        this.hazards = hazards;
        this.area = bounds(start, cells).inflatedBy(CHANGE_MARGIN);
    }

    public int size() {
        return this.cells.size();
    }

    public BoundingBox area() {
        return this.area;
    }

    public boolean covers(BlockPos pos) {
        return this.cells.contains(pos.asLong());
    }

    public HunterPathNavigation.@Nullable Probe answer(BlockPos target, int reachRange) {
        if (this.hazards || isWithinReach(target, reachRange)) return null;
        double straight = Math.sqrt(this.start.distSqr(target));
        boolean complete = this.frontier == Float.MAX_VALUE;
        if (!complete && straight * DETOUR_FACTOR + reachRange > this.frontier) return null;
        HunterPathFinder.Outcome outcome = !complete ? HunterPathFinder.Outcome.BUDGET
                : this.lengthLimited && straight * DETOUR_FACTOR > this.maxPathLength ? HunterPathFinder.Outcome.LENGTH
                : HunterPathFinder.Outcome.CLOSED;
        return new HunterPathNavigation.Probe(null, outcome, closestTo(target));
    }

    private boolean isWithinReach(BlockPos target, int reachRange) {
        for (int dx = -reachRange; dx <= reachRange; dx++) {
            int restX = reachRange - Math.abs(dx);
            for (int dy = -restX; dy <= restX; dy++) {
                int restY = restX - Math.abs(dy);
                for (int dz = -restY; dz <= restY; dz++) {
                    if (this.cells.contains(BlockPos.asLong(target.getX() + dx, target.getY() + dy, target.getZ() + dz))) return true;
                }
            }
        }
        return false;
    }

    private @Nullable BlockPos closestTo(BlockPos target) {
        long best = 0L;
        long bestDistance = Long.MAX_VALUE;
        LongIterator iterator = this.cells.iterator();
        while (iterator.hasNext()) {
            long cell = iterator.nextLong();
            long dx = BlockPos.getX(cell) - target.getX();
            long dy = BlockPos.getY(cell) - target.getY();
            long dz = BlockPos.getZ(cell) - target.getZ();
            long distance = dx * dx + dy * dy + dz * dz;
            if (distance < bestDistance) {
                bestDistance = distance;
                best = cell;
            }
        }
        return bestDistance == Long.MAX_VALUE ? null : BlockPos.of(best);
    }

    private static BoundingBox bounds(BlockPos start, LongOpenHashSet cells) {
        int minX = start.getX();
        int minY = start.getY();
        int minZ = start.getZ();
        int maxX = minX;
        int maxY = minY;
        int maxZ = minZ;
        LongIterator iterator = cells.iterator();
        while (iterator.hasNext()) {
            long cell = iterator.nextLong();
            minX = Math.min(minX, BlockPos.getX(cell));
            minY = Math.min(minY, BlockPos.getY(cell));
            minZ = Math.min(minZ, BlockPos.getZ(cell));
            maxX = Math.max(maxX, BlockPos.getX(cell));
            maxY = Math.max(maxY, BlockPos.getY(cell));
            maxZ = Math.max(maxZ, BlockPos.getZ(cell));
        }
        return new BoundingBox(minX, minY, minZ, maxX, maxY, maxZ);
    }
}
