package de.teamlapen.vampirism.common.world.entity.villager;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import de.teamlapen.faction.api.factions.IFaction;
import de.teamlapen.faction.api.world.ITotem;
import de.teamlapen.faction.common.core.FactionAttachments;
import de.teamlapen.vampirism.common.core.ModAttachments;
import de.teamlapen.vampirism.common.core.ModFactions;
import de.teamlapen.vampirism.common.core.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.Optional;

public class VillagerMilitia {

    public static final MapCodec<VillagerMilitia> CODEC = Codec.FLOAT.fieldOf("courage").xmap(VillagerMilitia::new, militia -> militia.courage);

    private static final float HUNTER_SHARE = 0.45F;
    private static final float VAMPIRE_SHARE = 0.1F;
    private static final float RETREAT_HEALTH = 0.35F;
    private static final float RECOVERED_HEALTH = 0.7F;
    private static final int ARMED_TICKS = 60;
    private static final int GEAR_TIMEOUT = 300;
    private static final int HAY_RADIUS = 24;
    private static final int HAY_HEIGHT = 4;
    private static final int POI_RADIUS = 32;
    private static final double GEAR_REACH = 2.5D;
    private static final int REPATH_INTERVAL = 10;
    private static final int ROAM_REPATH_INTERVAL = 20;
    private static final int ATTACK_COOLDOWN = 20;
    private static final int RECENT_ATTACK_TICKS = 100;
    private static final double KEEP_RADIUS = 24.0D;
    private static final double CHARGE_SPEED = 0.8D;
    private static final double GEAR_SPEED = 0.8D;
    private static final double ROAM_SPEED = 0.6D;

    private float courage;
    private @Nullable Holder<? extends IFaction<?>> side;
    private @Nullable Holder<? extends IFaction<?>> pendingSide;
    private @Nullable BlockPos gearSpot;
    private long gearUntil;
    private @Nullable BlockPos totem;
    private @Nullable AABB area;
    private @Nullable LivingEntity target;
    private long armedUntil;
    private long nextRepath;
    private long nextAttack;
    private boolean shaken;
    private boolean controlling;

    public VillagerMilitia() {
        this(-1.0F);
    }

    private VillagerMilitia(float courage) {
        this.courage = courage;
    }

    public static boolean tryArm(Villager villager, ITotem totem) {
        if (!(villager.level() instanceof ServerLevel level) || villager.isBaby() || !villager.isAlive()) return false;
        Holder<? extends IFaction<?>> capturing = totem.getCapturingFaction();
        Holder<? extends IFaction<?>> controlling = totem.getControllingFaction();
        Holder<? extends IFaction<?>> side;
        float share;
        if (IFaction.is(capturing, ModFactions.VAMPIRE) && (IFaction.is(controlling, ModFactions.HUNTER) || IFaction.isNeutral(controlling))) {
            side = ModFactions.HUNTER;
            share = HUNTER_SHARE;
        } else if (IFaction.is(controlling, ModFactions.VAMPIRE) && IFaction.is(capturing, ModFactions.HUNTER)) {
            side = ModFactions.VAMPIRE;
            share = VAMPIRE_SHARE;
        } else {
            return false;
        }
        Holder<VillagerProfession> profession = villager.getVillagerData().profession();
        if (!profession.is(VillagerProfession.FARMER) && !profession.is(VillagerProfession.NONE)) return false;
        VillagerMilitia militia = villager.getData(ModAttachments.VILLAGER_MILITIA);
        if (militia.courage < 0.0F) militia.courage = villager.getRandom().nextFloat();
        if (militia.courage >= share) return false;
        return militia.arm(level, villager, side, totem);
    }

    public static void tickBrain(ServerLevel level, Villager villager, Runnable brainTick) {
        VillagerMilitia militia = villager.getExistingDataOrNull(ModAttachments.VILLAGER_MILITIA);
        if (militia == null && villager.getMainHandItem().is(ModItems.PITCHFORK)) villager.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        if (militia == null || !militia.tick(level, villager)) brainTick.run();
    }

    public static boolean isDefending(LivingEntity entity, Holder<? extends IFaction<?>> side) {
        if (!(entity instanceof Villager villager)) return false;
        VillagerMilitia militia = villager.getExistingDataOrNull(ModAttachments.VILLAGER_MILITIA);
        return militia != null && IFaction.is(militia.side, side);
    }

