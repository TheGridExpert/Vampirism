package de.teamlapen.vampirism.common.world.entity.ai.behaviour;

import de.teamlapen.vampirism.common.core.ModMemoryTypes;
import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import de.teamlapen.vampirism.common.world.entity.hunter.gaze.CreatureAttention;
import net.minecraft.util.Unit;
import net.minecraft.world.entity.ai.behavior.OneShot;
import net.minecraft.world.entity.ai.behavior.declarative.BehaviorBuilder;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.phys.Vec3;

public class ListenToPlayer {

    private static final int LISTEN_PAUSE = 20;

    public static OneShot<Hunter> create(float speed) {
        return BehaviorBuilder.create(instance -> instance.group(
                instance.registered(MemoryModuleType.WALK_TARGET),
                instance.absent(ModMemoryTypes.SQUAD_POSITION.get()),
                instance.absent(ModMemoryTypes.SQUAD_WITHDRAW.get()),
                instance.absent(ModMemoryTypes.SQUAD_MARCH.get()),
                instance.absent(ModMemoryTypes.CURE_TARGET.get())
        ).apply(instance, (walkTarget, _, _, _, _) -> (_, hunter, gameTime) -> {
            CreatureAttention attention = hunter.getGaze().attention();
            Vec3 stepBack = attention.takeStepBack();
            if (stepBack != null) {
                walkTarget.set(new WalkTarget(stepBack, speed, 0));
                return true;
            }
            if (!attention.wantsToListen(gameTime) || hunter.isAtLookoutSpot()) return false;
            walkTarget.erase();
            hunter.getNavigation().stop();
            hunter.getBrain().setMemoryWithExpiry(ModMemoryTypes.PATROL_COOLDOWN.get(), Unit.INSTANCE, LISTEN_PAUSE);
            return true;
        }));
    }
}
