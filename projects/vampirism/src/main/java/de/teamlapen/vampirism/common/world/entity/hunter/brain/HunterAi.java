package de.teamlapen.vampirism.common.world.entity.hunter.brain;

import com.google.common.collect.ImmutableList;
import com.google.common.collect.ImmutableSet;
import com.mojang.datafixers.util.Pair;
import de.teamlapen.vampirism.common.core.ModActivities;
import de.teamlapen.vampirism.common.core.ModMemoryTypes;
import de.teamlapen.vampirism.common.core.ModSensors;
import de.teamlapen.vampirism.common.util.Helper;
import de.teamlapen.vampirism.common.world.entity.ai.behaviour.*;
import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import de.teamlapen.vampirism.common.world.entity.hunter.expression.HunterExpressions;
import de.teamlapen.vampirism.common.world.entity.hunter.gaze.GazeInterest;
import de.teamlapen.vampirism.common.world.entity.hunter.gaze.GazeKind;
import de.teamlapen.vampirism.common.world.entity.hunter.lantern.HunterLantern;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.HunterSquad;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.ActivityData;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.world.entity.ai.behavior.*;
import net.minecraft.world.entity.ai.behavior.declarative.BehaviorBuilder;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.entity.ai.sensing.Sensor;
import net.minecraft.world.entity.ai.sensing.SensorType;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.schedule.Activity;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

public class HunterAi {

    public static final int PATROL_RADIUS = 16;
    private static final float SPEED_MULTIPLIER_WHEN_PATROLLING = Hunter.WALK_SPEED;
    private static final int MIN_PROVOCATION_DELAY = 20;
    private static final int SELF_DEFENSE_MEMORY = 100;
    private static final double SELF_DEFENSE_RANGE = 8.0D;
    private static final int MAX_PROVOCATION_DELAY = 50;
    private static final int MIN_COMRADE_PROVOCATION_DELAY = 40;
    private static final int MAX_COMRADE_PROVOCATION_DELAY = 80;
    private static final int MIN_PATROL_COOLDOWN = 40;
    private static final int MAX_PATROL_COOLDOWN = 120;

    private static final double CURING_RANGE = 1.5D;
    private static final double CURING_RADIUS = 12.0D;
    private static final double MAX_HOSTILE_RADIUS_TO_CURE = 14.0D;
    private static final float SPEED_MULTIPLIER_WHEN_CHASING_CURE_TARGET = Hunter.RUN_SPEED;
    private static final int STARE_TICKS_AFTER_CURING = 100;

    private static final float SPEED_MULTIPLIER_WHEN_CHASING_TARGET = Hunter.RUN_SPEED;
    private static final float SPEED_MULTIPLIER_WHEN_DISTANCING_RANGED = Hunter.RUN_SPEED;
    private static final int MELEE_ATTACK_COOLDOWN = 20;
    private static final double TOO_CLOSE_ATTACK_DISTANCE = 1.0D;
    private static final double MIN_RANGE_ATTACK_DISTANCE = 7.5D;
    private static final double MAX_RANGE_ATTACK_DISTANCE = 15.0D;
    private static final double MIN_SUPPORT_DISTANCE = 5.0D;
    private static final double MAX_SUPPORT_DISTANCE = 8.0D;
    private static final double ALCHEMIST_WATCH_THREAT_DISTANCE = 6.0D;

    private static final float SPEED_MULTIPLIER_WHEN_LURING = Hunter.RUN_SPEED;
    private static final double LURE_DISTANCE = 8.0D;

    private static final float SPEED_MULTIPLIER_WHEN_FOLLOWING = Hunter.WALK_SPEED;
    private static final double FORMATION_TOLERANCE = 2.0D;
    private static final double COMBAT_POSITION_TOLERANCE = 1.5D;
    private static final float SPEED_MULTIPLIER_WHEN_EVADING = Hunter.RUN_SPEED;
    private static final int EVADE_DISTANCE = 12;

