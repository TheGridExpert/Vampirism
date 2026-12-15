package de.teamlapen.vampirism.common.world.entity.hunter.squad.tactic;

import de.teamlapen.vampirism.common.world.entity.ai.behaviour.BallisticAim;
import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import de.teamlapen.vampirism.common.world.entity.hunter.crucifix.CrucifixOrders;
import de.teamlapen.vampirism.common.world.entity.hunter.crucifix.HunterCrucifix;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.SquadContext;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.SquadOrder;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.SquadTactic;
import de.teamlapen.vampirism.common.world.items.CrucifixItem;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;

public class CrucifixTactic implements SquadTactic {

    public static final CrucifixTactic INSTANCE = new CrucifixTactic();

    private static final int ORDER_TICKS = 15;
    private static final double COVER_OFFSET = 2.0D;
    private static final double PURSUIT_RANGE = 12.0D;
    private static final double CLOSING_SPEED = 0.02D;
    private static final double REAR_RANGE = 6.0D;

    private CrucifixTactic() {
    }

    @Override
    public void apply(SquadContext context) {
        CrucifixOrders orders = context.squad().crucifixOrders();
        orders.clear();
        if (!context.hasThreats()) return;

        List<LivingEntity> affected = context.threats().stream().filter(CrucifixItem::isAffected).toList();
        if (affected.isEmpty()) return;
        if (context.members().stream().noneMatch(HunterCrucifix::isReady)) return;

        long now = context.level().getGameTime();
        long until = now + ORDER_TICKS;
        coverWounded(context, orders, affected, until);
        guardRear(context, orders, affected, now, until);
        coverFlight(context, orders, affected, now, until);
    }

    private static void coverWounded(SquadContext context, CrucifixOrders orders, List<LivingEntity> affected, long until) {
        for (Hunter wounded : context.members()) {
            SquadOrder order = context.orderOf(wounded);
            if (order == null || order.getWithdraw() == null || !wounded.isWounded()) continue;
            LivingEntity pursuer = findPursuer(wounded, affected);
            if (pursuer == null) continue;

            Hunter carrier = nearest(context.members(), wounded.position(), member -> member != wounded && member.isMeleeClass() && context.isFree(member) && HunterCrucifix.isReady(member) && !orders.isOrdered(member));
            if (carrier == null) continue;

            Vec3 toPursuer = flatDirection(pursuer.position().subtract(wounded.position()));
            Vec3 spot = context.findSafeGround(wounded.position().add(toPursuer.scale(COVER_OFFSET)), wounded.getY());
            context.claimOrder(carrier).position(spot).weaponsReady().target(pursuer);
            orders.put(carrier, new CrucifixOrders.Order(CrucifixOrders.Kind.COVER, wounded, pursuer, until));
        }
    }

    private static void guardRear(SquadContext context, CrucifixOrders orders, List<LivingEntity> affected, long now, long until) {
        for (Hunter backliner : context.members()) {
            if (backliner.isMeleeClass() || HunterCrucifix.isReady(backliner)) continue;
            for (LivingEntity enemy : affected) {
                if (enemy.distanceTo(backliner) >= REAR_RANGE || isCovered(context, enemy, now)) continue;
                Hunter carrier = nearest(context.members(), backliner.position(), member -> HunterCrucifix.isReady(member) && !orders.isOrdered(member)
                        && member.distanceTo(backliner) <= HunterCrucifix.rangeOf(member) && member.distanceTo(enemy) <= HunterCrucifix.rangeOf(member));
                if (carrier == null) continue;
                orders.put(carrier, new CrucifixOrders.Order(CrucifixOrders.Kind.REAR, backliner, enemy, until));
                break;
            }
        }
    }

    private static void coverFlight(SquadContext context, CrucifixOrders orders, List<LivingEntity> affected, long now, long until) {
        if (!context.squad().isRetreating()) return;
        Hunter carrier = nearest(context.members(), context.threatCenter(), member -> HunterCrucifix.isReady(member) && !orders.isOrdered(member));
        if (carrier == null) return;
        double range = HunterCrucifix.rangeOf(carrier);
        affected.stream()
                .filter(enemy -> enemy.distanceTo(carrier) <= range && !isCovered(context, enemy, now))
                .min(Comparator.comparingDouble(carrier::distanceToSqr))
                .ifPresent(enemy -> orders.put(carrier, new CrucifixOrders.Order(CrucifixOrders.Kind.FLIGHT, null, enemy, until)));
    }

    private static @Nullable LivingEntity findPursuer(Hunter wounded, List<LivingEntity> affected) {
        return affected.stream()
                .filter(enemy -> enemy.distanceTo(wounded) <= PURSUIT_RANGE && ((enemy instanceof Mob mob && mob.getTarget() == wounded) || closingSpeed(enemy, wounded) > CLOSING_SPEED))
                .min(Comparator.comparingDouble(wounded::distanceToSqr))
                .orElse(null);
    }

    private static boolean isCovered(SquadContext context, LivingEntity enemy, long now) {
        for (Hunter member : context.members()) {
            if (member.getCrucifix().covers(enemy, now)) return true;
        }
        return false;
    }

    private static @Nullable Hunter nearest(List<Hunter> members, Vec3 point, Predicate<Hunter> filter) {
        Hunter best = null;
        double bestDistance = Double.MAX_VALUE;
        for (Hunter member : members) {
            if (!member.isAlive() || !filter.test(member)) continue;
            double distance = member.position().distanceToSqr(point);
            if (distance < bestDistance) {
                bestDistance = distance;
                best = member;
            }
        }
        return best;
    }

    private static double closingSpeed(LivingEntity enemy, LivingEntity target) {
        Vec3 toTarget = flatDirection(target.position().subtract(enemy.position()));
        Vec3 motion = BallisticAim.observedStep(enemy).subtract(BallisticAim.observedStep(target));
        double vx = motion.x;
        double vz = motion.z;
        return vx * toTarget.x + vz * toTarget.z;
    }

    private static Vec3 flatDirection(Vec3 vector) {
        Vec3 flat = new Vec3(vector.x, 0.0D, vector.z);
        return flat.lengthSqr() < 1.0E-4D ? Vec3.ZERO : flat.normalize();
    }
}
