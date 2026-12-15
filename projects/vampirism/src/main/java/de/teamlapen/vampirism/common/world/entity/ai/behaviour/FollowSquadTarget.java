package de.teamlapen.vampirism.common.world.entity.ai.behaviour;

import de.teamlapen.vampirism.common.core.ModMemoryTypes;
import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import de.teamlapen.vampirism.common.world.entity.hunter.brain.HunterThreats;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.behavior.OneShot;
import net.minecraft.world.entity.ai.behavior.declarative.BehaviorBuilder;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;

public class FollowSquadTarget {

    public static OneShot<Hunter> create() {
        return BehaviorBuilder.create(instance -> instance.group(
                instance.present(ModMemoryTypes.SQUAD_TARGET.get()),
                instance.registered(MemoryModuleType.ATTACK_TARGET),
                instance.registered(MemoryModuleType.CANT_REACH_WALK_TARGET_SINCE),
                instance.absent(ModMemoryTypes.WOUNDED.get()),
                instance.absent(ModMemoryTypes.SQUAD_WITHDRAW.get())
        ).apply(instance, (squadTargetAcc, attackTargetAcc, cantReachAcc, _, _) -> (level, hunter, _) -> {
            LivingEntity target = instance.get(squadTargetAcc);
            if (!target.isAlive() || target.level() != hunter.level() || !hunter.canAttack(target) || !HunterThreats.canEngage(hunter, target) || !HunterThreats.isWorthEngaging(hunter, target)) {
                squadTargetAcc.erase();
                return false;
            }

            LivingEntity current = instance.tryGet(attackTargetAcc).orElse(null);
            if (current == target) return false;
            if (current != null && current.isAlive() && HunterThreats.isImmediateDanger(hunter, current)) return false;

            attackTargetAcc.set(target);
            cantReachAcc.erase();
            return true;
        }));
    }
}