    private static final ImmutableList<SensorType<? extends Sensor<? super Hunter>>> SENSOR_TYPES = ImmutableList.of(
            SensorType.NEAREST_LIVING_ENTITIES,
            SensorType.NEAREST_PLAYERS,
            ModSensors.HUNTER_SPECIFIC_SENSOR.get(),
            ModSensors.HUNTER_DANGER_SENSOR.get()
    );
    private static final ImmutableList<MemoryModuleType<?>> MEMORY_TYPES = ImmutableList.of(
            MemoryModuleType.HOME,
            MemoryModuleType.PATH,
            MemoryModuleType.WALK_TARGET,
            MemoryModuleType.LOOK_TARGET,
            MemoryModuleType.CANT_REACH_WALK_TARGET_SINCE,
            MemoryModuleType.NEAREST_LIVING_ENTITIES,
            MemoryModuleType.NEAREST_VISIBLE_LIVING_ENTITIES,
            MemoryModuleType.NEAREST_VISIBLE_PLAYER,
            MemoryModuleType.ANGRY_AT,
            MemoryModuleType.ATTACK_TARGET,
            MemoryModuleType.ATTACK_COOLING_DOWN,
            ModMemoryTypes.PATROL_COOLDOWN.get(),
            ModMemoryTypes.LOOKOUT_COOLDOWN.get(),
            ModMemoryTypes.LOOKOUT_SPOT.get(),
            ModMemoryTypes.LOOKOUT_CANDIDATES.get(),
            ModMemoryTypes.LOOKOUT_STATUS.get(),
            ModMemoryTypes.REPOSITIONING_COOLDOWN.get(),
            ModMemoryTypes.WOUNDED.get(),
            ModMemoryTypes.WEAPONS_UNSHEATHED.get(),
            ModMemoryTypes.WEAPON_SHEATH_COOLDOWN.get(),
            ModMemoryTypes.CURE_TARGET.get(),
            ModMemoryTypes.AIM_TARGET.get(),
            ModMemoryTypes.SEE_TIME.get(),
            ModMemoryTypes.GATES_TO_CLOSE.get(),
            ModMemoryTypes.NEAREST_VISIBLE_HUNTERS.get(),
            ModMemoryTypes.NEAREST_VISIBLE_HOSTILES.get(),
            ModMemoryTypes.NEAREST_VISIBLE_INFECTED_ENTITIES.get(),
            ModMemoryTypes.DANGER.get(),
            ModMemoryTypes.CRUCIFIX_COOLDOWN.get(),
            ModMemoryTypes.SQUAD_TARGET.get(),
            ModMemoryTypes.SQUAD_POSITION.get(),
            ModMemoryTypes.SQUAD_WITHDRAW.get(),
            ModMemoryTypes.SQUAD_PATROL_AREA.get(),
            ModMemoryTypes.SQUAD_HURRY.get(),
            ModMemoryTypes.SQUAD_MARCH.get(),
            ModMemoryTypes.URGENT_SHOT.get(),
            ModMemoryTypes.PLANNED_PERIOD.get(),
            ModMemoryTypes.PASTIME.get(),
            ModMemoryTypes.PASTIME_DURATION.get(),
            ModMemoryTypes.FISHING_SPOT.get(),
            ModMemoryTypes.POTION_COOLDOWN.get(),
            ModMemoryTypes.BREWING_STATION.get(),
            ModMemoryTypes.BREWING.get(),
            ModMemoryTypes.BREWING_SEARCH_COOLDOWN.get()
    );

    @SuppressWarnings("deprecation")
    private static final Brain.Provider<Hunter> BRAIN_PROVIDER = Brain.provider(MEMORY_TYPES, SENSOR_TYPES, HunterAi::createActivities);

    public static Brain.Provider<Hunter> brainProvider() {
        return BRAIN_PROVIDER;
    }

    private static List<ActivityData<Hunter>> createActivities(Hunter hunter) {
        return List.of(
                initCoreActivity(),
                initPatrolActivity(),
                initFishActivity(),
                initBrewActivity(),
                initFightActivity(),
                initRetreatActivity(),
                initEvadeActivity()
        );
    }

