package de.teamlapen.vampirism.common.world.entity.ai.behaviour;

import de.teamlapen.vampirism.common.core.ModMemoryTypes;
import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import de.teamlapen.vampirism.common.world.entity.hunter.LookoutSpots;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.behavior.BlockPosTracker;
import net.minecraft.world.entity.ai.behavior.OneShot;
import net.minecraft.world.entity.ai.behavior.declarative.BehaviorBuilder;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public class LeaveWater {

    private static final int SEARCH_RADIUS = 10;
    private static final int SEARCH_INTERVAL = 20;
    private static final int[] VERTICAL_OFFSETS = {0, 1, -1, 2, -2, 3};
    private static final List<int[]> OFFSETS = createOffsets();

    public static OneShot<Hunter> create(float speed) {
        return BehaviorBuilder.create(instance -> instance.group(
                instance.absent(MemoryModuleType.WALK_TARGET),
                instance.absent(ModMemoryTypes.SQUAD_POSITION.get()),
                instance.absent(ModMemoryTypes.SQUAD_MARCH.get())
        ).apply(instance, (walkTargetAcc, _, _) -> ((level, hunter, _) -> {
            if (!hunter.isInWater() || hunter.tickCount % SEARCH_INTERVAL != 0) return false;

            BlockPos shore = findShore(level, hunter.blockPosition());
            if (shore == null) return false;

            walkTargetAcc.set(new WalkTarget(new BlockPosTracker(shore), speed, 0));
            return true;
        })));
    }

    private static @Nullable BlockPos findShore(ServerLevel level, BlockPos from) {
        BlockPos.MutableBlockPos spot = new BlockPos.MutableBlockPos();
        for (int[] offset : OFFSETS) {
            for (int dy : VERTICAL_OFFSETS) {
                spot.set(from.getX() + offset[0], from.getY() + dy, from.getZ() + offset[1]);
                if (LookoutSpots.canStandAt(level, spot)) return spot.immutable();
            }
        }
        return null;
    }

    private static List<int[]> createOffsets() {
        List<int[]> offsets = new ArrayList<>();
        for (int dx = -SEARCH_RADIUS; dx <= SEARCH_RADIUS; dx++) {
            for (int dz = -SEARCH_RADIUS; dz <= SEARCH_RADIUS; dz++) {
                if (dx * dx + dz * dz <= SEARCH_RADIUS * SEARCH_RADIUS) offsets.add(new int[]{dx, dz});
            }
        }
        offsets.sort(Comparator.comparingInt(offset -> offset[0] * offset[0] + offset[1] * offset[1]));
        return List.copyOf(offsets);
    }
}
