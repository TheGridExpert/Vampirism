package de.teamlapen.vampirism.common.world.entity.hunter.squad.tactic;

import de.teamlapen.vampirism.common.core.ModMemoryTypes;
import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import de.teamlapen.vampirism.common.world.entity.hunter.brain.HunterThreats;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.SquadContext;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.SquadTactic;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.TargetAllocator;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class FocusFireTactic implements SquadTactic {

    public static final FocusFireTactic INSTANCE = new FocusFireTactic();

    private static final int MAX_SHOOTERS_PER_TARGET = 3;

    private static final double HIDDEN_PENALTY = 8.0D;
    private static final double KEEP_TARGET_BONUS = 4.0D;
    private static final double SUPPORT_BONUS = 6.0D;
    private static final double PRIORITY_BONUS = 4.0D;
    private static final double WOUNDED_BONUS = 4.0D;
    private static final double WOUNDED_ALLY_BONUS = 4.0D;
    private static final double DANGER_BONUS = 12.0D;

    private FocusFireTactic() {
    }

    @Override
    public void apply(SquadContext context) {
        if (!context.hasThreats()) return;

        List<Hunter> shooters = context.freeMembers(Hunter::isRangedClass);
        if (shooters.isEmpty()) return;

        List<LivingEntity> targets = context.threats().stream().filter(HunterThreats::canShoot).toList();
        if (targets.isEmpty()) return;

        Map<LivingEntity, List<Hunter>> plan = TargetAllocator.allocateTargets(shooters, targets,
                TargetAllocator.createProportionalCapacity(targets, shooters.size(), _ -> MAX_SHOOTERS_PER_TARGET),
                (shooter, target) -> calculateAssignmentCost(context, shooter, target),
                HunterThreats::isWorthEngaging);

        Map<Hunter, LivingEntity> assignments = new LinkedHashMap<>();
        plan.forEach((target, assigned) -> assigned.forEach(shooter -> assignments.put(shooter, target)));
        for (Hunter shooter : shooters) {
            if (assignments.containsKey(shooter)) continue;
            LivingEntity current = shooter.getBrain().getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null);
            if (current != null && targets.contains(current) && canKeepShooting(shooter, current)) assignments.put(shooter, current);
        }
        context.squad().firing().plan(context, assignments);
    }

    private static boolean canKeepShooting(Hunter shooter, LivingEntity target) {
        if (!HunterThreats.canEngage(shooter, target)) return false;
        if (HunterThreats.isExplosive(target) && shooter.distanceTo(target) < HunterThreats.getMinShootDistance(target)) return false;
        return HunterThreats.isWorthEngaging(shooter, target);
    }

    private static double calculateAssignmentCost(SquadContext context, Hunter shooter, LivingEntity target) {
        LivingEntity current = shooter.getBrain().getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null);
        double distance = shooter.distanceTo(target);
        if (HunterThreats.isExplosive(target) && target != current && distance < HunterThreats.getMinShootDistance(target)) return Double.POSITIVE_INFINITY;

        double cost = distance;
        if (!shooter.getBrain().getMemory(ModMemoryTypes.NEAREST_VISIBLE_HOSTILES.get()).map(visible -> visible.contains(target)).orElse(false)) cost += HIDDEN_PENALTY;
        if (target == current) cost -= KEEP_TARGET_BONUS;
        Hunter victim = context.getVictimOf(target);
        if (victim != null || context.isAttackingWard(target)) cost -= SUPPORT_BONUS;
        if (victim != null && victim.isWounded()) cost -= WOUNDED_ALLY_BONUS;
        if (HunterThreats.isPriority(target)) cost -= PRIORITY_BONUS;
        if (HunterThreats.isImmediateDanger(shooter, target)) cost -= DANGER_BONUS;
        cost -= (1.0D - target.getHealth() / target.getMaxHealth()) * WOUNDED_BONUS;
        return cost;
    }
}