    public static void initMemories(Hunter hunter) {
        GlobalPos globalpos = GlobalPos.of(hunter.level().dimension(), hunter.blockPosition());
        hunter.getBrain().setMemory(MemoryModuleType.HOME, globalpos);
    }

    private static ActivityData<Hunter> initCoreActivity() {
        return ActivityData.create(
                Activity.CORE,
                0,
                ImmutableList.of(
                        InteractWithPassages.create(),
                        MarkWounded.create(),
                        AvoidBumpingIntoOthers.create(0.5F),
                        new HandleHunterWeapons.Sheathe(),
                        DefendAgainstImmediateDanger.create(),
                        FollowSquadTarget.create(),
                        new UsePotions(),
                        new MoveToPatrolTarget(MIN_PATROL_COOLDOWN, MAX_PATROL_COOLDOWN)
                )
        );
    }

    private static ActivityData<Hunter> initPatrolActivity() {
        return ActivityData.create(
                Activity.IDLE,
                5,
                ImmutableList.of(
                        new ReloadCrossbow(),
                        new FollowMarch(),
                        new AnswerHelpRequest(SPEED_MULTIPLIER_WHEN_FOLLOWING),
                        MoveToSquadPosition.create(SPEED_MULTIPLIER_WHEN_FOLLOWING, FORMATION_TOLERANCE),
                        LeaveWater.create(SPEED_MULTIPLIER_WHEN_FOLLOWING),
                        unlessSneaking(RecoverSquadBanner.create(SPEED_MULTIPLIER_WHEN_FOLLOWING)),
                        new KeepLookout(SPEED_MULTIPLIER_WHEN_FOLLOWING),
                        FindBrewingStation.create(),
                        unlessSneaking(ListenToPlayer.create(SPEED_MULTIPLIER_WHEN_PATROLLING)),
                        PatrolAroundHome.create(PATROL_RADIUS, SPEED_MULTIPLIER_WHEN_PATROLLING),
                        unlessSneaking(FindCureTarget.create(CURING_RADIUS, MAX_HOSTILE_RADIUS_TO_CURE, SPEED_MULTIPLIER_WHEN_CHASING_CURE_TARGET)),
                        CureTargetIfClose.create(CURING_RANGE, STARE_TICKS_AFTER_CURING),
                        StartAttacking.create((_, _) -> true, HunterAi::findNearestValidAttackTarget)
                )
        );
    }

    private static ActivityData<Hunter> initFishActivity() {
        return ActivityData.create(
                ModActivities.HUNTER_FISH.get(),
                5,
                ImmutableList.of(
                        new GoFishing(SPEED_MULTIPLIER_WHEN_FOLLOWING),
                        StartAttacking.create((_, _) -> true, HunterAi::findNearestValidAttackTarget)
                ),
                ImmutableSet.of(Pair.of(ModMemoryTypes.FISHING_SPOT.get(), MemoryStatus.VALUE_PRESENT))
        );
    }

    private static ActivityData<Hunter> initBrewActivity() {
        return ActivityData.create(
                ModActivities.HUNTER_BREW.get(),
                5,
                ImmutableList.of(
                        new BrewPotions(SPEED_MULTIPLIER_WHEN_FOLLOWING),
                        StartAttacking.create((_, _) -> true, HunterAi::findNearestValidAttackTarget)
                ),
                ImmutableSet.of(Pair.of(ModMemoryTypes.BREWING_STATION.get(), MemoryStatus.VALUE_PRESENT))
        );
    }

