package de.teamlapen.vampirism.common.world.entity.hunter.squad;

import de.teamlapen.vampirism.REFERENCE;
import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;

import java.util.HashSet;
import java.util.Set;

@EventBusSubscriber(modid = REFERENCE.MODID)
public class UnreachableThreatEvents {

    private static final double SHOT_NEAR_RANGE = 4.0D;

    @SubscribeEvent
    public static void onProjectileImpact(ProjectileImpactEvent event) {
        Projectile projectile = event.getProjectile();
        if (!(projectile.level() instanceof ServerLevel level) || !(projectile.getOwner() instanceof LivingEntity owner) || owner instanceof Hunter) return;
        Vec3 impact = event.getRayTraceResult().getLocation();
        AABB area = AABB.ofSize(impact, SHOT_NEAR_RANGE * 2.0D, SHOT_NEAR_RANGE * 2.0D, SHOT_NEAR_RANGE * 2.0D);
        Set<HunterSquad> squads = new HashSet<>();
        for (Hunter hunter : level.getEntitiesOfClass(Hunter.class, area, hunter -> hunter.isAlive() && hunter.distanceToSqr(impact) <= SHOT_NEAR_RANGE * SHOT_NEAR_RANGE)) {
            HunterSquad squad = hunter.getSquad();
            if (squad != null && squads.add(squad)) squad.unreachable().recordShot(owner, level.getGameTime());
        }
    }
}
