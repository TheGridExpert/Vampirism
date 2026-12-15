package de.teamlapen.vampirism.common.world.entity.hunter.brain;

import de.teamlapen.vampirism.common.tags.ModEntityTags;
import de.teamlapen.vampirism.common.util.Helper;
import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import de.teamlapen.vampirism.common.world.entity.hunter.lantern.HunterLantern;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.HunterSquad;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.UnreachableThreats;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;

import java.util.List;

public class HunterThreats {

    public static final double EXPLOSIVE_MIN_SHOOT_DISTANCE = 10.0D;
    public static final double CHARGED_EXPLOSIVE_MIN_SHOOT_DISTANCE = 14.0D;
    private static final double DEEP_BELOW = 8.0D;
    private static final int MAX_DIVE_DEPTH = 8;
    private static final double MAX_SHOT_DISTANCE = 24.0D;
    private static final double MAX_THROW_DISTANCE = 16.0D;
    private static final int DEEP_DIVE_DEPTH = 3;
    private static final double NOMINAL_HEALTH = 10.0D;
    private static final double PURSUIT_CLOSE_RADIUS = 8.0D;
    private static final double IMMEDIATE_DANGER_RADIUS = 6.0D;
    private static final int PLAYER_PROVOCATION_TICKS = 200;
    private static final double PRESSING_RADIUS = 4.0D;
    private static final double PRESSING_ATTACKER_RADIUS = 8.0D;
    private static final int PRESSING_HURT_TICKS = 100;
    public static boolean isDistraction(Hunter hunter, LivingEntity target) {
        if (isImportant(target) || target instanceof Player || hunter.getLastHurtByMob() == target || isProvoked(target)) return false;
        return hunter.getVillageCapture().isActive() || !hunter.isWithinEngageRange(target.position());
    }

    public static boolean isExplosive(LivingEntity entity) {
        return entity.is(ModEntityTags.HUNTER_THREAT_EXPLOSIVE);
    }

    public static boolean isAvoided(LivingEntity entity) {
        return entity.is(ModEntityTags.HUNTER_THREAT_AVOID);
    }

    public static boolean isPriority(LivingEntity entity) {
        return entity.is(ModEntityTags.HUNTER_THREAT_PRIORITY);
    }

    public static boolean isImportant(LivingEntity entity) {
        return Helper.isVampire(entity) || entity.is(ModEntityTags.HUNTER_THREAT_IMPORTANT);
    }

    public static boolean canMelee(LivingEntity entity) {
        return isMeleeable(entity) && !isSubmerged(entity);
    }

    public static boolean canMeleeDiving(LivingEntity entity) {
        return isMeleeable(entity) && (!isSubmerged(entity) || isWithinDiveDepth(entity));
    }

    private static boolean isMeleeable(LivingEntity entity) {
        return !isExplosive(entity) && !entity.is(ModEntityTags.HUNTER_THREAT_RANGED_ONLY);
    }

    public static boolean isWithinDiveDepth(LivingEntity entity) {
        return getDepthBelowAir(entity) <= MAX_DIVE_DEPTH;
    }

    private static int getDepthBelowAir(LivingEntity entity) {
        BlockPos.MutableBlockPos cursor = BlockPos.containing(entity.getX(), entity.getEyeY(), entity.getZ()).mutable();
        for (int depth = 0; depth <= MAX_DIVE_DEPTH; depth++) {
            if (!entity.level().getFluidState(cursor).is(FluidTags.WATER)) {
                return entity.level().getBlockState(cursor).getCollisionShape(entity.level(), cursor).isEmpty() ? depth : Integer.MAX_VALUE;
            }
            cursor.move(Direction.UP);
        }
        return Integer.MAX_VALUE;
    }

    private static boolean canDiveTo(Hunter hunter, LivingEntity target) {
        return hunter.isMeleeClass() && isSubmerged(target) && isMeleeable(target) && isWithinDiveDepth(target);
    }

    public static boolean needsDeepDive(Hunter hunter, LivingEntity target) {
        return canDiveTo(hunter, target) && getDepthBelowAir(target) >= DEEP_DIVE_DEPTH;
    }

    public static boolean canShoot(LivingEntity entity) {
        return !entity.is(ModEntityTags.HUNTER_THREAT_MELEE_ONLY) && !isSubmerged(entity);
    }

    public static boolean isInDeepWater(LivingEntity entity) {
        return entity.isInWater() && !Hunter.isShallowWater(entity.level(), entity.blockPosition());
    }

    public static boolean isSubmerged(LivingEntity entity) {
        return entity.isUnderWater() && isInDeepWater(entity);
    }

    public static boolean requiresProvocation(LivingEntity entity) {
        return entity.is(ModEntityTags.HUNTER_THREAT_PROVOKED_ONLY);
    }

    public static boolean isProvoked(LivingEntity entity) {
        return entity instanceof Mob mob && mob.getTarget() instanceof Hunter;
    }

    public static boolean isPursued(Hunter hunter, double safeDistance) {
        for (LivingEntity entity : hunter.getBrain().getMemory(MemoryModuleType.NEAREST_LIVING_ENTITIES).orElse(List.of())) {
            if (hunter.distanceTo(entity) < safeDistance && isPursuer(hunter, entity)) return true;
        }
        return false;
    }

    public static boolean isImmediateDanger(Hunter hunter, LivingEntity entity) {
        if (hunter.distanceTo(entity) > IMMEDIATE_DANGER_RADIUS || !isPursuer(hunter, entity)) return false;
        return entity instanceof Player || entity instanceof Mob mob && mob.getTarget() == hunter;
    }