    public static @Nullable LivingEntity foeOf(Villager villager) {
        VillagerMilitia militia = villager.getExistingDataOrNull(ModAttachments.VILLAGER_MILITIA);
        if (militia == null || militia.side == null) return null;
        if (militia.target != null && militia.target.isAlive()) return militia.target;
        return recentAttacker(villager);
    }

    public static @Nullable LivingEntity recentAttacker(Villager villager) {
        LivingEntity attacker = villager.getLastHurtByMob();
        return attacker != null && attacker.isAlive() && villager.tickCount - villager.getLastHurtByMobTimestamp() < RECENT_ATTACK_TICKS ? attacker : null;
    }

    private boolean arm(ServerLevel level, Villager villager, Holder<? extends IFaction<?>> side, ITotem totem) {
        float health = villager.getHealth() / villager.getMaxHealth();
        if (this.shaken) {
            if (health < RECOVERED_HEALTH) return false;
            this.shaken = false;
        }
        if (health <= RETREAT_HEALTH) return false;
        long now = level.getGameTime();
        this.totem = totem.position();
        this.area = totem.getVillageArea();
        this.armedUntil = now + ARMED_TICKS;
        if (IFaction.is(this.side, side) || IFaction.is(this.pendingSide, side)) return true;
        if (villager.isSleeping()) villager.stopSleeping();
        villager.getBrain().eraseMemory(MemoryModuleType.HEARD_BELL_TIME);
        villager.getBrain().eraseMemory(MemoryModuleType.HIDING_PLACE);
        this.pendingSide = side;
        this.gearSpot = findGear(level, villager);
        this.gearUntil = now + GEAR_TIMEOUT;
        if (this.gearSpot == null) takePitchfork(level, villager);
        return true;
    }

    private static @Nullable BlockPos findGear(ServerLevel level, Villager villager) {
        BlockPos origin = villager.blockPosition();
        Optional<BlockPos> hay = BlockPos.findClosestMatch(origin, HAY_RADIUS, HAY_HEIGHT, pos -> level.getBlockState(pos).is(Blocks.HAY_BLOCK));
        if (hay.isPresent()) return hay.get().immutable();
        PoiManager poi = level.getPoiManager();
        Optional<BlockPos> composter = poi.findClosest(type -> type.is(PoiTypes.FARMER), origin, POI_RADIUS, PoiManager.Occupancy.ANY);
        if (composter.isPresent()) return composter.get();
        Optional<GlobalPos> home = villager.getBrain().getMemory(MemoryModuleType.HOME);
        if (home.isPresent() && home.get().dimension() == level.dimension() && home.get().pos().closerThan(origin, POI_RADIUS)) return home.get().pos();
        return poi.findClosest(type -> type.is(PoiTypes.HOME), origin, POI_RADIUS, PoiManager.Occupancy.ANY).orElse(null);
    }

    private boolean tick(ServerLevel level, Villager villager) {
        if (this.side == null && this.pendingSide == null) {
            if (villager.getMainHandItem().is(ModItems.PITCHFORK)) villager.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
            return false;
        }
        long now = level.getGameTime();
        if (villager.getHealth() <= villager.getMaxHealth() * RETREAT_HEALTH) {
            disarm(level, villager, true);
            return false;
        }
        if (now > this.armedUntil || this.totem == null || this.area == null) {
            disarm(level, villager, false);
            return false;
        }
        if (!this.controlling) takeControl(level, villager);
        if (this.pendingSide != null) {
            gear(level, villager, now);
            return true;
        }
        MilitiaGroup group = MilitiaGroup.of(level, this.totem, this.side);
        group.join(villager, now);
        group.update(level, this.area, now);
        LivingEntity attacker = recentAttacker(villager);
        if (attacker != null && group.isEnemy(attacker) && attacker.distanceTo(villager) <= KEEP_RADIUS) {
            this.target = attacker;
        } else {
            this.target = group.target();
        }
        if (this.target != null) {
            fight(level, villager, this.target, now);
        } else {
            roam(villager, group, now);
        }
        return true;
    }

