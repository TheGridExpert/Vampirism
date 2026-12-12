package de.teamlapen.vampirism.common.world.entity.ai.behaviour;

import com.google.common.collect.ImmutableMap;
import de.teamlapen.vampirism.common.core.ModAttributes;
import de.teamlapen.vampirism.common.core.ModItems;
import de.teamlapen.vampirism.common.core.ModMemoryTypes;
import de.teamlapen.vampirism.common.world.entity.ThrowableItemEntity;
import de.teamlapen.vampirism.common.world.entity.hunter.AlchemistPotion;
import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import de.teamlapen.vampirism.common.world.entity.hunter.brain.HunterComrades;
import de.teamlapen.vampirism.common.world.entity.hunter.brain.HunterThreats;
import de.teamlapen.vampirism.common.world.entity.hunter.trace.HunterTrace;
import de.teamlapen.vampirism.common.world.entity.hunter.trace.TraceHistory;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.RandomSource;
import net.minecraft.util.Unit;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.behavior.Behavior;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.entity.ai.memory.NearestVisibleLivingEntities;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;

public class UsePotions extends Behavior<Hunter> {

    private static final int COOLDOWN = 60;
    private static final int MAX_DRINK_TICKS = 50;
    private static final double THROW_RANGE = 14.0D;
    private static final double SPLASH_RADIUS = AlchemistPotion.SPLASH_RANGE;
    private static final float HEAL_HEALTH_FRACTION = 0.75F;
    private static final float THROW_SPEED = 0.9F;
    private static final float[] HELP_THROW_SPEEDS = {THROW_SPEED, 1.15F, 1.4F};
    private static final double HELP_THROW_RANGE = 32.0D;
    private static final double THROW_INACCURACY = 0.75D;
    private static final int MIN_CURE_DURATION = 100;

    private static final int AIM_TICKS = 12;
    private static final int FAILED_AIM_COOLDOWN = 10;
    private static final int IDLE_RECHECK = 8;

    private @Nullable Plan plan;
    private @Nullable Plan aiming;
    private long releaseAt;
    private boolean drinking;

    public UsePotions() {
        super(ImmutableMap.of(
                ModMemoryTypes.POTION_COOLDOWN.get(), MemoryStatus.VALUE_ABSENT,
                MemoryModuleType.NEAREST_VISIBLE_LIVING_ENTITIES, MemoryStatus.REGISTERED,
                ModMemoryTypes.NEAREST_VISIBLE_HOSTILES.get(), MemoryStatus.REGISTERED,
                MemoryModuleType.ATTACK_TARGET, MemoryStatus.REGISTERED,
                MemoryModuleType.LOOK_TARGET, MemoryStatus.REGISTERED
        ), MAX_DRINK_TICKS);
    }

    @Override
    protected boolean checkExtraStartConditions(ServerLevel level, Hunter hunter) {
        if (!hunter.isAlchemistClass() || !hunter.hasPotions() || !hunter.getMainHandItem().isEmpty() || hunter.isUsingItem()) return false;
        this.plan = choosePlan(hunter);
        if (this.plan == null) {
            hunter.getBrain().setMemoryWithExpiry(ModMemoryTypes.POTION_COOLDOWN.get(), Unit.INSTANCE, IDLE_RECHECK);
            return false;
        }
        return true;
    }

    @Override
    protected void start(ServerLevel level, Hunter hunter, long gameTime) {
        Plan plan = this.plan;
        this.plan = null;
        if (plan == null) return;

        if (plan.target() == null) {
            hunter.getBrain().setMemoryWithExpiry(ModMemoryTypes.POTION_COOLDOWN.get(), Unit.INSTANCE, COOLDOWN);
            if (plan.is(Potions.SLOW_FALLING)) note(hunter, "drinks slow falling to get down");
            if (plan.isMilk()) note(hunter, "drinks milk");
            this.drinking = hunter.drinkPotion(plan.drinkItem());
            if (this.drinking) hunter.consumePotion();
            return;
        }

        if (!hunter.holdPotion(plan.throwItem())) return;
        this.aiming = plan;
        this.releaseAt = gameTime + AIM_TICKS;
        watch(hunter, plan.target());
    }

    @Override
    protected boolean canStillUse(ServerLevel level, Hunter hunter, long gameTime) {
        if (this.drinking) return hunter.isUsingItem();
        return this.aiming != null && this.aiming.target() != null && this.aiming.target().isAlive() && hunter.isHoldingPotion();
    }