    public static boolean isPursuer(Hunter hunter, LivingEntity entity) {
        if (!entity.isAlive() || entity instanceof Hunter) return false;
        if (entity instanceof Player player) return !player.isSpectator() && isHostilePlayer(hunter, player) && hunter.distanceTo(player) < PURSUIT_CLOSE_RADIUS;
        if (!(entity instanceof Monster || Helper.isVampire(entity))) return false;
        if (requiresProvocation(entity) && !isProvoked(entity)) return false;
        if (HunterLantern.ignores(hunter, entity)) return false;
        if (entity instanceof Mob mob && mob.getTarget() == hunter) return true;
        return hunter.distanceTo(entity) < PURSUIT_CLOSE_RADIUS;
    }

    private static boolean isHostilePlayer(Hunter hunter, Player player) {
        if (hunter.getBrain().isMemoryValue(MemoryModuleType.ATTACK_TARGET, player)) return true;
        if (hunter.getLastHurtByMob() == player && hunter.tickCount - hunter.getLastHurtByMobTimestamp() <= PLAYER_PROVOCATION_TICKS) return true;
        return Helper.isVampire(player) || hunter.getHostility().isHostile(player, hunter.level().getGameTime());
    }

    public static double getMinShootDistance(LivingEntity entity) {
        if (!isExplosive(entity)) return 0.0D;
        return entity instanceof Creeper creeper && creeper.isPowered() ? CHARGED_EXPLOSIVE_MIN_SHOOT_DISTANCE : EXPLOSIVE_MIN_SHOOT_DISTANCE;
    }

    public static boolean isActiveThreat(LivingEntity entity) {
        if (entity instanceof Player) return true;
        if (!(entity instanceof Mob mob)) return false;

        LivingEntity victim = mob.getTarget();
        return victim != null && (victim instanceof Hunter || victim instanceof Player || !(victim instanceof Enemy));
    }

    public static boolean shouldLure(LivingEntity target) {
        return isSubmerged(target) && isActiveThreat(target);
    }

    public static boolean shouldLure(Hunter hunter, LivingEntity target) {
        return shouldLure(target) && !canDiveTo(hunter, target);
    }

    public static boolean isPressing(Hunter hunter, LivingEntity target) {
        double distanceSqr = hunter.distanceToSqr(target);
        if (distanceSqr <= PRESSING_RADIUS * PRESSING_RADIUS) return true;
        if (distanceSqr > PRESSING_ATTACKER_RADIUS * PRESSING_ATTACKER_RADIUS) return false;
        if (target instanceof Mob mob && mob.getTarget() == hunter) return true;
        return hunter.getLastHurtByMob() == target && hunter.tickCount - hunter.getLastHurtByMobTimestamp() <= PRESSING_HURT_TICKS;
    }

    public static boolean canShootFromHere(Hunter hunter, LivingEntity target) {
        double range = hunter.isRangedClass() ? MAX_SHOT_DISTANCE : hunter.isAlchemistClass() ? MAX_THROW_DISTANCE : 0.0D;
        return range > 0.0D && canShoot(target) && hunter.distanceToSqr(target) <= range * range && hunter.getSensing().hasLineOfSight(target);
    }

    public static boolean isUnreachableFor(Hunter hunter, LivingEntity target) {
        if (canShootFromHere(hunter, target)) return false;
        HunterSquad squad = hunter.getSquad();
        if (squad == null || !squad.unreachable().blocks(hunter, target)) return false;
        return !isPressing(hunter, target) || !hunter.canReach(target);
    }

    public static boolean isWorthEngaging(Hunter hunter, LivingEntity target) {
        if (!canDiveTo(hunter, target) && isSubmerged(target)) return isActiveThreat(target);
        if (canShootFromHere(hunter, target)) return true;
        if (isDeepBelow(hunter, target)) return false;
        HunterSquad squad = hunter.getSquad();
        if (squad != null) {
            UnreachableThreats.Role role = squad.unreachable().roleOf(hunter, target);
            if (role == UnreachableThreats.Role.SNIPE || role == UnreachableThreats.Role.RETURN_FIRE) return true;
            if (isUnreachableFor(hunter, target)) return false;
        }
        if (canDiveTo(hunter, target)) return (isActiveThreat(target) || Helper.isVampire(target)) && hunter.canReach(target);
        if (isSubmerged(target)) return isActiveThreat(target);
        if (!hunter.isMeleeClass() && isActiveThreat(target)) return true;
        return hunter.canReach(target);
    }

    public static boolean isDeepBelow(Hunter hunter, LivingEntity target) {
        return hunter.getY() - target.getY() > DEEP_BELOW && !target.level().canSeeSky(target.blockPosition().above());
    }

    public static boolean canEngage(Hunter hunter, LivingEntity target) {
        return hunter.isMeleeClass() ? canMeleeDiving(target) : canShoot(target);
    }

    public static double calculatePower(LivingEntity entity) {
        return entity.getHealth() * calculateDamageWeight(entity);
    }

    public static double calculateDamagePower(LivingEntity entity) {
        return NOMINAL_HEALTH * calculateDamageWeight(entity);
    }

    public static double calculateDamageWeight(LivingEntity entity) {
        double damage = entity.getAttributes().hasAttribute(Attributes.ATTACK_DAMAGE) ? entity.getAttributeValue(Attributes.ATTACK_DAMAGE) : 2.0D;
        double weight = isExplosive(entity) ? 3.0D : isPriority(entity) ? 1.5D : 1.0D;
        return Math.max(1.0D, damage) * weight;
    }
}
