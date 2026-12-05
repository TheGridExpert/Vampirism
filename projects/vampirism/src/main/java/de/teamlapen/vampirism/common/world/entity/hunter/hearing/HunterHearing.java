package de.teamlapen.vampirism.common.world.entity.hunter.hearing;

import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.HunterSquad;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.DynamicGameEventListener;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

public class HunterHearing {

    public static final int LISTENER_RADIUS = 32;
    private static final int PROCESS_INTERVAL = 5;
    private static final int MAX_PER_TICK = 8;
    private static final int MAX_PENDING = 40;
    private static final int MAX_RAYS = 4;
    private static final double RUNNING_FACTOR = 1.5D;
    private static final double WALL_FACTOR = 0.75D;
    private static final int MAX_WALLS = 3;
    private static final int OCCLUDED = -1;
    private static final double SUBMERGED_FACTOR = 0.5D;
    private static final double RAIN_FACTOR = 0.8D;
    private static final double THUNDER_FACTOR = 0.6D;
    private static final double LOOKOUT_FACTOR = 1.2D;
    private static final double FIGHT_FACTOR = 0.5D;
    private static final double MAX_BOOST = RUNNING_FACTOR * LOOKOUT_FACTOR;
    private static final double ERROR_PER_BLOCK = 0.1D;
    private static final double ERROR_PER_WALL = 1.0D;
    private static final double VERTICAL_ERROR = 0.3D;
    private static final double IDENTIFY_DISTANCE = 6.0D;

    private final Hunter hunter;
    private final DynamicGameEventListener<HearingListener> listener;
    private final List<Pending> pending = new ArrayList<>();
    private long addTick = -1L;
    private int addedThisTick;
    private @Nullable String lastHeard;

    public HunterHearing(Hunter hunter) {
        this.hunter = hunter;
        this.listener = new DynamicGameEventListener<>(new HearingListener(this, hunter));
    }

    public static double maxReach(float radius) {
        return radius * MAX_BOOST;
    }

    public DynamicGameEventListener<HearingListener> listener() {
        return this.listener;
    }

    public boolean hear(SoundKind kind, Vec3 position, @Nullable Entity source, float radius, boolean identified) {
        if (!this.hunter.isAlive() || source == this.hunter || isOwnNoise(kind, source)) return false;
        double reach = maxReach(radius);
        if (this.hunter.getEyePosition().distanceToSqr(position) > reach * reach) return false;

        long now = this.hunter.level().getGameTime();
        if (now != this.addTick) {
            this.addTick = now;
            this.addedThisTick = 0;
        }
        Pending sound = new Pending(kind, position, source, radius, identified);
        if (source != null) {
            for (int i = 0; i < this.pending.size(); i++) {
                Pending queued = this.pending.get(i);
                if (queued.source() == source && queued.kind() == kind) {
                    this.pending.set(i, sound);
                    return true;
                }
            }
        }
        if (this.addedThisTick >= MAX_PER_TICK || this.pending.size() >= MAX_PENDING) return false;
        this.pending.add(sound);
        this.addedThisTick++;
        return true;
    }

    private boolean isOwnNoise(SoundKind kind, @Nullable Entity source) {
        Entity emitter = source instanceof Projectile projectile ? projectile.getOwner() : source;
        if (emitter == this.hunter && source != emitter) return true;
        if (!(emitter instanceof Hunter other) || kind == SoundKind.FIGHT || kind == SoundKind.DEATH) return false;
        HunterSquad squad = this.hunter.getSquad();
        if (squad != null && other.getSquad() == squad) return true;
        return this.hunter.getPost() != null && this.hunter.getPost().equals(other.getPost());
    }

