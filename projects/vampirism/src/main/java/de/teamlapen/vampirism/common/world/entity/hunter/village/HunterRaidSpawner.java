package de.teamlapen.vampirism.common.world.entity.hunter.village;

import de.teamlapen.faction.api.event.FactionVillageEvent;
import de.teamlapen.faction.api.factions.IFaction;
import de.teamlapen.faction.common.util.SpawnUtil;
import de.teamlapen.vampirism.api.difficulty.Difficulty;
import de.teamlapen.vampirism.common.core.ModEntities;
import de.teamlapen.vampirism.common.util.DifficultyCalculator;
import de.teamlapen.vampirism.common.tags.ModEntityTags;
import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import de.teamlapen.vampirism.common.world.entity.hunter.HunterClassType;
import de.teamlapen.vampirism.common.world.entity.hunter.HunterPost;
import de.teamlapen.vampirism.common.world.entity.hunter.HunterSpawnOverrides;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.HunterGroupData;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;

public class HunterRaidSpawner {

    private static final int BASIC_WEIGHT = 10;
    private static final int ADVANCED_WEIGHT = 2;
    private static final int MIN_SQUAD = 3;
    private static final int MAX_SQUAD = 5;
    private static final float LORD_SHARE = (float) ADVANCED_WEIGHT / (BASIC_WEIGHT + ADVANCED_WEIGHT);
    private static final int SPAWN_TRIES = 50;
    private static final int DIFFICULTY_RADIUS = 30;
    private static final float LEVEL_SPREAD = 2.0F;
    private static final int FORMATION_RADIUS = 3;
    private static final int FORMATION_TRIES = 8;
    private static final int FORMATION_MAX_STEP = 2;
    private static final double SPEED_BOOST = 1.2D;
    private static final double APPROACH_SLACK = 1.2D;
    private static final int APPROACH_EXTRA_TICKS = 20;
    private static final double WATCH_MARGIN = 48.0D;
    private static final double ARRIVAL_MARGIN = 32.0D;

    public static void spawn(FactionVillageEvent.SpawnCaptureEntityEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        if (event.isGuard()) {
            spawnGuard(event, level);
        } else {
            spawnSquad(event, level);
        }
    }

    private static void spawnGuard(FactionVillageEvent.SpawnCaptureEntityEvent event, ServerLevel level) {
        RandomSource random = level.getRandom();
        AABB village = event.getVillageArea();
        int guards = level.getEntitiesOfClass(LivingEntity.class, village.inflate(ARRIVAL_MARGIN), entity -> entity.isAlive() && entity.typeHolder().is(ModEntityTags.HUNTER_VILLAGE_GUARDS)).size();
        int deficit = event.getTotem().getGuardCapacity() - guards;
        if (deficit <= 0) return;
        int size = Math.min(deficit, MAX_SQUAD);
        BlockPos destination = event.getTotem().position();
        HunterPost post = HunterVillageCapture.villagePost(event.getVillageAreaReduced(), destination);
        List<ServerPlayer> players = players(level);
        boolean watched = players.stream().anyMatch(player -> village.inflate(WATCH_MARGIN).contains(player.position()));

        Hunter leader = create(level, random.nextInt(BASIC_WEIGHT + ADVANCED_WEIGHT) < ADVANCED_WEIGHT);
        if (leader == null) return;
        HunterArrival.Arrival arrival = watched ? HunterArrival.find(level, village, destination, leader, random) : null;
        HunterGroupData group = size > 1 ? HunterGroupData.resolve(null) : null;
        Difficulty difficulty = DifficultyCalculator.findDifficultyForPos(level, destination, DIFFICULTY_RADIUS);
        for (int i = 0; i < size; i++) {
            Hunter hunter = i == 0 ? leader : create(level, false);
            if (hunter == null) continue;
            if (arrival != null) {
                placeInFormation(level, hunter, arrival.feet(), destination, i == 0, random);
            } else if (!SpawnUtil.placeInBox(level, event.getVillageAreaReduced(), hunter, SPAWN_TRIES, players, EntitySpawnReason.EVENT)) {
                hunter.discard();
                continue;
            }
            hunter.assignPost(post.center(), post.radius());
            finish(event, level, hunter, group, Optional.empty(), difficulty);
        }
    }

    private static void spawnSquad(FactionVillageEvent.SpawnCaptureEntityEvent event, ServerLevel level) {
        RandomSource random = level.getRandom();
        int size = MIN_SQUAD + random.nextInt(MAX_SQUAD - MIN_SQUAD + 1);
        boolean lord = random.nextFloat() < size * LORD_SHARE;
        Hunter leader = create(level, lord);
        if (leader == null) return;

        AABB village = event.getVillageArea();
        BlockPos destination = event.getTotem().position();
        HunterArrival.Arrival arrival = HunterArrival.find(level, village, destination, leader, random);
        int villageRadius = (int) Math.ceil(Math.max(village.getXsize(), village.getZsize()) / 2.0D);
        Difficulty difficulty = DifficultyCalculator.findDifficultyForPos(level, destination, villageRadius + DIFFICULTY_RADIUS);
        HunterGroupData group = HunterGroupData.resolve(null);
        int meleeIndex = lord ? 1 : 0;
        List<ServerPlayer> players = players(level);
        boolean attacking = !IFaction.is(event.getFaction(), event.getControllingFaction());

        for (int i = 0; i < size; i++) {
            Hunter hunter = i == 0 ? leader : create(level, false);
            if (hunter == null) continue;
            if (arrival != null) {
                placeInFormation(level, hunter, arrival.feet(), destination, i == 0, random);
            } else if (!SpawnUtil.placeInBox(level, event.getVillageAreaReduced(), hunter, SPAWN_TRIES, players, EntitySpawnReason.EVENT)) {
                hunter.discard();
                continue;
            }
            finish(event, level, hunter, group, i == meleeIndex ? Optional.of(HunterClassType.MELEE) : Optional.empty(), difficulty);
            if (arrival != null) cloak(hunter, arrival.approachLength(), attacking);
        }
    }

