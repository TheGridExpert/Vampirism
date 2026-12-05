package de.teamlapen.vampirism.common.world.entity.ai.behaviour;

import de.teamlapen.vampirism.common.core.ModMemoryTypes;
import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import de.teamlapen.vampirism.common.world.entity.hunter.gaze.GazeInterest;
import de.teamlapen.vampirism.common.world.entity.hunter.gaze.GazeKind;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.behavior.OneShot;
import net.minecraft.world.entity.ai.behavior.declarative.BehaviorBuilder;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;

import java.util.List;

public class WatchFight {

    public static OneShot<Hunter> create(double closeThreatDistance) {
        return BehaviorBuilder.create(instance -> instance.group(
                instance.present(MemoryModuleType.ATTACK_TARGET),
                instance.registered(ModMemoryTypes.NEAREST_VISIBLE_HOSTILES.get())
        ).apply(instance, (targetAcc, hostilesAcc) -> (_, hunter, _) -> {
            if (hunter.isHoldingPotion() || hunter.isUsingItem()) return false;

            LivingEntity target = instance.get(targetAcc);
            boolean offered = false;
            for (LivingEntity hostile : instance.tryGet(hostilesAcc).orElse(List.of())) {
                if (hostile == target || !hostile.isAlive() || hunter.distanceTo(hostile) >= closeThreatDistance) continue;
                hunter.getGaze().offer(GazeInterest.of(GazeKind.THREAT, hostile));
                offered = true;
            }
            return offered;
        }));
    }
}
