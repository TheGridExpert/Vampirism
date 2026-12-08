package de.teamlapen.vampirism.common.world.entity.ai.behaviour;

import de.teamlapen.vampirism.common.core.ModMemoryTypes;
import de.teamlapen.vampirism.common.world.entity.ai.navigation.Passages;
import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import de.teamlapen.vampirism.common.world.entity.hunter.brain.HunterMoveControl;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.behavior.BehaviorControl;
import net.minecraft.world.entity.ai.behavior.declarative.BehaviorBuilder;
import net.minecraft.world.entity.ai.behavior.declarative.MemoryAccessor;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.jspecify.annotations.Nullable;

import java.util.*;

public class InteractWithPassages {

    private static final int PASSING_LOOKAHEAD = 2;
    private static final double HOLD_OPEN_FOR_HUNTERS_WITHIN = 2.0D;
    private static final double OCCUPANCY_MARGIN = 0.1D;

    public static BehaviorControl<LivingEntity> create() {
        return BehaviorBuilder.create(instance -> instance.group(
                instance.registered(ModMemoryTypes.GATES_TO_CLOSE.get()),
                instance.registered(MemoryModuleType.NEAREST_LIVING_ENTITIES)
        ).apply(instance, (toCloseMem, nearestMem) -> (level, entity, _) -> {
            Path path = activePath(entity);
            Node previousNode = path != null ? path.getPreviousNode() : null;
            Node nextNode = path != null ? path.getNextNode() : null;
            Set<GlobalPos> toClose = instance.tryGet(toCloseMem).orElse(null);

            if (previousNode != null && isPassage(level.getBlockState(previousNode.asBlockPos()))) {
                toClose = remember(toCloseMem, toClose, level, previousNode.asBlockPos());
            }
            AABB body = entity.getBoundingBox();
            for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(body.minX, body.minY, body.minZ), BlockPos.containing(body.maxX, body.minY + 1.0D, body.maxZ))) {
                BlockState state = level.getBlockState(pos);
                if (isPassage(state)) toClose = remember(toCloseMem, toClose, level, Passages.anchor(pos, state));
            }

            if (toClose != null && !toClose.isEmpty()) closeBehind(level, entity, previousNode, nextNode, toClose, instance.tryGet(nearestMem).orElse(List.of()));
            return true;
        }));
    }

    private static @Nullable Path activePath(LivingEntity entity) {
        if (!(entity instanceof Mob mob)) return null;
        Path path = mob.getNavigation().getPath();
        return path == null || path.isDone() ? null : path;
    }

    private static Set<GlobalPos> remember(MemoryAccessor<?, Set<GlobalPos>> memory, @Nullable Set<GlobalPos> current, ServerLevel level, BlockPos pos) {
        Set<GlobalPos> set = current != null ? current : new HashSet<>();
        set.add(GlobalPos.of(level.dimension(), pos));
        if (current == null) memory.set(set);
        return set;
    }

    private static boolean isPassage(BlockState state) {
        return state.getBlock() instanceof FenceGateBlock || state.is(BlockTags.MOB_INTERACTABLE_DOORS, s -> s.getBlock() instanceof DoorBlock);
    }

    private static void closeBehind(ServerLevel level, LivingEntity entity, @Nullable Node previousNode, @Nullable Node nextNode, Set<GlobalPos> positions, List<LivingEntity> nearby) {
        Iterator<GlobalPos> iterator = positions.iterator();
        while (iterator.hasNext()) {
            GlobalPos globalPos = iterator.next();
            BlockPos pos = globalPos.pos();
            if (previousNode != null && previousNode.asBlockPos().equals(pos) || nextNode != null && nextNode.asBlockPos().equals(pos)) continue;
            if (globalPos.dimension() != level.dimension()) {
                iterator.remove();
                continue;
            }
            BlockState state = level.getBlockState(pos);
            if (!isPassage(state) || !Passages.isOpen(state) || !isWithinReach(entity, pos, state)) {
                iterator.remove();
                continue;
            }
            if (isOccupied(entity, pos, nearby) || isHunterPassing(entity, pos, nearby) || !canReachThrough(level, entity, pos, state)) continue;

            iterator.remove();
            Vec3 center = Vec3.atCenterOf(pos);
            if (entity instanceof Mob mob) mob.getLookControl().setLookAt(center.x, center.y, center.z);
            entity.swing(InteractionHand.MAIN_HAND);
            Passages.setOpen(level, entity, pos, state, false);
            if (entity instanceof Hunter hunter && hunter.getMoveControl() instanceof HunterMoveControl control) control.getPassages().forgetOwnFlip(pos);
        }
    }

    private static boolean isWithinReach(LivingEntity entity, BlockPos pos, BlockState state) {
        return Passages.isInHandReach(entity.getEyePosition(), pos, state, Passages.HAND_REACH);
    }

    private static boolean canReachThrough(ServerLevel level, LivingEntity entity, BlockPos pos, BlockState state) {
        return Passages.isInSight(level, entity.getEyePosition(), pos, state, CollisionContext.of(entity));
    }

    private static boolean isOccupied(LivingEntity entity, BlockPos pos, List<LivingEntity> nearby) {
        AABB cell = new AABB(pos).inflate(OCCUPANCY_MARGIN).expandTowards(0.0D, 1.0D, 0.0D);
        if (entity.getBoundingBox().intersects(cell)) return true;
        for (LivingEntity other : nearby) {
            if (other.isAlive() && other.getBoundingBox().intersects(cell)) return true;
        }
        return false;
    }

    private static boolean isHunterPassing(LivingEntity entity, BlockPos pos, List<LivingEntity> nearby) {
        for (LivingEntity other : nearby) {
            if (other == entity || !(other instanceof Hunter) || !other.isAlive() || !pos.closerToCenterThan(other.position(), HOLD_OPEN_FOR_HUNTERS_WITHIN)) continue;
            if (isPathThrough(activePath(other), pos)) return true;
        }
        return false;
    }

    private static boolean isPathThrough(@Nullable Path path, BlockPos pos) {
        if (path == null) return false;
        int last = Math.min(path.getNodeCount() - 1, path.getNextNodeIndex() + PASSING_LOOKAHEAD);
        for (int i = Math.max(0, path.getNextNodeIndex() - 1); i <= last; i++) {
            if (pos.equals(path.getNode(i).asBlockPos())) return true;
        }
        return false;
    }
}