    public void tick(ServerLevel level) {
        if (this.pending.isEmpty() || (this.hunter.tickCount + this.hunter.getId()) % PROCESS_INTERVAL != 0) return;
        HunterSquad squad = this.hunter.getSquad();
        if (squad == null) {
            this.pending.clear();
            return;
        }

        Vec3 ear = this.hunter.getEyePosition();
        this.pending.sort(Comparator.comparingInt((Pending sound) -> -sound.kind().priority()).thenComparingDouble(sound -> sound.position().distanceToSqr(ear)));
        long now = level.getGameTime();
        HeardSounds sounds = squad.heardSounds();
        int rays = 0;
        for (Pending sound : this.pending) {
            int walls = sounds.knownWalls(this.hunter, sound.position(), sound.source(), now);
            if (walls == HeardSource.NO_WALLS) {
                if (rays >= MAX_RAYS) continue;
                rays++;
                walls = countWalls(level, sound.position(), ear);
            }
            if (walls == OCCLUDED) continue;

            double distance = ear.distanceTo(sound.position());
            double range = effectiveRadius(level, sound, walls);
            if (distance > range) continue;

            HeardMark mark = createMark(sound, distance, walls);
            HeardSource source = sounds.record(this.hunter, mark, now);
            this.lastHeard = String.format(Locale.ROOT, "%s %.1f/%.1f, walls %d", sound.kind().getSerializedName(), distance, range, walls);
            HearingReactions.react(level, this.hunter, squad, source, mark);
        }
        this.pending.clear();
    }

    private double effectiveRadius(ServerLevel level, Pending sound, int walls) {
        double radius = sound.radius();
        if (sound.kind() == SoundKind.STEPS && sound.source() != null && sound.source().isSprinting()) radius *= RUNNING_FACTOR;
        radius *= Math.pow(WALL_FACTOR, walls);
        if (this.hunter.isUnderWater() || isSubmerged(level, sound.position())) radius *= SUBMERGED_FACTOR;
        if (level.isRainingAt(BlockPos.containing(this.hunter.getEyePosition()))) radius *= level.isThundering() ? THUNDER_FACTOR : RAIN_FACTOR;
        if (this.hunter.isAtLookoutSpot()) {
            radius *= LOOKOUT_FACTOR;
        } else if (this.hunter.isFighting()) {
            radius *= FIGHT_FACTOR;
        }
        return radius;
    }

    private static boolean isSubmerged(Level level, Vec3 position) {
        BlockPos pos = BlockPos.containing(position);
        return level.getFluidState(pos).is(FluidTags.WATER) && level.getFluidState(pos.above()).is(FluidTags.WATER);
    }

    private HeardMark createMark(Pending sound, double distance, int walls) {
        RandomSource random = this.hunter.getRandom();
        double sigma = ERROR_PER_BLOCK * distance + ERROR_PER_WALL * walls;
        Vec3 estimate = sound.position().add(random.nextGaussian() * sigma, random.nextGaussian() * sigma * VERTICAL_ERROR, random.nextGaussian() * sigma);
        boolean cry = sound.kind() == SoundKind.FIGHT || sound.kind() == SoundKind.DEATH;
        boolean identified = sound.identified() || cry || (distance <= IDENTIFY_DISTANCE && walls == 0);
        NoiseMaker who = identified ? NoiseMaker.of(sound.source()) : NoiseMaker.UNKNOWN;
        return new HeardMark(sound.kind(), sound.position(), estimate, sigma, who, sound.source(), distance, walls);
    }

    private static int countWalls(Level level, Vec3 from, Vec3 to) {
        BlockPos start = BlockPos.containing(from);
        BlockPos end = BlockPos.containing(to);
        int[] walls = {0};
        Integer result = BlockGetter.traverseBlocks(from, to, level, (context, pos) -> {
            if (pos.equals(start) || pos.equals(end)) return null;
            if (!context.isLoaded(pos)) return OCCLUDED;
            BlockState state = context.getBlockState(pos);
            if (state.is(BlockTags.OCCLUDES_VIBRATION_SIGNALS)) return OCCLUDED;
            if (state.isCollisionShapeFullBlock(context, pos)) {
                walls[0]++;
                if (walls[0] >= MAX_WALLS) return MAX_WALLS;
            }
            return null;
        }, _ -> null);
        return result != null ? result : walls[0];
    }

    public @Nullable String lastHeard() {
        return this.lastHeard;
    }

    public int pendingCount() {
        return this.pending.size();
    }

    private record Pending(SoundKind kind, Vec3 position, @Nullable Entity source, float radius, boolean identified) {
    }
}
