package de.teamlapen.vampirism.common.world.entity.hunter.squad.tactic;

import de.teamlapen.vampirism.common.core.ModMemoryTypes;
import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.HunterSquad;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.SquadContext;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.SquadTactic;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.march.SquadMarch;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;

import java.util.Comparator;
import java.util.List;

public class MarchTactic implements SquadTactic {

    public static final MarchTactic INSTANCE = new MarchTactic();

    private MarchTactic() {
    }

    @Override
    public void apply(SquadContext context) {
        HunterSquad squad = context.squad();
        SquadMarch march = squad.march();
        if (context.hasThreats() || squad.isRetreating() || squad.leader() == null || (squad.post() != null && context.isRelaxed())) {
            march.reset();
            return;
        }

        List<Hunter> free = context.freeMembers(_ -> true);
        List<Hunter> marchers = free.stream().filter(MarchTactic::canMarch).toList();
        Hunter leader = squad.leader();
        BlockPos tether = free.stream().filter(hunter -> !marchers.contains(hunter))
                .min(Comparator.comparingDouble(leader::distanceToSqr))
                .map(Hunter::blockPosition)
                .orElse(null);
        march.plan(context.level(), marchers, !context.isRelaxed(), tether, squad.noiseCheck().isActive());

        long now = context.level().getGameTime();
        for (Hunter hunter : marchers) {
            SquadMarch.Member member = march.member(hunter);
            if (member != null) context.claimOrder(hunter).march(march).facing(march.facingFor(member, now));
        }
    }

    public static boolean canMarch(Hunter hunter) {
        Brain<Hunter> brain = hunter.getBrain();
        return hunter.isRelaxed()
                && !brain.hasMemoryValue(MemoryModuleType.ATTACK_TARGET)
                && !brain.hasMemoryValue(ModMemoryTypes.PASTIME.get())
                && !brain.hasMemoryValue(ModMemoryTypes.FISHING_SPOT.get())
                && !brain.hasMemoryValue(ModMemoryTypes.BREWING_STATION.get())
                && !brain.hasMemoryValue(ModMemoryTypes.CURE_TARGET.get())
                && !brain.hasMemoryValue(ModMemoryTypes.WOUNDED.get());
    }
}