    private static ActivityData<Hunter> initFightActivity() {
        return ActivityData.create(
                Activity.FIGHT,
                10,
                ImmutableList.of(
                        new HandleHunterWeapons.Unsheathe(),
                        DropUnreachableTarget.create(),
                        ifMelee(StopAttackingIfTargetInvalid.create((_, target) -> !HunterThreats.canMeleeDiving(target) && !HunterThreats.shouldLure(target))),
                        ifRanged(StopAttackingIfTargetInvalid.create((_, target) -> !HunterThreats.canShoot(target) && !HunterThreats.shouldLure(target), (_, _, _) -> {}, false)),
                        ifAlchemist(StopAttackingIfTargetInvalid.create((_, target) -> !HunterThreats.canShoot(target) && !HunterThreats.shouldLure(target), (_, _, _) -> {}, false)),
                        ifAlchemist(WatchFight.create(ALCHEMIST_WATCH_THREAT_DISTANCE)),
                        withoutMemory(ModMemoryTypes.SQUAD_TARGET.get(), SwitchAttackTargetIfCloser.create(ModMemoryTypes.NEAREST_VISIBLE_HOSTILES.get())),
                        MoveToSquadPosition.create(SPEED_MULTIPLIER_WHEN_CHASING_TARGET, COMBAT_POSITION_TOLERANCE),
                        LureFromWater.create(SPEED_MULTIPLIER_WHEN_LURING, LURE_DISTANCE),
                        ifMelee(DistanceMeleeAttack.create(MELEE_ATTACK_COOLDOWN, TOO_CLOSE_ATTACK_DISTANCE)),
                        ifMelee(unlessLuring(withoutMemory(ModMemoryTypes.SQUAD_POSITION.get(), SetWalkTargetFromAttackTargetIfTargetOutOfReach.create(SPEED_MULTIPLIER_WHEN_CHASING_TARGET)))),
                        new PreciseCrossbowAttack(),
                        ifRanged(unlessLuring(withoutMemory(ModMemoryTypes.SQUAD_POSITION.get(), MaintainDistanceFromTarget.create(SPEED_MULTIPLIER_WHEN_DISTANCING_RANGED, MIN_RANGE_ATTACK_DISTANCE, MAX_RANGE_ATTACK_DISTANCE)))),
                        ifAlchemist(unlessLuring(withoutMemory(ModMemoryTypes.SQUAD_POSITION.get(), MaintainDistanceFromTarget.create(SPEED_MULTIPLIER_WHEN_DISTANCING_RANGED, MIN_SUPPORT_DISTANCE, MAX_SUPPORT_DISTANCE))))
                ),
                MemoryModuleType.ATTACK_TARGET
        );
    }

    private static ActivityData<Hunter> initRetreatActivity() {
        return ActivityData.create(
                Activity.AVOID,
                15,
                ImmutableList.of(
                        MoveToWithdrawTarget.create(),
                        PreciseCrossbowAttack.whileRetreating()
                ),
                ModMemoryTypes.SQUAD_WITHDRAW.get()
        );
    }

    private static ActivityData<Hunter> initEvadeActivity() {
        return ActivityData.create(
                ModActivities.HUNTER_EVADE.get(),
                20,
                ImmutableList.of(
                        SetWalkTargetAwayFrom.entity(ModMemoryTypes.DANGER.get(), SPEED_MULTIPLIER_WHEN_EVADING, EVADE_DISTANCE, true)
                ),
                ModMemoryTypes.DANGER.get()
        );
    }

    public static void updateActivity(Hunter hunter) {
        Brain<Hunter> brain = hunter.getBrain();
        Activity previousActivity = brain.getActiveNonCoreActivity().orElse(null);

        brain.setActiveActivityToFirstValid(ImmutableList.of(
                ModActivities.HUNTER_EVADE.get(),
                Activity.AVOID,
                Activity.FIGHT,
                ModActivities.HUNTER_BREW.get(),
                ModActivities.HUNTER_FISH.get(),
                Activity.IDLE
        ));

        Activity newActivity = brain.getActiveNonCoreActivity().orElse(null);
        if (previousActivity != Activity.FIGHT && newActivity == Activity.FIGHT) {
            stopWalking(hunter);
            brain.eraseMemory(ModMemoryTypes.CURE_TARGET.get());
        }
    }

    public static boolean isEnemy(LivingEntity target, LivingEntity hunter) {
        if (target instanceof Player player && !Helper.isVampire(player)) {
            return hunter instanceof Hunter self && !player.isSpectator() && self.getHostility().isHostile(player, self.level().getGameTime())
                    && HunterThreats.canEngage(self, player) && hunter.canAttack(player);
        }
        if (!(target instanceof Monster || Helper.isVampire(target))) return false;
        if (HunterThreats.isAvoided(target)) return false;
        if (hunter instanceof Hunter self && HunterLantern.ignores(self, target)) return false;
        if (HunterThreats.requiresProvocation(target) && !HunterThreats.isProvoked(target)) return false;
        if (hunter instanceof Hunter self && !HunterThreats.canEngage(self, target)) return false;
        return hunter.canAttack(target);
    }

