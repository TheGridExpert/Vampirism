package de.teamlapen.vampirism.common.world.entity.hunter.squad.tactic;

import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import de.teamlapen.vampirism.common.world.entity.hunter.HunterPost;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.HunterSquad;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.PatrolArea;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.SquadContext;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.SquadTactic;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.march.SquadMarch;

import java.util.List;

public class RelaxedPatrolTactic implements SquadTactic {

    @Override
    public void apply(SquadContext context) {
        HunterSquad squad = context.squad();
        HunterPost post = squad.post();
        if (!context.isRelaxed() || post == null || squad.leader() == null) {
            squad.clearPairs();
            return;
        }

        long now = context.level().getGameTime();
        PatrolArea override = squad.retreat().patrolOverride(post.center(), now);
        PatrolArea area = override != null ? override : new PatrolArea(post.center(), post.radius());
        List<Hunter> free = context.freeMembers(_ -> true);
        for (SquadMarch pair : List.copyOf(squad.pairs())) {
            List<Hunter> hunters = pair.members().stream().map(SquadMarch.Member::hunter).toList();
            if (hunters.size() < 2 || !free.containsAll(hunters) || !hunters.stream().allMatch(MarchTactic::canMarch)) pair.reset();
            if (!pair.isFinished()) pair.plan(context.level(), hunters, false, null, false);
            if (pair.isFinished()) squad.removePair(pair);
        }

        for (Hunter hunter : free) {
            SquadMarch pair = squad.pairOf(hunter);
            SquadMarch.Member member = pair != null ? pair.member(hunter) : null;
            if (member != null) {
                context.claimOrder(hunter).march(pair).facing(pair.facingFor(member, now));
            } else {
                context.claimOrder(hunter).patrolArea(area);
            }
        }
    }
}
