package de.teamlapen.vampirism.common.world.entity.ai.behaviour;

import de.teamlapen.vampirism.common.core.ModMemoryTypes;
import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.behavior.BehaviorControl;
import net.minecraft.world.entity.ai.behavior.declarative.BehaviorBuilder;
import net.minecraft.world.entity.ai.behavior.declarative.MemoryAccessor;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import org.apache.commons.lang3.mutable.MutableInt;
import org.apache.commons.lang3.mutable.MutableObject;
import org.jspecify.annotations.Nullable;

import java.util.*;

public class InteractWithPassages {

    private static final int COOLDOWN_BEFORE_RERUNNING_IN_SAME_NODE = 20;
    private static final double SKIP_CLOSING_IF_FURTHER_AWAY_THAN = 3.0D;
    private static final double HOLD_OPEN_FOR_HUNTERS_WITHIN = 2.0D;

    public static BehaviorControl<LivingEntity> create() {
        MutableObject<@Nullable Node> lastNode = new MutableObject<>(null);
        MutableInt cooldown = new MutableInt(0);

        return BehaviorBuilder.create(instance -> instance.group(
                instance.present(MemoryModuleType.PATH),
                instance.registered(ModMemoryTypes.GATES_TO_CLOSE.get()),
                instance.registered(MemoryModuleType.NEAREST_LIVING_ENTITIES)
        ).apply(instance, (pathMem, toCloseMem, nearestMem) -> (level, entity, _) -> {
            Path path = instance.get(pathMem);
            if (path.notStarted() || path.isDone()) return false;

            if (Objects.equals(lastNode.getValue(), path.getNextNode())) {
                cooldown.setValue(COOLDOWN_BEFORE_RERUNNING_IN_SAME_NODE);
            } else if (cooldown.decrementAndGet() > 0) {
                return false;
            }
            lastNode.setValue(path.getNextNode());

            Node previousNode = path.getPreviousNode();
            Node nextNode = path.getNextNode();
            Set<GlobalPos> toClose = instance.tryGet(toCloseMem).orElse(null);

            if (previousNode != null) {
                BlockPos pos = previousNode.asBlockPos();
                BlockState state = level.getBlockState(pos);
                if (isPassage(state)) {
                    if (!isOpen(state)) setOpen(level, entity, pos, state, true);
                    toClose = remember(toCloseMem, toClose, level, pos);
                }
            }

            BlockPos nextPos = nextNode.asBlockPos();
            BlockState nextState = level.getBlockState(nextPos);
            if (isPassage(nextState) && !isOpen(nextState)) {
                setOpen(level, entity, nextPos, nextState, true);
                toClose = remember(toCloseMem, toClose, level, nextPos);
            }

            if (toClose != null) closeBehind(level, entity, previousNode, nextNode, toClose, instance.tryGet(nearestMem).orElse(List.of()));
            return true;
        }));
    }

    private static Set<GlobalPos> remember(MemoryAccessor<?, Set<GlobalPos>> memory, @Nullable Set<GlobalPos> current, ServerLevel level, BlockPos pos) {
        Set<GlobalPos> set = current != null ? current : new HashSet<>();
        set.add(GlobalPos.of(level.dimension(), pos));
        if (current == null) memory.set(set);
        return set;
    }

    public static boolean isPassage(BlockState state) {
        return state.getBlock() instanceof FenceGateBlock || state.is(BlockTags.MOB_INTERACTABLE_DOORS, s -> s.getBlock() instanceof DoorBlock);
    }

    public static boolean isOpen(BlockState state) {
        if (state.getBlock() instanceof DoorBlock door) return door.isOpen(state);
        return state.getValue(FenceGateBlock.OPEN);
    }

    public static void setOpen(ServerLevel level, LivingEntity entity, BlockPos pos, BlockState state, boolean open) {
        if (state.getBlock() instanceof DoorBlock door) {
            door.setOpen(entity, level, state, pos, open);
            return;
        }
        if (!(state.getBlock() instanceof FenceGateBlock gate)) return;
        level.setBlock(pos, state.setValue(FenceGateBlock.OPEN, open), 10);
        level.playSound(entity, pos, open ? gate.openSound : gate.closeSound, SoundSource.BLOCKS, 1.0F, level.getRandom().nextFloat() * 0.1F + 0.9F);
        level.gameEvent(entity, open ? GameEvent.BLOCK_OPEN : GameEvent.BLOCK_CLOSE, pos);
    }

    private static void closeBehind(ServerLevel level, LivingEntity entity, @Nullable Node previousNode, @Nullable Node nextNode, Set<GlobalPos> positions, List<LivingEntity> nearby) {
        Iterator<GlobalPos> iterator = positions.iterator();
        while (iterator.hasNext()) {
            GlobalPos globalPos = iterator.next();
            BlockPos pos = globalPos.pos();
            if (previousNode != null && previousNode.asBlockPos().equals(pos) || nextNode != null && nextNode.asBlockPos().equals(pos)) continue;

            iterator.remove();
            if (globalPos.dimension() != level.dimension() || !pos.closerToCenterThan(entity.position(), SKIP_CLOSING_IF_FURTHER_AWAY_THAN)) continue;
            BlockState state = level.getBlockState(pos);
            if (!isPassage(state) || !isOpen(state) || isHunterPassing(entity, pos, nearby)) continue;
            setOpen(level, entity, pos, state, false);
        }
    }

    private static boolean isHunterPassing(LivingEntity entity, BlockPos pos, List<LivingEntity> nearby) {
        for (LivingEntity other : nearby) {
            if (other == entity || !(other instanceof Hunter) || !other.isAlive() || !pos.closerToCenterThan(other.position(), HOLD_OPEN_FOR_HUNTERS_WITHIN)) continue;
            if (isPathThrough(other.getBrain(), pos)) return true;
        }
        return false;
    }

    private static boolean isPathThrough(Brain<?> brain, BlockPos pos) {
        Path path = brain.getMemory(MemoryModuleType.PATH).orElse(null);
        if (path == null || path.isDone()) return false;
        Node previousNode = path.getPreviousNode();
        return previousNode != null && pos.equals(previousNode.asBlockPos()) || pos.equals(path.getNextNode().asBlockPos());
    }
}
