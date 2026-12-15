package de.teamlapen.vampirism.common.world.entity.ai.behaviour;

import de.teamlapen.vampirism.common.core.ModMemoryTypes;
import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import de.teamlapen.vampirism.common.world.entity.hunter.brain.HunterAi;
import de.teamlapen.vampirism.common.world.entity.hunter.brain.HunterThreats;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.behavior.OneShot;
import net.minecraft.world.entity.ai.behavior.declarative.BehaviorBuilder;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;

public class DefendAgainstImmediateDanger {

    private static final int CHECK_INTERVAL = 5;

    public static OneShot<Hunter> create() {
        return BehaviorBuilder.create(instance -> instance.group(
                instance.registered(MemoryModuleType.ATTACK_TARGET),
                instance.registered(MemoryModuleType.CANT_REACH_WALK_TARGET_SINCE),
                instance.absent(ModMemoryTypes.SQUAD_WITHDRAW.get())
        ).apply(instance, (attackTargetAcc, cantReachAcc, _) -> (level, hunter, _) -> {
            if ((hunter.tickCount + hunter.getId()) % CHECK_INTERVAL != 0 || hunter.isSneaking()) return false;
            LivingEntity current = instance.tryGet(attackTargetAcc).orElse(null);
            if (current != null && current.isAlive() && HunterThreats.isImmediateDanger(hunter, current)) return false;
            LivingEntity danger = HunterAi.findImmediateDanger(level, hunter);
            if (danger == null || danger == current) return false;
            attackTargetAcc.set(danger);
            cantReachAcc.erase();
            return true;
        }));
    }
}