    private static boolean isSafeToEngage(Hunter hunter, LivingEntity target) {
        if (!HunterThreats.canEngage(hunter, target)) return false;
        if (HunterThreats.isExplosive(target) && hunter.distanceTo(target) < HunterThreats.getMinShootDistance(target)) return false;
        return HunterThreats.isWorthEngaging(hunter, target);
    }

    private static Optional<? extends LivingEntity> findNearestValidAttackTarget(ServerLevel level, Hunter hunter) {
        if (hunter.isWithdrawing() || hunter.isSneaking()) return Optional.empty();
        Optional<LivingEntity> squadTarget = hunter.getBrain().getMemory(ModMemoryTypes.SQUAD_TARGET.get());
        if (squadTarget.isPresent() && squadTarget.get().isAlive()) {
            return squadTarget;
        }
        if (hunter.isWounded()) return findSelfDefenseTarget(level, hunter);

        Optional<LivingEntity> angryTarget = BehaviorUtils.getLivingEntityFromUUIDMemory(hunter, MemoryModuleType.ANGRY_AT);
        if (angryTarget.isPresent() && isAttackable(level, hunter, angryTarget.get(), false) && isSafeToEngage(hunter, angryTarget.get())) {
            return angryTarget;
        }

        return findClosestInMemory(hunter, ModMemoryTypes.NEAREST_VISIBLE_HOSTILES.get(), target -> isAttackable(level, hunter, target, true) && isSafeToEngage(hunter, target));
    }

    private static Optional<? extends LivingEntity> findSelfDefenseTarget(ServerLevel level, Hunter hunter) {
        LivingEntity attacker = hunter.getLastHurtByMob();
        if (attacker != null && attacker.isAlive() && !(attacker instanceof Hunter)
                && hunter.tickCount - hunter.getLastHurtByMobTimestamp() <= SELF_DEFENSE_MEMORY
                && hunter.distanceTo(attacker) <= SELF_DEFENSE_RANGE
                && isAttackable(level, hunter, attacker, false) && HunterThreats.canEngage(hunter, attacker)) {
            return Optional.of(attacker);
        }
        return findClosestInMemory(hunter, ModMemoryTypes.NEAREST_VISIBLE_HOSTILES.get(), target -> hunter.distanceTo(target) <= SELF_DEFENSE_RANGE
                && HunterThreats.isPursuer(hunter, target) && isAttackable(level, hunter, target, true) && isSafeToEngage(hunter, target));
    }

    public static @Nullable LivingEntity findImmediateDanger(ServerLevel level, Hunter hunter) {
        List<LivingEntity> candidates = new ArrayList<>();
        getAngerTarget(hunter).ifPresent(candidates::add);
        LivingEntity attacker = hunter.getLastHurtByMob();
        if (attacker != null && hunter.tickCount - hunter.getLastHurtByMobTimestamp() <= SELF_DEFENSE_MEMORY) candidates.add(attacker);
        hunter.getBrain().getMemory(ModMemoryTypes.NEAREST_VISIBLE_HOSTILES.get()).ifPresent(candidates::addAll);
        hunter.getBrain().getMemory(MemoryModuleType.NEAREST_PLAYERS).ifPresent(candidates::addAll);
        LivingEntity best = null;
        double bestDistance = Double.MAX_VALUE;
        for (LivingEntity candidate : candidates) {
            if (!candidate.isAlive() || HunterThreats.isExplosive(candidate) || !HunterThreats.isImmediateDanger(hunter, candidate)) continue;
            if (!HunterThreats.canEngage(hunter, candidate) || !isAttackable(level, hunter, candidate, false)) continue;
            double distance = hunter.distanceToSqr(candidate);
            if (distance < bestDistance) {
                bestDistance = distance;
                best = candidate;
            }
        }
        return best;
    }