    private void gear(ServerLevel level, Villager villager, long now) {
        BlockPos spot = this.gearSpot;
        if (spot == null || now > this.gearUntil) {
            takePitchfork(level, villager);
            return;
        }
        Vec3 center = Vec3.atCenterOf(spot);
        if (villager.getEyePosition().distanceTo(center) <= GEAR_REACH || villager.position().distanceTo(center) <= GEAR_REACH) {
            villager.getNavigation().stop();
            villager.getLookControl().setLookAt(center);
            takePitchfork(level, villager);
            return;
        }
        if (now >= this.nextRepath || villager.getNavigation().isDone()) {
            this.nextRepath = now + ROAM_REPATH_INTERVAL;
            Path path = villager.getNavigation().createPath(spot, 1);
            if (path == null || !path.canReach() && villager.getNavigation().isDone()) {
                takePitchfork(level, villager);
                return;
            }
            villager.getNavigation().moveTo(path, GEAR_SPEED);
        }
    }

    private void takePitchfork(ServerLevel level, Villager villager) {
        this.side = this.pendingSide;
        this.pendingSide = null;
        this.gearSpot = null;
        if (this.side == null) return;
        villager.setData(FactionAttachments.FACTION_OVERRIDE, this.side);
        villager.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(ModItems.PITCHFORK.get()));
        villager.setDropChance(EquipmentSlot.MAINHAND, 0.0F);
        villager.swing(InteractionHand.MAIN_HAND);
        level.playSound(null, villager.getX(), villager.getY(), villager.getZ(), SoundEvents.ARMOR_EQUIP_GENERIC.value(), SoundSource.NEUTRAL, 1.0F, 1.0F);
    }

    private void fight(ServerLevel level, Villager villager, LivingEntity target, long now) {
        villager.getLookControl().setLookAt(target, 30.0F, 30.0F);
        if (villager.isWithinMeleeAttackRange(target) && villager.getSensing().hasLineOfSight(target)) {
            villager.getNavigation().stop();
            if (now >= this.nextAttack) {
                villager.swing(InteractionHand.MAIN_HAND);
                villager.doHurtTarget(level, target);
                this.nextAttack = now + ATTACK_COOLDOWN;
            }
        } else if (now >= this.nextRepath || villager.getNavigation().isDone()) {
            villager.getNavigation().moveTo(target, CHARGE_SPEED);
            this.nextRepath = now + REPATH_INTERVAL;
        }
    }

    private void roam(Villager villager, MilitiaGroup group, long now) {
        Vec3 point = group.rallyPoint(villager);
        if (point == null) {
            villager.getNavigation().stop();
            return;
        }
        if (now >= this.nextRepath || villager.getNavigation().isDone()) {
            villager.getNavigation().moveTo(point.x, point.y, point.z, ROAM_SPEED);
            this.nextRepath = now + ROAM_REPATH_INTERVAL;
        }
    }

    private void takeControl(ServerLevel level, Villager villager) {
        Brain<Villager> brain = villager.getBrain();
        brain.stopAll(level, villager);
        brain.eraseMemory(MemoryModuleType.WALK_TARGET);
        brain.eraseMemory(MemoryModuleType.PATH);
        brain.eraseMemory(MemoryModuleType.LOOK_TARGET);
        villager.getNavigation().stop();
        if (villager.isSleeping()) villager.stopSleeping();
        this.nextRepath = 0L;
        this.controlling = true;
    }

    private void releaseControl(ServerLevel level, Villager villager) {
        villager.getNavigation().stop();
        villager.getBrain().updateActivityFromSchedule(level.environmentAttributes(), level.getGameTime(), villager.position());
        this.controlling = false;
    }

    private void disarm(ServerLevel level, Villager villager, boolean retreat) {
        if (this.controlling) releaseControl(level, villager);
        this.side = null;
        this.pendingSide = null;
        this.gearSpot = null;
        this.target = null;
        villager.removeData(FactionAttachments.FACTION_OVERRIDE);
        if (villager.getMainHandItem().is(ModItems.PITCHFORK)) villager.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        if (retreat) {
            this.shaken = true;
            villager.getBrain().setMemory(MemoryModuleType.HEARD_BELL_TIME, level.getGameTime());
        }
    }
}
