package de.teamlapen.vampirism.common.world.entity.hunter.village;

import de.teamlapen.faction.api.event.FactionVillageEvent;
import de.teamlapen.faction.api.factions.IFaction;
import de.teamlapen.faction.api.factions.IFactionHelper;
import de.teamlapen.vampirism.common.core.ModFactions;
import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.HunterSquad;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.UnreachableThreats;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

import java.util.HashSet;
import java.util.Set;

public final class HunterRaidParticipation {

    private static final int UNREACHABLE_TICKS = 300;
    private static final int QUIET_TICKS = 200;
    private static final double SQUAD_MARGIN = 16.0D;

    public static void excludeUnreachable(FactionVillageEvent.CountParticipantsEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        Set<HunterSquad> squads = new HashSet<>();
        for (Hunter hunter : level.getEntitiesOfClass(Hunter.class, event.getVillageArea().inflate(SQUAD_MARGIN))) {
            HunterSquad squad = hunter.getSquad();
            if (squad != null && hunter.getVillageCapture().isActive()) squads.add(squad);
        }
        if (squads.isEmpty()) return;
        long now = level.getGameTime();
        for (LivingEntity candidate : event.getCandidates()) {
            if (candidate instanceof Player || IFaction.is(IFactionHelper.get().getFaction(candidate), ModFactions.HUNTER)) continue;
            if (candidate.tickCount - candidate.getLastHurtMobTimestamp() < QUIET_TICKS) continue;
            for (HunterSquad squad : squads) {
                UnreachableThreats.Entry entry = squad.unreachable().get(candidate);
                if (entry != null && now - entry.unreachableSince() >= UNREACHABLE_TICKS) {
                    event.exclude(candidate);
                    break;
                }
            }
        }
    }
}