    private static boolean isAttackable(ServerLevel level, Hunter hunter, LivingEntity target, boolean checkSight) {
        TargetingConditions conditions = TargetingConditions.forCombat().range(hunter.getAttributeValue(Attributes.FOLLOW_RANGE));
        if (!checkSight) conditions.ignoreLineOfSight();
        if (hunter.getBrain().isMemoryValue(MemoryModuleType.ATTACK_TARGET, target)) conditions.ignoreInvisibilityTesting();
        return conditions.test(level, hunter, target);
    }

    public static Optional<LivingEntity> findClosestInMemory(Hunter hunter, MemoryModuleType<List<LivingEntity>> memory, Predicate<LivingEntity> predicate) {
        Optional<List<LivingEntity>> listOpt = hunter.getBrain().getMemory(memory);
        if (listOpt.isPresent()) {
            for (LivingEntity target : listOpt.get()) {
                if (predicate.test(target)) return Optional.of(target);
            }
        }

        return Optional.empty();
    }

    public static void wasHurtBy(ServerLevel level, Hunter hunter, LivingEntity entity) {
        if (entity instanceof Hunter) return;

        if (entity instanceof Player player && isProvocation(hunter, player)) {
            provoked(level, hunter, player);
            return;
        }
        maybeRetaliate(level, hunter, entity);
    }

    private static boolean isProvocation(Hunter hunter, Player player) {
        return hunter.getTarget() != player && getAngerTarget(hunter).filter(target -> target == player).isEmpty();
    }

    private static void provoked(ServerLevel level, Hunter hunter, Player player) {
        boolean comrade = Helper.isHunter(player);
        hunter.playExpression(comrade ? HunterExpressions.SURPRISED : HunterExpressions.SHOCKED);
        if (!hunter.isRetreating() && !hunter.isWounded()) setAngerTarget(level, hunter, player);
        long now = level.getGameTime();
        int minDelay = comrade ? MIN_COMRADE_PROVOCATION_DELAY : MIN_PROVOCATION_DELAY;
        int maxDelay = comrade ? MAX_COMRADE_PROVOCATION_DELAY : MAX_PROVOCATION_DELAY;
        HunterSquad squad = hunter.getSquad();
        if (squad != null) squad.holdBack(player, now + maxDelay);
        hunter.getBrain().getMemory(ModMemoryTypes.NEAREST_VISIBLE_HUNTERS.get()).orElse(ImmutableList.of()).forEach(ally -> {
            if (!(ally instanceof Hunter allyHunter) || allyHunter == hunter) return;
            HunterSquad allySquad = allyHunter.getSquad();
            if (allySquad != null && allySquad != squad) allySquad.holdBack(player, now + maxDelay);
            allyHunter.getGaze().notify(GazeInterest.of(GazeKind.EVENT, hunter), true);
            allyHunter.playExpression(comrade ? HunterExpressions.FLUTTER : HunterExpressions.SURPRISED);
            if (!player.getAbilities().invulnerable) allyHunter.queueAnger(player, now + Mth.nextInt(allyHunter.getRandom(), minDelay, maxDelay));
        });
    }

    public static void joinFight(ServerLevel level, Hunter hunter, LivingEntity target) {
        if (!target.isAlive() || hunter.isRetreating() || hunter.isWounded()) return;
        setAngerTargetIfCloserThanCurrent(level, hunter, target);
    }

    public static void maybeRetaliate(ServerLevel level, Hunter hunter, LivingEntity entity) {
        if (!hunter.isRetreating() && !hunter.isWounded()) {
            if (isAttackable(level, hunter, entity, false)) {
                if (!BehaviorUtils.isOtherTargetMuchFurtherAwayThanCurrentAttackTarget(hunter, entity, 4.0)) {
                    setAngerTarget(level, hunter, entity);
                    broadcastAngerTarget(level, hunter, entity);
                }
            }
        }
    }

