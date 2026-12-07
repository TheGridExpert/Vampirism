package de.teamlapen.vampirism.common.world.entity.ai.goals;

import de.teamlapen.vampirism.common.core.ModVillage;
import de.teamlapen.vampirism.common.tags.ModItemTags;
import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiRecord;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.EnumSet;

public class CreeperLanternFearGoal extends Goal {

    public static final double RADIUS = 6.0D;
    public static final int MEMORY_TICKS = 100;
    private static final int CHECK_INTERVAL = 10;
    private static final double PANIC_DISTANCE = 3.0D;
    private static final double WALK_SPEED = 1.0D;
    private static final double RUN_SPEED = 1.2D;
    private static final int FLEE_HORIZONTAL = 16;
    private static final int FLEE_VERTICAL = 7;

    private final Creeper creeper;
    private long lastFelt = -1L;
    private long nextCheck;
    private long standUntil;
    private @Nullable Vec3 source;
    private @Nullable Path path;

    public CreeperLanternFearGoal(Creeper creeper) {
        this.creeper = creeper;
        this.setFlags(EnumSet.of(Goal.Flag.MOVE));
    }

    public static @Nullable CreeperLanternFearGoal of(Creeper creeper) {
        for (WrappedGoal goal : creeper.goalSelector.getAvailableGoals()) {
            if (goal.getGoal() instanceof CreeperLanternFearGoal fear) return fear;
        }
        return null;
    }

    public boolean isAfraid(long now) {
        return this.lastFelt >= 0L && now - this.lastFelt <= MEMORY_TICKS;
    }

    public long fearLeft(long now) {
        return isAfraid(now) ? MEMORY_TICKS - (now - this.lastFelt) : 0L;
    }

    public static boolean isLanternSource(LivingEntity entity) {
        if (!entity.isAlive()) return false;
        if (entity instanceof Hunter hunter) return hunter.getLantern().isActive();
        if (entity instanceof Player) return false;
        return entity.getMainHandItem().is(ModItemTags.CREEPER_REPELLENT) || entity.getOffhandItem().is(ModItemTags.CREEPER_REPELLENT);
    }

    public static @Nullable Vec3 findSource(ServerLevel level, Vec3 position, double radius) {
        Vec3 best = null;
        double bestDistance = radius * radius;
        for (PoiRecord poi : level.getPoiManager().getInRange(type -> type.is(ModVillage.CREEPER_REPELLENT), BlockPos.containing(position), Mth.ceil(radius), PoiManager.Occupancy.ANY).toList()) {
            Vec3 center = poi.getPos().getCenter();
            double distance = center.distanceToSqr(position);
            if (distance <= bestDistance) {
                bestDistance = distance;
                best = center;
            }
        }
        for (LivingEntity holder : level.getEntitiesOfClass(LivingEntity.class, new AABB(position, position).inflate(radius), CreeperLanternFearGoal::isLanternSource)) {
            double distance = holder.position().distanceToSqr(position);
            if (distance <= bestDistance) {
                bestDistance = distance;
                best = holder.position();
            }
        }
        return best;
    }

    public static boolean isGuarded(ServerLevel level, LivingEntity entity) {
        return findSource(level, entity.position(), RADIUS) != null;
    }

    @Override
    public boolean canUse() {
        if (!(this.creeper.level() instanceof ServerLevel level)) return false;
        long now = level.getGameTime();
        boolean swelling = this.creeper.getSwellDir() > 0;
        if (now < this.nextCheck && !swelling) return false;
        this.nextCheck = now + CHECK_INTERVAL;

        Vec3 found = findSource(level, this.creeper.position(), RADIUS);
        if (found == null) {
            if (isAfraid(now)) dropGuardedTarget(level);
            return false;
        }
        this.lastFelt = now;
        this.source = found;
        douse();
        dropGuardedTarget(level);

        Vec3 away = DefaultRandomPos.getPosAway(this.creeper, FLEE_HORIZONTAL, FLEE_VERTICAL, found);
        this.path = away != null && found.distanceToSqr(away) >= found.distanceToSqr(this.creeper.position())
                ? this.creeper.getNavigation().createPath(away.x, away.y, away.z, 0)
                : null;
        this.standUntil = now + CHECK_INTERVAL;
        return true;
    }

    @Override
    public boolean canContinueToUse() {
        if (this.path != null) return !this.creeper.getNavigation().isDone();
        return this.creeper.level().getGameTime() < this.standUntil;
    }

    @Override
    public void start() {
        if (this.path != null) {
            this.creeper.getNavigation().moveTo(this.path, speed());
        } else {
            this.creeper.getNavigation().stop();
        }
    }

    @Override
    public void stop() {
        this.path = null;
        this.source = null;
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        douse();
        if (this.path != null) this.creeper.getNavigation().setSpeedModifier(speed());
    }

    private double speed() {
        return this.source != null && this.creeper.position().distanceTo(this.source) < PANIC_DISTANCE ? RUN_SPEED : WALK_SPEED;
    }

    private void douse() {
        if (this.creeper.getSwellDir() > 0 && !this.creeper.isIgnited()) this.creeper.setSwellDir(-1);
    }

    private void dropGuardedTarget(ServerLevel level) {
        LivingEntity target = this.creeper.getTarget();
        if (target != null && isGuarded(level, target)) this.creeper.setTarget(null);
    }
}
