package de.teamlapen.vampirism.common.world.entity.ai.behaviour;

import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import de.teamlapen.vampirism.common.world.entity.hunter.brain.HunterThreats;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.behavior.OneShot;
import net.minecraft.world.entity.ai.behavior.declarative.BehaviorBuilder;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;

import java.util.Optional;

public class DropUnreachableTarget {

    private static final long TIRED_TICKS = 200L;

    public static OneShot<Hunter> create() {
        return BehaviorBuilder.create(instance -> instance.group(
                instance.present(MemoryModuleType.ATTACK_TARGET),
                instance.registered(MemoryModuleType.CANT_REACH_WALK_TARGET_SINCE),
                instance.registered(MemoryModuleType.WALK_TARGET)
        ).apply(instance, (targetAcc, cantReachAcc, walkTargetAcc) -> (_, hunter, gameTime) -> {
            LivingEntity target = instance.get(targetAcc);
            Optional<Long> since = instance.tryGet(cantReachAcc);
            boolean tired = since.isPresent() && gameTime - since.get() > TIRED_TICKS;
            if (HunterThreats.canShootFromHere(hunter, target)) {
                if (tired) {
                    walkTargetAcc.erase();
                    cantReachAcc.erase();
                }
                return false;
            }
            if (tired && !HunterThreats.isPressing(hunter, target)) hunter.reportUnreachable(target);
            if (!tired && !HunterThreats.isUnreachableFor(hunter, target)) return false;

            targetAcc.erase();
            walkTargetAcc.erase();
            cantReachAcc.erase();
            hunter.getNavigation().stop();
            return true;
        }));
    }
}