    public static void setAngerTarget(ServerLevel level, Hunter hunter, LivingEntity angerTarget) {
        if (!hunter.isSneaking() && isAttackable(level, hunter, angerTarget, false)) {
            Brain<Hunter> brain = hunter.getBrain();
            brain.eraseMemory(MemoryModuleType.CANT_REACH_WALK_TARGET_SINCE);
            brain.setMemoryWithExpiry(MemoryModuleType.ANGRY_AT, angerTarget.getUUID(), 2000L);
        }
    }

    public static void broadcastAngerTarget(ServerLevel level, Hunter hunter, LivingEntity angerTarget) {
        hunter.getBrain().getMemory(ModMemoryTypes.NEAREST_VISIBLE_HUNTERS.get()).orElse(ImmutableList.of()).forEach(ally -> {
            if (ally instanceof Hunter allyHunter) {
                setAngerTargetIfCloserThanCurrent(level, allyHunter, angerTarget);
            }
        });
    }

    public static void setAngerTargetIfCloserThanCurrent(ServerLevel level, Hunter hunter, LivingEntity angerTarget) {
        Optional<LivingEntity> currentAngerTarget = getAngerTarget(hunter);
        LivingEntity entity = BehaviorUtils.getNearestTarget(hunter, currentAngerTarget, angerTarget);
        if (currentAngerTarget.isEmpty() || currentAngerTarget.get() != entity) {
            setAngerTarget(level, hunter, entity);
        }
    }

    public static Optional<LivingEntity> getAngerTarget(LivingEntity entity) {
        return BehaviorUtils.getLivingEntityFromUUIDMemory(entity, MemoryModuleType.ANGRY_AT);
    }

    private static void stopWalking(Hunter hunter) {
        hunter.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
        hunter.getNavigation().stop();
    }

    public static <E extends LivingEntity> OneShot<E> withoutMemory(MemoryModuleType<?> memory, BehaviorControl<? super E> trigger) {
        return BehaviorBuilder.triggerIf(entity -> !entity.getBrain().hasMemoryValue(memory), (OneShot<? super E>) trigger);
    }

    public static OneShot<Hunter> unlessLuring(OneShot<Hunter> trigger) {
        return BehaviorBuilder.triggerIf(hunter -> hunter.getBrain().getMemory(MemoryModuleType.ATTACK_TARGET).map(target -> !HunterThreats.shouldLure(hunter, target)).orElse(true), trigger);
    }

    public static OneShot<Hunter> ifMelee(OneShot<Hunter> trigger) {
        return BehaviorBuilder.triggerIf(Hunter::isMeleeClass, trigger);
    }

    public static OneShot<Hunter> ifRanged(OneShot<Hunter> trigger) {
        return BehaviorBuilder.triggerIf(Hunter::isRangedClass, trigger);
    }

    public static OneShot<Hunter> unlessSneaking(OneShot<Hunter> trigger) {
        return BehaviorBuilder.triggerIf(hunter -> !hunter.isSneaking(), trigger);
    }

    public static OneShot<Hunter> ifAlchemist(OneShot<Hunter> trigger) {
        return BehaviorBuilder.triggerIf(Hunter::isAlchemistClass, trigger);
    }

    @SuppressWarnings("unchecked")
    public static <E extends LivingEntity> OneShot<E> ifAlchemist(BehaviorControl<? extends E> trigger) {
        return BehaviorBuilder.triggerIf(entity -> entity instanceof Hunter hunter && hunter.isAlchemistClass(), (OneShot<E>) trigger);
    }

    @SuppressWarnings("unchecked")
    public static <E extends LivingEntity> OneShot<E> ifMelee(BehaviorControl<? extends E> trigger) {
        return BehaviorBuilder.triggerIf(entity -> entity instanceof Hunter hunter && hunter.isMeleeClass(), (OneShot<E>) trigger);
    }

    @SuppressWarnings("unchecked")
    public static <E extends LivingEntity> OneShot<E> ifRanged(BehaviorControl<? extends E> trigger) {
        return BehaviorBuilder.triggerIf(entity -> entity instanceof Hunter hunter && hunter.isRangedClass(), (OneShot<E>) trigger);
    }
}