    @Override
    protected void tick(ServerLevel level, Hunter hunter, long gameTime) {
        Plan plan = this.aiming;
        if (plan == null || plan.target() == null) return;

        LivingEntity target = plan.target();
        watch(hunter, target);
        if (gameTime < this.releaseAt) return;

        this.aiming = null;
        boolean missedDiver = plan.is(Potions.WATER_BREATHING) && target.isUnderWater();
        boolean inRange = plan.speed() > THROW_SPEED || isInThrowRange(hunter, target);
        PotionAim.Throw aim = !missedDiver && inRange && hunter.hasLineOfSight(target) ? PotionAim.aim(level, PotionAim.origin(hunter), target, plan.speed()) : null;
        if (aim != null && aim.clear()) {
            hunter.getBrain().setMemoryWithExpiry(ModMemoryTypes.POTION_COOLDOWN.get(), Unit.INSTANCE, COOLDOWN);
            throwPotion(level, hunter, plan, aim);
            if (plan.is(Potions.SLOW_FALLING)) note(hunter, String.format(Locale.ROOT, "threw slow falling at %s, %.1f blocks away, speed %.2f, flight %.0ft", target.getName().getString(), hunter.distanceTo(target), plan.speed(), aim.ticks()));
        } else {
            hunter.getBrain().setMemoryWithExpiry(ModMemoryTypes.POTION_COOLDOWN.get(), Unit.INSTANCE, FAILED_AIM_COOLDOWN);
        }
    }

    @Override
    protected void stop(ServerLevel level, Hunter hunter, long gameTime) {
        if (this.drinking || this.aiming != null || hunter.isHoldingPotion()) hunter.putAwayPotion();
        this.drinking = false;
        this.aiming = null;
    }

    private static void watch(Hunter hunter, LivingEntity target) {
        Vec3 aim = target.getEyePosition();
        hunter.getLookControl().setLookAt(aim.x, aim.y, aim.z);
    }

    private static @Nullable Plan choosePlan(Hunter hunter) {
        if (wantsMilk(hunter)) return Plan.milk(null);
        if (needsHealing(hunter)) return new Plan(Potions.REGENERATION, null, AlchemistPotion.Audience.ALLIES, THROW_SPEED);
        if (hunter.getDescent().wantsSlowFall() && canReceive(hunter, MobEffects.SLOW_FALLING)) return new Plan(Potions.SLOW_FALLING, null, AlchemistPotion.Audience.ALLIES, THROW_SPEED);

        List<LivingEntity> hurt = findVisible(hunter, entity -> HunterComrades.isComrade(hunter, entity) && needsHealing(entity));
        List<LivingEntity> wounded = hurt.stream().filter(entity -> entity instanceof Hunter comrade && comrade.isWounded()).toList();
        LivingEntity ally = pickSplashTarget(hunter, wounded.isEmpty() ? hurt : wounded);
        if (ally != null) return new Plan(Potions.REGENERATION, ally, AlchemistPotion.Audience.ALLIES, THROW_SPEED);

        Hunter stranded = hunter.getDescent().getHelpRequest();
        if (stranded != null && canReceive(stranded, MobEffects.SLOW_FALLING)) {
            float speed = findHelpThrowSpeed(hunter, stranded);
            if (speed > 0.0F) return new Plan(Potions.SLOW_FALLING, stranded, AlchemistPotion.Audience.ALLIES, speed);
        }

        LivingEntity sick = pickSplashTarget(hunter, findVisible(hunter, entity -> HunterComrades.isComrade(hunter, entity) && wantsMilk(entity)));
        if (sick != null) return Plan.milk(sick);

        LivingEntity diver = pickSplashTarget(hunter, findVisible(hunter, entity -> HunterComrades.isComrade(hunter, entity) && needsWaterBreathing(entity)));
        if (diver != null) return new Plan(Potions.WATER_BREATHING, diver, AlchemistPotion.Audience.ALLIES, THROW_SPEED);

        if (!hunter.getBrain().hasMemoryValue(MemoryModuleType.ATTACK_TARGET)) return null;
        LivingEntity foe = pickSplashTarget(hunter, findFoes(hunter));
        if (foe != null) return new Plan(Potions.POISON, foe, AlchemistPotion.Audience.ENEMIES, THROW_SPEED);
        return null;
    }

    private static boolean wantsMilk(LivingEntity entity) {
        if (!entity.isAlive()) return false;
        int harmful = 0;
        int beneficial = 0;
        for (MobEffectInstance instance : entity.getActiveEffects()) {
            if (!instance.isInfiniteDuration() && instance.getDuration() < MIN_CURE_DURATION) continue;
            switch (instance.getEffect().value().getCategory()) {
                case HARMFUL -> harmful++;
                case BENEFICIAL -> beneficial++;
                default -> {
                }
            }
        }
        return harmful > beneficial;
    }

    public static float findHelpThrowSpeed(Hunter hunter, LivingEntity target) {
        if (hunter.distanceTo(target) > HELP_THROW_RANGE || !hunter.hasLineOfSight(target)) return 0.0F;
        Vec3 origin = PotionAim.origin(hunter);
        for (float speed : HELP_THROW_SPEEDS) {
            PotionAim.Throw aim = PotionAim.aim(hunter.level(), origin, target, speed);
            if (aim != null && aim.clear()) return speed;
        }
        return 0.0F;
    }

    private static void note(Hunter hunter, String text) {
        if (TraceHistory.isEnabled()) hunter.getTraceHistory().add(hunter.level().getGameTime(), "potions: " + text);
        HunterTrace trace = HunterTrace.of(hunter);
        if (trace != null) trace.note("POTION", text);
    }

