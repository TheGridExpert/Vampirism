package de.teamlapen.vampirism.common.world.entity.hunter.squad.tactic;

import de.teamlapen.faction.api.world.ICaptureAttributes;
import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import de.teamlapen.vampirism.common.world.entity.hunter.brain.HunterThreats;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.HunterSquad;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.SquadContext;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.SquadOrder;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.SquadTactic;
import de.teamlapen.vampirism.common.world.entity.hunter.village.HunterVillageCapture;
import de.teamlapen.vampirism.common.world.entity.hunter.village.RaidAlarm;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Comparator;
import java.util.HashSet;
import java.util.List;

public class VillageCaptureTactic implements SquadTactic {

    public static final VillageCaptureTactic INSTANCE = new VillageCaptureTactic();

    private static final double NOTICE_RADIUS = 12.0D;
    private static final double SPREAD = 2.5D;

    private VillageCaptureTactic() {
    }

    @Override
    public void apply(SquadContext context) {
        HunterSquad squad = context.squad();
        HunterVillageCapture village = findVillage(squad);
        if (village == null) return;

        ICaptureAttributes attributes = village.attributes();
        if (attributes == null) return;

        List<LivingEntity> opponents = village.findOpponents(context.level()).stream()
                .filter(entity -> !squad.unreachable().contains(entity))
                .toList();
        RaidAlarm alarm = RaidAlarm.of(context.level(), attributes.getPosition());
        alarm.update(context, attributes, opponents);
        if (context.hasThreats() || squad.isRetreating() || opponents.isEmpty()) return;

        Vec3 center = context.squadCenter();

        LivingEntity nearest = opponents.stream().min(Comparator.comparingDouble(entity -> entity.position().distanceToSqr(center))).orElseThrow();
        if (nearest.position().distanceTo(center) <= NOTICE_RADIUS) {
            for (Hunter hunter : context.freeMembers(hunter -> hunter.canAttack(nearest) && HunterThreats.canEngage(hunter, nearest))) {
                context.claimOrder(hunter).target(nearest);
            }
            return;
        }

        alarm.directRinger(context, attributes);
        Vec3 lead = alarm.revealedLead(squad, center);
        Vec3 waypoint = lead != null ? lead : squad.villageSweep(context.level(), attributes.getPosition(), attributes.getVillageArea()).next(context.level(), center, new HashSet<>(squad.members()), alarm.revealed());
        List<Hunter> sweepers = context.freeMembers(hunter -> true);
        for (int i = 0; i < sweepers.size(); i++) {
            Vec3 spot = i == 0 ? waypoint : waypoint.add(new Vec3(SPREAD, 0.0D, 0.0D).yRot(i * Mth.TWO_PI / Math.max(1, sweepers.size() - 1)));
            SquadOrder order = context.claimOrder(sweepers.get(i)).position(context.findSafeGround(spot, waypoint.y));
            if (lead != null) order.hurry();
        }
    }

    public static void approach(SquadContext context) {
        for (Hunter hunter : context.freeMembers(hunter -> hunter.getVillageCapture().isApproaching())) {
            Vec3 destination = hunter.getVillageCapture().destination();
            if (destination != null) context.claimOrder(hunter).position(destination);
        }
    }

    public static @Nullable HunterVillageCapture findVillage(HunterSquad squad) {
        Hunter leader = squad.leader();
        if (leader != null && leader.getVillageCapture().isActive()) return leader.getVillageCapture();
        for (Hunter member : squad.members()) {
            if (member.getVillageCapture().isActive()) return member.getVillageCapture();
        }
        return null;
    }
}
