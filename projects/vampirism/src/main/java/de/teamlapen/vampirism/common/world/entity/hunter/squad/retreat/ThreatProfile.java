package de.teamlapen.vampirism.common.world.entity.hunter.squad.retreat;

import de.teamlapen.vampirism.common.core.ModDataMaps;
import de.teamlapen.vampirism.common.datamaps.HunterThreat;
import de.teamlapen.vampirism.common.world.entity.hunter.brain.HunterThreats;
import net.minecraft.world.entity.LivingEntity;

import java.util.Objects;

public record ThreatProfile(double attackRange, double dangerRadius, double safeRadius, boolean neverFight) {

    private static final double MELEE_REACH = 0.83D;
    private static final double MIN_DANGER_RADIUS = 8.0D;
    private static final double DANGER_MARGIN = 4.0D;
    private static final double AVOIDED_DANGER_RADIUS = 16.0D;
    private static final double SAFE_MARGIN = 16.0D;

    public static ThreatProfile of(LivingEntity entity) {
        HunterThreat data = Objects.requireNonNullElse(entity.typeHolder().getData(ModDataMaps.HUNTER_THREAT_MAP), HunterThreat.DEFAULT);
        double attackRange = data.attackRange().map(Float::doubleValue).orElse(entity.getBbWidth() / 2.0D + MELEE_REACH);
        double defaultDanger = HunterThreats.isAvoided(entity) ? AVOIDED_DANGER_RADIUS : Math.max(MIN_DANGER_RADIUS, attackRange + DANGER_MARGIN);
        double dangerRadius = data.dangerRadius().map(Float::doubleValue).orElse(defaultDanger);
        double safeRadius = data.safeRadius().map(Float::doubleValue).orElse(dangerRadius + SAFE_MARGIN);
        return new ThreatProfile(attackRange, dangerRadius, safeRadius, data.neverFight());
    }
}