    private static List<LivingEntity> findFoes(Hunter hunter) {
        Brain<Hunter> brain = hunter.getBrain();
        List<LivingEntity> foes = new ArrayList<>();
        brain.getMemory(MemoryModuleType.ATTACK_TARGET).filter(target -> isPoisonable(hunter, target)).ifPresent(foes::add);
        for (LivingEntity hostile : brain.getMemory(ModMemoryTypes.NEAREST_VISIBLE_HOSTILES.get()).orElse(List.of())) {
            if (!foes.contains(hostile) && isPoisonable(hunter, hostile)) foes.add(hostile);
        }
        return foes;
    }

    private static boolean isPoisonable(Hunter hunter, LivingEntity target) {
        return isInThrowRange(hunter, target) && HunterComrades.isFoe(hunter, target) && canReceive(target, MobEffects.POISON);
    }

    private static List<LivingEntity> findVisible(Hunter hunter, Predicate<LivingEntity> filter) {
        List<LivingEntity> result = new ArrayList<>();
        NearestVisibleLivingEntities visible = hunter.getBrain().getMemory(MemoryModuleType.NEAREST_VISIBLE_LIVING_ENTITIES).orElse(NearestVisibleLivingEntities.empty());
        for (LivingEntity entity : visible.findAll(entity -> isInThrowRange(hunter, entity) && filter.test(entity))) {
            result.add(entity);
        }
        return result;
    }

    private static @Nullable LivingEntity pickSplashTarget(Hunter hunter, List<LivingEntity> candidates) {
        Comparator<LivingEntity> byCoverage = Comparator.comparingLong(candidate -> countWithinSplash(candidate, candidates));
        Comparator<LivingEntity> byCloseness = Comparator.comparingDouble(candidate -> -hunter.distanceToSqr(candidate));
        return candidates.stream().max(byCoverage.thenComparing(byCloseness)).orElse(null);
    }

    private static long countWithinSplash(LivingEntity center, List<LivingEntity> candidates) {
        return candidates.stream().filter(other -> other.distanceToSqr(center) <= SPLASH_RADIUS * SPLASH_RADIUS).count();
    }

    private static boolean needsHealing(LivingEntity entity) {
        return entity.isAlive() && entity.getHealth() < entity.getMaxHealth() * HEAL_HEALTH_FRACTION && canReceive(entity, MobEffects.REGENERATION);
    }

    private static boolean needsWaterBreathing(LivingEntity entity) {
        if (!(entity instanceof Hunter diver) || diver.isUnderWater() || !canReceive(diver, MobEffects.WATER_BREATHING)) return false;
        return diver.getBrain().getMemory(MemoryModuleType.ATTACK_TARGET).filter(target -> HunterThreats.needsDeepDive(diver, target)).isPresent();
    }

    private static boolean canReceive(LivingEntity entity, Holder<MobEffect> effect) {
        return !entity.hasEffect(effect) && entity.canBeAffected(new MobEffectInstance(effect));
    }

    private static boolean isInThrowRange(Hunter hunter, LivingEntity entity) {
        return entity != hunter && hunter.distanceToSqr(entity) <= THROW_RANGE * THROW_RANGE;
    }

    private static void throwPotion(ServerLevel level, Hunter hunter, Plan plan, PotionAim.Throw aim) {
        ItemStack stack = plan.throwItem();
        hunter.consumePotion();
        hunter.swing(InteractionHand.MAIN_HAND);
        hunter.putAwayPotion();

        Projectile projectile = plan.isMilk() ? new ThrowableItemEntity(level, hunter, stack) : new AlchemistPotion(level, hunter, stack, plan.audience());
        Vec3 direction = aim.direction();
        float inaccuracy = (float) (THROW_INACCURACY / Math.max(0.1D, hunter.getAttributeValue(ModAttributes.ACCURACY)));
        projectile.shoot(direction.x, direction.y, direction.z, plan.speed(), inaccuracy);
        level.addFreshEntity(projectile);

        RandomSource random = hunter.getRandom();
        hunter.playSound(SoundEvents.SPLASH_POTION_THROW, 0.5F, 0.4F / (random.nextFloat() * 0.4F + 0.8F));
    }

    private static ItemStack createPotion(Item item, Holder<Potion> potion) {
        return PotionContents.createItemStack(item, potion);
    }

    private record Plan(@Nullable Holder<Potion> potion, @Nullable LivingEntity target, AlchemistPotion.Audience audience, float speed) {

        static Plan milk(@Nullable LivingEntity target) {
            return new Plan(null, target, AlchemistPotion.Audience.ALLIES, THROW_SPEED);
        }

        boolean isMilk() {
            return this.potion == null;
        }

        boolean is(Holder<Potion> other) {
            return this.potion != null && this.potion.is(other);
        }

        ItemStack drinkItem() {
            return this.potion != null ? createPotion(Items.POTION, this.potion) : new ItemStack(Items.MILK_BUCKET);
        }

        ItemStack throwItem() {
            return this.potion != null ? createPotion(Items.SPLASH_POTION, this.potion) : new ItemStack(ModItems.SPLASH_MILK_BOTTLE.get());
        }
    }
}
