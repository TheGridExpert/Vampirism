package de.teamlapen.vampirism.common.world.entity.hunter.hazard;

import de.teamlapen.vampirism.common.world.entity.ai.navigation.BlockProfiles;
import de.teamlapen.vampirism.common.world.entity.ai.navigation.HunterNodeEvaluator;
import de.teamlapen.vampirism.common.world.entity.ai.navigation.Passages;
import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class HunterHazards {

    private static final int ESCAPE_INTERVAL = 10;
    private static final int ESCAPE_RADIUS = 4;
    private static final int ESCAPE_HEIGHT = 2;
    private static final int MAX_ESCAPE_TARGETS = 12;
    private static final int HURT_MEMORY = 40;
    private static final int STUCK_PATH_TICKS = 20;
    private static final int WALL_PUSH_TICKS = 6;
    private static final int WALL_SEARCH_RADIUS = 2;
    private static final double WALL_MARGIN = 0.05D;
    private static final double SUPPORT_PROBE = 0.2D;

    private final Hunter hunter;
    private long nextEscape;
    private long hurtUntil;
    private int wallTicks;
    private int hazardTicks;
    private @Nullable String state;

    public HunterHazards(Hunter hunter) {
        this.hunter = hunter;
    }

    public void tick(ServerLevel level) {
        this.state = null;
        if (tickWall(level)) return;
        tickHazard(level);
    }

    public void onHurt(DamageSource source, long now) {
        if (source.getEntity() != null || !isEnvironmental(source)) return;
        this.hurtUntil = now + HURT_MEMORY;
        this.nextEscape = Math.min(this.nextEscape, now);
    }

    public @Nullable String describe() {
        return this.state;
    }

    private static boolean isEnvironmental(DamageSource source) {
        return source.is(DamageTypeTags.IS_FIRE) && !source.is(DamageTypes.ON_FIRE)
                || source.is(DamageTypes.HOT_FLOOR)
                || source.is(DamageTypes.CACTUS)
                || source.is(DamageTypes.SWEET_BERRY_BUSH)
                || source.is(DamageTypes.FREEZE);
    }

    private boolean tickWall(ServerLevel level) {
        AABB body = this.hunter.getBoundingBox().deflate(WALL_MARGIN);
        if (level.noBlockCollision(this.hunter, body)) {
            this.wallTicks = 0;
            return false;
        }
        if (openEnclosingPassage(level, body)) {
            this.wallTicks = 0;
            this.state = "opened passage it was stuck in";
            return true;
        }
        this.wallTicks++;
        this.state = "inside blocks " + this.wallTicks + "t";
        if (this.wallTicks <= WALL_PUSH_TICKS) {
            this.hunter.pushTowardsClosestSpace();
            return true;
        }
        Vec3 free = findFreeSpot(level);
        if (free != null) {
            this.hunter.teleportTo(free.x, free.y, free.z);
            this.hunter.getNavigation().stop();
            this.state = "freed from blocks";
        }
        this.wallTicks = 0;
        return true;
    }

    private boolean openEnclosingPassage(ServerLevel level, AABB body) {
        boolean opened = false;
        for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(body.minX, body.minY, body.minZ), BlockPos.containing(body.maxX, body.maxY, body.maxZ))) {
            BlockState state = level.getBlockState(pos);
            if (!Passages.isFlippable(state) || Passages.isOpen(state) || state.getBlock() instanceof TrapDoorBlock) continue;
            if (!Passages.obstructs(state, level, pos, body.move(-pos.getX(), -pos.getY(), -pos.getZ()))) continue;
            Passages.setOpen(level, this.hunter, pos.immutable(), state, true);
            opened = true;
        }
        if (opened) this.hunter.swing(InteractionHand.MAIN_HAND);
        return opened;
    }

    private @Nullable Vec3 findFreeSpot(ServerLevel level) {
        BlockPos origin = this.hunter.blockPosition();
        Vec3 position = this.hunter.position();
        Vec3 best = null;
        double bestDistance = Double.MAX_VALUE;
        for (BlockPos pos : BlockPos.betweenClosed(origin.offset(-WALL_SEARCH_RADIUS, -1, -WALL_SEARCH_RADIUS), origin.offset(WALL_SEARCH_RADIUS, WALL_SEARCH_RADIUS, WALL_SEARCH_RADIUS))) {
            Vec3 candidate = new Vec3(pos.getX() + 0.5D, BlockProfiles.floorLevel(level, pos), pos.getZ() + 0.5D);
            double distance = candidate.distanceToSqr(position);
            if (distance >= bestDistance) continue;
            AABB box = this.hunter.getDimensions(this.hunter.getPose()).makeBoundingBox(candidate);
            if (!level.noBlockCollision(this.hunter, box) || level.noBlockCollision(this.hunter, box.move(0.0D, -SUPPORT_PROBE, 0.0D))) continue;
            if (isHazardAt(level, pos)) continue;
            best = candidate;
            bestDistance = distance;
        }
        return best;
    }

    private void tickHazard(ServerLevel level) {
        long now = level.getGameTime();
        boolean inHazard = isInHazard(level);
        if (!inHazard && now >= this.hurtUntil) {
            this.hazardTicks = 0;
            return;
        }
        this.hazardTicks++;
        this.state = inHazard ? "in hazard " + this.hazardTicks + "t" : "hurt by surroundings";

        PathNavigation navigation = this.hunter.getNavigation();
        boolean stuck = !navigation.isDone() && this.hazardTicks >= STUCK_PATH_TICKS && this.hunter.getDeltaMovement().horizontalDistanceSqr() < 1.0E-4D;
        if (!navigation.isDone() && !stuck) return;
        if (now < this.nextEscape) return;
        this.nextEscape = now + ESCAPE_INTERVAL;

        Set<BlockPos> targets = findSafeCells(level);
        if (targets.isEmpty()) return;
        Path path = navigation.createPath(targets, 0);
        if (path == null || !path.canReach()) return;
        navigation.moveTo(path, Hunter.RUN_SPEED);
        this.hazardTicks = 0;
        this.state = "escaping hazard";
    }

    private boolean isInHazard(ServerLevel level) {
        AABB body = this.hunter.getBoundingBox();
        for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(body.minX, body.minY, body.minZ), BlockPos.containing(body.maxX, body.minY + 1.0D, body.maxZ))) {
            if (BlockProfiles.hazardOf(level, pos) != BlockProfiles.Hazard.NONE) return true;
        }
        if (!this.hunter.onGround()) return false;
        BlockPos floor = BlockPos.containing(this.hunter.getX(), this.hunter.getY() - SUPPORT_PROBE, this.hunter.getZ());
        return HunterNodeEvaluator.pathTypeOf(level, floor) == PathType.FIRE;
    }

    private Set<BlockPos> findSafeCells(ServerLevel level) {
        BlockPos origin = this.hunter.blockPosition();
        List<BlockPos> safe = new ArrayList<>();
        for (BlockPos pos : BlockPos.betweenClosed(origin.offset(-ESCAPE_RADIUS, -ESCAPE_HEIGHT, -ESCAPE_RADIUS), origin.offset(ESCAPE_RADIUS, ESCAPE_HEIGHT, ESCAPE_RADIUS))) {
            if (isSafeCell(level, pos)) safe.add(pos.immutable());
        }
        safe.sort(Comparator.comparingDouble(pos -> pos.distSqr(origin)));
        return new HashSet<>(safe.subList(0, Math.min(MAX_ESCAPE_TARGETS, safe.size())));
    }

    private boolean isSafeCell(BlockGetter level, BlockPos pos) {
        PathType type = WalkNodeEvaluator.getPathTypeStatic(this.hunter, pos);
        if (type != PathType.WALKABLE && type != PathType.WATER_BORDER) return false;
        if (isHazardAt(level, pos)) return false;
        return level.getBlockState(pos.above()).getCollisionShape(level, pos.above()).isEmpty();
    }

    private boolean isHazardAt(BlockGetter level, BlockPos pos) {
        if (BlockProfiles.hazardOf(level, pos) != BlockProfiles.Hazard.NONE || BlockProfiles.hazardOf(level, pos.above()) != BlockProfiles.Hazard.NONE) return true;
        PathType floor = HunterNodeEvaluator.pathTypeOf(level, pos.below());
        return floor == PathType.FIRE || HunterNodeEvaluator.isHazard(level, pos, WalkNodeEvaluator.getPathTypeStatic(this.hunter, pos), this.hunter);
    }
}