    private static void cloak(Hunter hunter, double approachLength, boolean invisible) {
        double velocity = hunter.calculateWalkVelocity() * SPEED_BOOST;
        if (velocity <= 0.0D) return;
        int duration = Mth.ceil(approachLength * APPROACH_SLACK / velocity) + APPROACH_EXTRA_TICKS;
        hunter.addEffect(new MobEffectInstance(MobEffects.SPEED, duration, 0, false, false));
        if (invisible) hunter.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, duration, 0, false, false));
    }

    private static void placeInFormation(ServerLevel level, Hunter hunter, BlockPos arrival, BlockPos destination, boolean leader, RandomSource random) {
        BlockPos spot = arrival;
        if (!leader) {
            for (int i = 0; i < FORMATION_TRIES; i++) {
                BlockPos column = arrival.offset(random.nextInt(FORMATION_RADIUS * 2 + 1) - FORMATION_RADIUS, 0, random.nextInt(FORMATION_RADIUS * 2 + 1) - FORMATION_RADIUS);
                BlockPos feet = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
                if (Math.abs(feet.getY() - arrival.getY()) <= FORMATION_MAX_STEP && HunterArrival.isStandable(level, feet)) {
                    spot = feet;
                    break;
                }
            }
        }
        float yaw = (float) (Mth.atan2(destination.getZ() - spot.getZ(), destination.getX() - spot.getX()) * Mth.RAD_TO_DEG) - 90.0F;
        hunter.snapTo(spot.getX() + 0.5D, spot.getY(), spot.getZ() + 0.5D, yaw, 0.0F);
        hunter.setYHeadRot(yaw);
        hunter.setYBodyRot(yaw);
    }

    private static void finish(FactionVillageEvent.SpawnCaptureEntityEvent event, ServerLevel level, Hunter hunter, @Nullable HunterGroupData group, Optional<HunterClassType> hunterClass, Difficulty difficulty) {
        int factionLevel = hunter.getType() == ModEntities.ADVANCED_HUNTER_NEW.get() ? rollLordLevel(difficulty, level.getRandom()) : rollLevel(difficulty, level.getRandom());
        HunterSpawnOverrides overrides = new HunterSpawnOverrides(hunterClass, OptionalInt.of(factionLevel), Optional.empty(), Optional.empty(), Optional.empty());
        hunter.finalizeSpawn(level, level.getCurrentDifficultyAt(hunter.blockPosition()), EntitySpawnReason.EVENT, group, overrides);
        level.addFreshEntityWithPassengers(hunter);
        event.addArrival(hunter);
    }

    private static @Nullable Hunter create(ServerLevel level, boolean lord) {
        EntityType<? extends Hunter> type = lord ? ModEntities.ADVANCED_HUNTER_NEW.get() : ModEntities.NEW_HUNTER.get();
        return type.create(level, EntitySpawnReason.EVENT);
    }

    private static List<ServerPlayer> players(ServerLevel level) {
        return level.players().stream().filter(player -> !player.isSpectator()).toList();
    }

    private static int rollLevel(Difficulty difficulty, RandomSource random) {
        float progress = pickPercent(difficulty, random) / 100.0F;
        float level = Hunter.MIN_LEVEL + (Hunter.MAX_LEVEL - Hunter.MIN_LEVEL) * progress + spread(random);
        return Mth.clamp(Math.round(level), Hunter.MIN_LEVEL, Hunter.MAX_LEVEL);
    }

    private static int rollLordLevel(Difficulty difficulty, RandomSource random) {
        float progress = pickPercent(difficulty, random) / 100.0F;
        int lordLevel = Mth.clamp(Math.round(1 + (Hunter.MAX_LORD_LEVEL - 1) * progress + spread(random) / 2.0F), 1, Hunter.MAX_LORD_LEVEL);
        return Hunter.MAX_LEVEL + lordLevel;
    }

    private static int pickPercent(Difficulty difficulty, RandomSource random) {
        return switch (random.nextInt(4)) {
            case 0 -> difficulty.minPercLevel();
            case 1 -> difficulty.maxPercLevel();
            default -> difficulty.avgPercLevel();
        };
    }

    private static float spread(RandomSource random) {
        return (random.nextFloat() + random.nextFloat() - 1.0F) * LEVEL_SPREAD;
    }
}
