package de.teamlapen.vampirism.common.world.entity.hunter.squad.tactic;

import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import de.teamlapen.vampirism.common.world.entity.hunter.brain.HunterThreats;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.SquadContext;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.SquadTactic;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.UnreachableThreats;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public class UnreachableTactic implements SquadTactic {

    public static final UnreachableTactic INSTANCE = new UnreachableTactic();

    private static final double RETURN_FIRE_RANGE = 16.0D;
    private static final double SNIPE_RANGE = 16.0D;
    private static final double GUARD_DISTANCE = 3.5D;
    private static final double PLAYER_GUARD_DISTANCE = 8.0D;
    private static final double GUARD_SPACING = 2.0D;
    private static final int MAX_GUARDS = 2;
    private static final double[] COVER_RADII = {2.0D, 4.0D, 6.0D, 8.0D};
    private static final int COVER_DIRECTIONS = 12;
    private static final double ALLY_WEIGHT = 0.5D;
    private static final double[] WITHDRAW_DISTANCES = {8.0D, 12.0D, 16.0D, 20.0D};
    private static final double[] WITHDRAW_ANGLES = {0.0D, 30.0D, -30.0D, 60.0D, -60.0D};
    private static final double WITHDRAW_SPACING = 2.0D;
    private static final double[] SIEGE_RADII = {6.0D, 8.0D, 10.0D};
    private static final int SIEGE_DIRECTIONS = 16;
    private static final double SIEGE_SPACING = 2.0D;
    private static final double[] LURE_DISTANCES = {6.0D, 8.0D, 10.0D};
    private static final double[] LURE_ANGLES = {0.0D, 25.0D, -25.0D, 50.0D, -50.0D};
    private static final double LURE_SIGHT_RANGE = 64.0D;

    private UnreachableTactic() {
    }

    @Override
    public void apply(SquadContext context) {
        UnreachableThreats registry = context.squad().unreachable();
        registry.clearRoles();
        if (registry.isEmpty() || context.squad().isRetreating()) return;

        List<UnreachableThreats.Entry> entries = new ArrayList<>(registry.active());
        entries.sort(Comparator.comparingInt(entry -> entry.response().ordinal()));
        for (UnreachableThreats.Entry entry : entries) {
            switch (entry.response()) {
                case COVER -> cover(context, registry, entry);
                case MEET -> meet(context, registry, entry);
                case LURE -> lure(context, registry, entry);
                case SNIPE -> snipe(context, registry, entry);
                default -> {
                }
            }
        }
    }

    private static void cover(SquadContext context, UnreachableThreats registry, UnreachableThreats.Entry entry) {
        LivingEntity enemy = entry.enemy();
        double range = UnreachableThreats.shotRange(enemy);
        List<Hunter> shooters = HunterThreats.canShoot(enemy)
                ? context.freeMembers(hunter -> hunter.isRangedClass() && hunter.distanceTo(enemy) <= RETURN_FIRE_RANGE && context.hasClearShot(hunter, hunter.position(), enemy))
                : List.of();
        for (Hunter shooter : shooters) {
            registry.assign(entry, shooter, UnreachableThreats.Role.RETURN_FIRE);
            context.claimOrder(shooter).target(enemy).position(shooter.position());
        }

        if (enemy instanceof Player) {
            siege(context, registry, entry, range);
        } else if (shooters.isEmpty()) {
            withdraw(context, registry, entry, range);
        } else {
            for (Hunter hunter : context.freeMembers(member -> entry.spot(member) != null || !context.isHiddenFrom(enemy, member.position(), range))) {
                Vec3 spot = findCover(context, entry, hunter, range);
                if (spot == null) continue;
                registry.assign(entry, hunter, UnreachableThreats.Role.COVER);
                context.claimOrder(hunter).position(spot);
            }
        }
    }

    private static @Nullable Vec3 findCover(SquadContext context, UnreachableThreats.Entry entry, Hunter hunter, double range) {
        LivingEntity enemy = entry.enemy();
        Vec3 cached = entry.spot(hunter);
        if (cached != null && context.isHiddenFrom(enemy, cached, range)) return cached;

        Vec3 origin = hunter.position();
        Vec3 allies = context.squadCenter();
        Vec3 best = null;
        double bestScore = Double.MAX_VALUE;
        for (double radius : COVER_RADII) {
            for (int i = 0; i < COVER_DIRECTIONS; i++) {
                double angle = Math.PI * 2.0D * i / COVER_DIRECTIONS;
                Vec3 spot = context.findStandingSpot(origin.x + Math.cos(angle) * radius, origin.z + Math.sin(angle) * radius, origin.y);
                if (spot == null || !context.isHiddenFrom(enemy, spot, range)) continue;
                double score = spot.distanceTo(origin) + ALLY_WEIGHT * spot.distanceTo(allies);
                if (score < bestScore) {
                    bestScore = score;
                    best = spot;
                }
            }
            if (best != null) break;
        }
        entry.setSpot(hunter, best);
        return best;
    }

    private static void withdraw(SquadContext context, UnreachableThreats registry, UnreachableThreats.Entry entry, double range) {
        LivingEntity enemy = entry.enemy();
        Vec3 rally = entry.rally();
        if (rally == null || !context.isHiddenFrom(enemy, rally, range)) {
            rally = findRally(context, enemy, range);
            entry.setRally(rally);
        }
        if (rally == null) return;

        Vec3 away = horizontalDirection(enemy.position(), rally, context.front().reverse());
        Vec3 side = new Vec3(-away.z, 0.0D, away.x);
        List<Hunter> free = context.freeMembers(_ -> true);
        for (int i = 0; i < free.size(); i++) {
            Hunter hunter = free.get(i);
            Vec3 offset = side.scale((i - (free.size() - 1) / 2.0D) * WITHDRAW_SPACING);
            registry.assign(entry, hunter, UnreachableThreats.Role.WITHDRAW);
            context.claimOrder(hunter).position(context.findSafeGround(rally.add(offset), rally.y));
        }
    }

    private static @Nullable Vec3 findRally(SquadContext context, LivingEntity enemy, double range) {
        Vec3 center = context.squadCenter();
        Vec3 away = horizontalDirection(enemy.position(), center, context.front().reverse());
        for (double distance : WITHDRAW_DISTANCES) {
            for (double angle : WITHDRAW_ANGLES) {
                Vec3 direction = away.yRot((float) Math.toRadians(angle));
                Vec3 spot = context.findStandingSpot(center.x + direction.x * distance, center.z + direction.z * distance, center.y);
                if (spot != null && context.isHiddenFrom(enemy, spot, range)) return spot;
            }
        }
        return null;
    }

    private static void siege(SquadContext context, UnreachableThreats registry, UnreachableThreats.Entry entry, double range) {
        LivingEntity enemy = entry.enemy();
        BlockPos end = entry.pathEnd();
        Vec3 base = end != null ? Vec3.atBottomCenterOf(end) : enemy.position();
        List<Vec3> taken = new ArrayList<>();
        List<Hunter> free = context.freeMembers(_ -> true);
        free.sort(Comparator.comparingDouble(hunter -> hunter.distanceToSqr(base)));
        for (Hunter hunter : free) {
            Vec3 cached = entry.spot(hunter);
            Vec3 spot = cached != null && context.isHiddenFrom(enemy, cached, range) && isApart(cached, taken) ? cached : findSiegeSpot(context, enemy, base, hunter, range, taken);
            entry.setSpot(hunter, spot);
            if (spot == null) continue;
            taken.add(spot);
            registry.assign(entry, hunter, UnreachableThreats.Role.SIEGE);
            context.claimOrder(hunter).position(spot).facing(base.add(0.0D, 1.0D, 0.0D)).weaponsReady();
        }
    }

    private static @Nullable Vec3 findSiegeSpot(SquadContext context, LivingEntity enemy, Vec3 base, Hunter hunter, double range, List<Vec3> taken) {
        Vec3 best = null;
        double bestDistance = Double.MAX_VALUE;
        for (double radius : SIEGE_RADII) {
            for (int i = 0; i < SIEGE_DIRECTIONS; i++) {
                double angle = Math.PI * 2.0D * i / SIEGE_DIRECTIONS;
                Vec3 spot = context.findStandingSpot(base.x + Math.cos(angle) * radius, base.z + Math.sin(angle) * radius, base.y);
                if (spot == null || !isApart(spot, taken) || !context.isHiddenFrom(enemy, spot, range)) continue;
                double distance = spot.distanceToSqr(hunter.position());
                if (distance < bestDistance) {
                    bestDistance = distance;
                    best = spot;
                }
            }
        }
        return best;
    }

    private static boolean isApart(Vec3 spot, List<Vec3> taken) {
        for (Vec3 other : taken) {
            if (other.distanceTo(spot) < SIEGE_SPACING) return false;
        }
        return true;
    }

    private static void meet(SquadContext context, UnreachableThreats registry, UnreachableThreats.Entry entry) {
        BlockPos descentPos = entry.descent();
        if (descentPos == null) return;
        LivingEntity enemy = entry.enemy();
        Vec3 descent = Vec3.atBottomCenterOf(descentPos);
        List<Hunter> guards = context.freeMembers(Hunter::isMeleeClass).stream()
                .sorted(Comparator.comparingDouble(hunter -> hunter.distanceToSqr(descent)))
                .limit(MAX_GUARDS)
                .toList();
        if (guards.isEmpty()) return;

        Vec3 away = horizontalDirection(descent, context.squadCenter(), horizontalDirection(descent, guards.getFirst().position(), context.front().reverse()));
        Vec3 side = new Vec3(-away.z, 0.0D, away.x);
        double distance = enemy instanceof Player ? PLAYER_GUARD_DISTANCE : GUARD_DISTANCE;
        Vec3 face = descent.add(0.0D, 1.0D, 0.0D);
        for (int i = 0; i < guards.size(); i++) {
            Hunter guard = guards.get(i);
            double shift = guards.size() == 1 ? 0.0D : (i == 0 ? -GUARD_SPACING : GUARD_SPACING);
            Vec3 post = context.findSafeGround(descent.add(away.scale(distance)).add(side.scale(shift)), descent.y);
            registry.assign(entry, guard, UnreachableThreats.Role.GUARD);
            context.claimOrder(guard).position(post).facing(face).weaponsReady();
        }
    }

    private static void lure(SquadContext context, UnreachableThreats registry, UnreachableThreats.Entry entry) {
        Hunter lurer = entry.victim();
        BlockPos converge = entry.converge();
        if (lurer == null || converge == null || !context.isFree(lurer)) return;
        LivingEntity enemy = entry.enemy();
        Vec3 meeting = Vec3.atBottomCenterOf(converge);

        Vec3 spot = entry.spot(lurer);
        if (spot == null || !context.isHiddenFrom(enemy, spot, LURE_SIGHT_RANGE)) {
            spot = findLureSpot(context, enemy, lurer, meeting);
            entry.setSpot(lurer, spot);
        }
        if (spot == null) return;
        registry.assign(entry, lurer, UnreachableThreats.Role.LURE);
        context.claimOrder(lurer).position(spot).facing(meeting.add(0.0D, 1.0D, 0.0D)).weaponsReady();
    }

    private static @Nullable Vec3 findLureSpot(SquadContext context, LivingEntity enemy, Hunter lurer, Vec3 meeting) {
        Vec3 origin = lurer.position();
        Vec3 toward = horizontalDirection(origin, meeting, horizontalDirection(enemy.position(), origin, context.front()));
        for (double distance : LURE_DISTANCES) {
            for (double angle : LURE_ANGLES) {
                Vec3 direction = toward.yRot((float) Math.toRadians(angle));
                Vec3 spot = context.findStandingSpot(origin.x + direction.x * distance, origin.z + direction.z * distance, origin.y);
                if (spot != null && context.isHiddenFrom(enemy, spot, LURE_SIGHT_RANGE)) return spot;
            }
        }
        return null;
    }

    private static void snipe(SquadContext context, UnreachableThreats registry, UnreachableThreats.Entry entry) {
        if (!context.isRelaxed()) return;
        LivingEntity enemy = entry.enemy();
        Hunter shooter = context.freeMembers(hunter -> hunter.isRangedClass() && hunter.distanceTo(enemy) <= SNIPE_RANGE && context.hasClearShot(hunter, hunter.position(), enemy)).stream()
                .min(Comparator.comparingDouble(hunter -> hunter.distanceToSqr(enemy)))
                .orElse(null);
        if (shooter == null) return;
        registry.assign(entry, shooter, UnreachableThreats.Role.SNIPE);
        context.claimOrder(shooter).target(enemy).position(shooter.position());
    }

    private static Vec3 horizontalDirection(Vec3 from, Vec3 to, Vec3 fallback) {
        Vec3 direction = new Vec3(to.x - from.x, 0.0D, to.z - from.z);
        if (direction.lengthSqr() < 1.0E-4D) direction = new Vec3(fallback.x, 0.0D, fallback.z);
        return direction.lengthSqr() < 1.0E-4D ? new Vec3(1.0D, 0.0D, 0.0D) : direction.normalize();
    }
}
