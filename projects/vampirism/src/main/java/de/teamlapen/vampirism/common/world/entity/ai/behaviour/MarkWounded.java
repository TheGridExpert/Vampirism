package de.teamlapen.vampirism.common.world.entity.ai.behaviour;

import de.teamlapen.vampirism.common.core.ModMemoryTypes;
import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.HunterSquad;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.retreat.SquadRetreat;
import net.minecraft.util.Unit;
import net.minecraft.world.entity.ai.behavior.OneShot;
import net.minecraft.world.entity.ai.behavior.declarative.BehaviorBuilder;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;

public class MarkWounded {

    private static final float WOUNDED_HEALTH = 0.25F;
    private static final float RECOVERED_HEALTH = 0.6F;
    private static final float CALM_RECOVERED_HEALTH = 0.4F;
    private static final long UNTARGETED_TICKS = 200L;

    public static OneShot<Hunter> create() {
        return BehaviorBuilder.create(instance -> instance.group(
                instance.registered(ModMemoryTypes.WOUNDED.get()),
                instance.registered(MemoryModuleType.ATTACK_TARGET),
                instance.registered(MemoryModuleType.WALK_TARGET)
        ).apply(instance, (woundedAcc, targetAcc, walkAcc) -> (level, hunter, gameTime) -> {
            float health = hunter.getHealth() / hunter.getMaxHealth();
            boolean wounded = instance.tryGet(woundedAcc).isPresent();
            if (!wounded) {
                if (health >= WOUNDED_HEALTH) return false;
                woundedAcc.set(Unit.INSTANCE);
                targetAcc.erase();
                walkAcc.erase();
                return true;
            }
            if (health > RECOVERED_HEALTH || health > CALM_RECOVERED_HEALTH && isCalm(hunter, gameTime)) {
                woundedAcc.erase();
                return true;
            }
            return false;
        }));
    }

    private static boolean isCalm(Hunter hunter, long gameTime) {
        HunterSquad squad = hunter.getSquad();
        if (squad == null) return false;
        return squad.retreat().ticksSinceTargeted(hunter, gameTime) >= UNTARGETED_TICKS && squad.retreat().ratio() >= SquadRetreat.CONFIDENT_RATIO;
    }
}
