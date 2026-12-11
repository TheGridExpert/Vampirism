package de.teamlapen.vampirism.common.world.entity.hunter.squad.tactic;

import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import de.teamlapen.vampirism.common.world.entity.hunter.brain.HunterThreats;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.HunterSquad;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.SquadContext;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.SquadTactic;
import de.teamlapen.vampirism.common.world.entity.hunter.village.HunterVillageCapture;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Comparator;

public class VillageCaptureTactic implements SquadTactic {

    public static final VillageCaptureTactic INSTANCE = new VillageCaptureTactic();

    private VillageCaptureTactic() {
    }

    @Override
    public void apply(SquadContext context) {
        HunterSquad squad = context.squad();
        if (context.hasThreats() || squad.isRetreating()) return;
        HunterVillageCapture village = findVillage(squad);
        if (village == null) return;

        Vec3 center = context.squadCenter();
        LivingEntity opponent = village.findOpponents(context.level()).stream()
                .filter(entity -> !squad.unreachable().contains(entity))
                .min(Comparator.comparingDouble(entity -> entity.position().distanceToSqr(center)))
                .orElse(null);
        if (opponent == null) return;

        for (Hunter hunter : context.freeMembers(hunter -> hunter.canAttack(opponent) && HunterThreats.canEngage(hunter, opponent))) {
            context.claimOrder(hunter).target(opponent);
        }
    }

    public static void approach(SquadContext context) {
        for (Hunter hunter : context.freeMembers(hunter -> hunter.getVillageCapture().isApproaching())) {
            Vec3 destination = hunter.getVillageCapture().destination();
            if (destination != null) context.claimOrder(hunter).position(destination);
        }
    }

    private static @Nullable HunterVillageCapture findVillage(HunterSquad squad) {
        Hunter leader = squad.leader();
        if (leader != null && leader.getVillageCapture().isActive()) return leader.getVillageCapture();
        for (Hunter member : squad.members()) {
            if (member.getVillageCapture().isActive()) return member.getVillageCapture();
        }
        return null;
    }
}
