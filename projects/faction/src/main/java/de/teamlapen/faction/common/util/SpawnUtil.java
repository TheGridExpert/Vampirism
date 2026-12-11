package de.teamlapen.faction.common.util;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingConversionEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Supplier;

public class SpawnUtil {

    public static void replaceEntity(LivingEntity old, LivingEntity replacement) {
        Level w = old.level();
        NeoForge.EVENT_BUS.post(new LivingConversionEvent.Post(old, replacement));
        old.remove(Entity.RemovalReason.DISCARDED);
        w.addFreshEntity(replacement);
    }

    public static boolean spawnEntityInWorld(ServerLevel world, AABB box, @Nullable Entity e, int maxTry, List<? extends LivingEntity> avoidedEntities, EntitySpawnReason reason) {
        if (e == null || !placeInBox(world, box, e, maxTry, avoidedEntities, reason)) return false;

        world.addFreshEntity(e);
        onInitialSpawn(world, e, reason);
        return true;
    }

    public static boolean placeInBox(ServerLevel world, AABB box, Entity e, int maxTry, List<? extends LivingEntity> avoidedEntities, EntitySpawnReason reason) {
        if (!world.hasChunksAt((int) box.minX, (int) box.minY, (int) box.minZ, (int) box.maxX, (int) box.maxY, (int) box.maxZ)) {
            return false;
        }
        BlockPos backupPos = null;
        for (int i = 0; i < maxTry; i++) {
            BlockPos c = getRandomPosInBox(world, box);
            if (!world.noCollision(new AABB(c)) || !world.isAreaLoaded(c, 5) || !SpawnPlacements.isSpawnPositionOk(e.getType(), world, c)) continue;
            e.setPos(c.getX(), c.getY() + 0.2, c.getZ());
            if (!SpawnPlacements.checkSpawnRules(e.getType(), world, reason, c, world.getRandom()) || (e instanceof Mob mob && (!mob.checkSpawnRules(world, reason) || !mob.checkSpawnObstruction(e.level())))) continue;
            backupPos = c;
            boolean seen = avoidedEntities.stream().anyMatch(p -> p.distanceToSqr(e) < 500 && p.hasLineOfSight(e));
            if (!seen) return true;
        }
        if (backupPos == null) return false;
        e.setPos(backupPos.getX(), backupPos.getY() + 0.2, backupPos.getZ());
        return true;
    }

    private static void onInitialSpawn(ServerLevel level, Entity e, EntitySpawnReason reason) {
        if (e instanceof Mob mob) {
            mob.finalizeSpawn(level, level.getCurrentDifficultyAt(e.blockPosition()), reason, null);
        }
    }

    @Nullable
    public static Entity spawnEntityInWorld(ServerLevel world, AABB box, EntityType<?> entityType, int maxTry, List<? extends LivingEntity> avoidedEntities, EntitySpawnReason reason) {
        Entity e = entityType.create(world, reason);
        if (spawnEntityInWorld(world, box, e, maxTry, avoidedEntities, reason)) {
            return e;
        } else if (e != null){
            e.remove(Entity.RemovalReason.DISCARDED);
        }
        return null;
    }

    private static BlockPos getRandomPosInBox(Level w, AABB box) {
        int x = (int) box.minX + w.getRandom().nextInt((int) (box.maxX - box.minX) + 1);
        int z = (int) box.minZ + w.getRandom().nextInt((int) (box.maxZ - box.minZ) + 1);
        int y = w.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) + 5;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(x, y, z);
        while (y > box.minY && !w.getBlockState(pos).isRedstoneConductor(w, pos)) {
            pos.set(x, --y, z);
        }

        if (y < box.minY || y > box.maxY - 1) {
            pos.set(x, (int) box.minY + w.getRandom().nextInt((int) (box.maxY - box.minY) + 1), z);
        }
        return pos.above();
    }

    public static <T extends Entity> @NotNull Optional<T> createEntity(EntityType<T> type, Level world, EntitySpawnReason spawnReason) {
        T e = type.create(world, spawnReason);
        if (e == null) {
            return Optional.empty();
        }
        return Optional.of(e);
    }

    @Nullable
    public static <T extends LivingEntity> T spawn(EntityType<T> entity, Level level, EntitySpawnReason reason, Consumer<T> functions) {
        T t = entity.create(level, reason);
        if (t != null) {
            functions.accept(t);
            level.addFreshEntity(t);
        }
        return t;
    }

    @Nullable
    public static <T extends LivingEntity> T spawn(Supplier<EntityType<T>> entity, Level level, EntitySpawnReason reason, Consumer<T> functions) {
        T t = entity.get().create(level, reason);
        if (t != null) {
            functions.accept(t);
            level.addFreshEntity(t);
        }
        return t;
    }
}
