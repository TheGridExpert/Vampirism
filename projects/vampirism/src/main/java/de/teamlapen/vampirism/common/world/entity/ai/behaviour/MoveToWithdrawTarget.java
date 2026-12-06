package de.teamlapen.vampirism.common.world.entity.ai.behaviour;

import de.teamlapen.vampirism.common.core.ModMemoryTypes;
import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.WithdrawOrder;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.ai.behavior.OneShot;
import net.minecraft.world.entity.ai.behavior.declarative.BehaviorBuilder;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;

import java.util.Optional;

public class MoveToWithdrawTarget {

    private static final int ARRIVAL_DISTANCE = 2;
    private static final double SAME_TARGET_DISTANCE = 1.0D;

    public static OneShot<Hunter> create() {
        return BehaviorBuilder.create(instance -> instance.group(
                instance.present(ModMemoryTypes.SQUAD_WITHDRAW.get()),
                instance.registered(MemoryModuleType.WALK_TARGET)
        ).apply(instance, (withdrawAcc, walkTargetAcc) -> (_, hunter, _) -> {
            WithdrawOrder order = instance.get(withdrawAcc);
            float speed = order.run() ? Hunter.RUN_SPEED : Hunter.WALK_SPEED;
            Optional<WalkTarget> current = instance.tryGet(walkTargetAcc);
            if (current.isPresent() && current.get().getTarget().currentPosition().distanceTo(order.target()) < SAME_TARGET_DISTANCE && current.get().getSpeedModifier() == speed) return false;
            if (hunter.blockPosition().distManhattan(BlockPos.containing(order.target())) <= ARRIVAL_DISTANCE) return false;

            walkTargetAcc.set(new WalkTarget(order.target(), speed, ARRIVAL_DISTANCE));
            return true;
        }));
    }
}
