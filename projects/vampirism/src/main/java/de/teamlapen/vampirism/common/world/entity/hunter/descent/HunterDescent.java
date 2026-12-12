package de.teamlapen.vampirism.common.world.entity.hunter.descent;

import de.teamlapen.vampirism.common.core.ModMemoryTypes;
import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import de.teamlapen.vampirism.common.world.entity.hunter.brain.HunterComrades;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.PatrolZone;
import de.teamlapen.vampirism.common.world.entity.hunter.trace.HunterTrace;
import de.teamlapen.vampirism.common.world.entity.hunter.trace.TraceHistory;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.level.levelgen.Heightmap;
import org.jspecify.annotations.Nullable;

import java.util.Comparator;
import java.util.Locale;

public class HunterDescent {

    private static final int CALM_TICKS = 200;
    private static final int HELP_WAIT_TICKS = 800;
    private static final int ESCALATION_TICKS = 1200;
    private static final int FORGET_TICKS = 600;
    private static final int CHECK_INTERVAL = 20;
    private static final int LEDGE_CHECK_INTERVAL = 200;
    private static final float HELP_SHARE = 0.3F;
    private static final float MAX_SHARE = 0.65F;
    private static final float HEALTHY_SHARE = 0.6F;
    private static final float MIN_HEALTH_LEFT = 4.0F;
    private static final double HELP_RANGE = 32.0D;
    private static final int MAX_LEDGE_COLUMNS = 12;
    private static final int HOME_SEARCH_RADIUS = 10;
    private static final int MIN_HOME_DROP = 2;
    private static final int SLOW_FALL_DISTANCE = 64;
    private static final double LANDING_DROP = 3.5D;

    private final Hunter hunter;
    private long strandedSince = -1L;
    private long lastStrandedAt;
    private long escalateFrom = -1L;
    private @Nullable Hunter helper;
    private long helpUntil;
    private @Nullable Hunter requester;
    private long requestUntil;
    private double airborneFromY = Double.NaN;

    public HunterDescent(Hunter hunter) {
        this.hunter = hunter;
    }

    public void markStranded(long now) {
        if (this.strandedSince < 0L) {
            this.strandedSince = now;
            note("stranded: no path leads off this spot");
        }
        this.lastStrandedAt = now;
    }

    public boolean isStranded() {
        return this.strandedSince >= 0L;
    }

    public void tick(ServerLevel level) {
        long now = level.getGameTime();
        tickLanding();
        if (isStranded() && now - this.lastStrandedAt > FORGET_TICKS) reset("no longer stranded");
        long phase = now + this.hunter.getId();
        if (phase % CHECK_INTERVAL == 0) tickHelp(level, now);
        if (phase % LEDGE_CHECK_INTERVAL == 0) moveHomeOffLedge(level);
    }

    public float damageBudget() {
        if (!isStranded()) return 0.0F;
        long now = this.hunter.level().getGameTime();
        if (now - this.strandedSince < CALM_TICKS) return 0.0F;
        float share = HELP_SHARE;
        if (this.escalateFrom >= 0L) {
            double progress = (now - this.escalateFrom) / (ESCALATION_TICKS * Math.max(0.1D, this.hunter.getJumpCaution()));
            share = (float) Mth.lerp(Mth.clamp(progress, 0.0D, 1.0D), HELP_SHARE, MAX_SHARE);
        }
        float health = this.hunter.getHealth();
        if (health < this.hunter.getMaxHealth() * HEALTHY_SHARE) share = Math.min(share, HELP_SHARE);
        return Math.max(0.0F, Math.min(share * health, health - MIN_HEALTH_LEFT));
    }

    public int dropFallDistance() {
        if (this.hunter.hasEffect(MobEffects.SLOW_FALLING)) return SLOW_FALL_DISTANCE;
        double multiplier = Math.max(0.01D, this.hunter.getAttributeValue(Attributes.FALL_DAMAGE_MULTIPLIER));
        return Mth.floor(this.hunter.getAttributeValue(Attributes.SAFE_FALL_DISTANCE) + damageBudget() / multiplier);
    }

    public boolean wantsSlowFall() {
        if (!isStranded() || this.escalateFrom >= 0L || this.hunter.hasEffect(MobEffects.SLOW_FALLING)) return false;
        return this.hunter.level().getGameTime() - this.strandedSince >= CALM_TICKS && canSaveSelf();
    }

    public @Nullable Hunter getHelpRequest() {
        Hunter from = this.requester;
        if (from == null) return null;
        if (this.hunter.level().getGameTime() >= this.requestUntil || !from.isAlive() || from.level() != this.hunter.level() || from.hasEffect(MobEffects.SLOW_FALLING)
                || !from.getDescent().isStranded() || !this.hunter.hasPotions()) {
            this.requester = null;
            return null;
        }
        return from;
    }

    public @Nullable String describe() {
        long now = this.hunter.level().getGameTime();
        StringBuilder text = new StringBuilder();
        if (isStranded()) {
            text.append(String.format(Locale.ROOT, "stranded %dt | budget %.1f, drop %d", now - this.strandedSince, damageBudget(), dropFallDistance()));
            if (wantsSlowFall()) text.append(" | wants slow falling");
            if (this.helper != null) text.append(" | waiting for ").append(this.helper.getName().getString()).append(" ").append(this.helpUntil - now).append("t");
            if (this.escalateFrom >= 0L) text.append(" | desperate ").append(now - this.escalateFrom).append("t");
        }
        Hunter request = getHelpRequest();
        if (request != null) {
            if (!text.isEmpty()) text.append(" | ");
            text.append("helping ").append(request.getName().getString()).append(String.format(Locale.ROOT, " %.0f blocks away", this.hunter.distanceTo(request)));
        }
        return text.isEmpty() ? null : text.toString();
    }

    private void tickLanding() {
        boolean grounded = this.hunter.onGround() || this.hunter.isInLiquid() || this.hunter.onClimbable();
        if (!grounded) {
            if (Double.isNaN(this.airborneFromY)) this.airborneFromY = this.hunter.getY();
            return;
        }
        if (!Double.isNaN(this.airborneFromY)) {
            double drop = this.airborneFromY - this.hunter.getY();
            if (drop > LANDING_DROP && isStranded()) reset(String.format(Locale.ROOT, "got down: landed %.1f blocks lower", drop));
        }
        this.airborneFromY = Double.NaN;
    }

    private void tickHelp(ServerLevel level, long now) {
        if (!isStranded() || now - this.strandedSince < CALM_TICKS || this.hunter.hasEffect(MobEffects.SLOW_FALLING)) {
            releaseHelper();
            return;
        }
        if (this.escalateFrom >= 0L) return;
        if (now - this.strandedSince >= CALM_TICKS + HELP_WAIT_TICKS) {
            releaseHelper();
            escalate(now, "no slow falling came in time");
            return;
        }
        if (canSaveSelf()) return;
        if (this.helper != null && (now >= this.helpUntil || !this.helper.isAlive() || !this.helper.hasPotions())) {
            releaseHelper();
            escalate(now, "help did not come");
            return;
        }
        if (this.helper != null) return;
        Hunter found = findHelper(level);
        if (found == null) {
            escalate(now, "no alchemist to call");
            return;
        }
        this.helper = found;
        this.helpUntil = now + HELP_WAIT_TICKS;
        found.getDescent().acceptRequest(this.hunter, this.helpUntil);
        note("called " + found.getName().getString() + String.format(Locale.ROOT, " for slow falling, %.0f blocks away", this.hunter.distanceTo(found)));
    }

    private boolean canSaveSelf() {
        return this.hunter.isAlchemistClass() && this.hunter.hasPotions();
    }

    private @Nullable Hunter findHelper(ServerLevel level) {
        return level.getEntitiesOfClass(Hunter.class, this.hunter.getBoundingBox().inflate(HELP_RANGE), this::canHelp).stream()
                .min(Comparator.comparingDouble(this.hunter::distanceToSqr))
                .orElse(null);
    }

    private boolean canHelp(Hunter other) {
        if (other == this.hunter || !other.isAlive() || !other.isAlchemistClass() || !other.hasPotions() || other.distanceTo(this.hunter) > HELP_RANGE) return false;
        if (!HunterComrades.isComrade(this.hunter, other)) return false;
        Hunter busy = other.getDescent().getHelpRequest();
        return busy == null || busy == this.hunter;
    }

    private void acceptRequest(Hunter from, long until) {
        this.requester = from;
        this.requestUntil = until;
    }

    private void releaseHelper() {
        if (this.helper != null && this.helper.getDescent().requester == this.hunter) this.helper.getDescent().requester = null;
        this.helper = null;
    }

    private void escalate(long now, String reason) {
        if (this.escalateFrom >= 0L) return;
        this.escalateFrom = now;
        note("growing desperate: " + reason);
    }

    private void reset(String reason) {
        releaseHelper();
        this.strandedSince = -1L;
        this.escalateFrom = -1L;
        note(reason);
    }

    private void moveHomeOffLedge(ServerLevel level) {
        if (!this.hunter.isRelaxed() || !this.hunter.onGround() || this.hunter.getPost() != null) return;
        if (this.hunter.getBrain().hasMemoryValue(ModMemoryTypes.SQUAD_PATROL_AREA.get())) return;
        PatrolZone zone = this.hunter.getPatrolZone();
        BlockPos feet = this.hunter.blockPosition();
        if (zone == null || zone.size() > MAX_LEDGE_COLUMNS || !zone.contains(feet)) return;
        BlockPos ground = findGroundBelow(level, feet, zone);
        if (ground == null) return;
        this.hunter.getBrain().setMemory(MemoryModuleType.HOME, GlobalPos.of(level.dimension(), ground));
        note("home moved off a ledge of " + zone.size() + " columns to " + ground.toShortString());
    }

    private @Nullable BlockPos findGroundBelow(ServerLevel level, BlockPos feet, PatrolZone zone) {
        BlockPos best = null;
        double bestScore = Double.MAX_VALUE;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int dx = -HOME_SEARCH_RADIUS; dx <= HOME_SEARCH_RADIUS; dx++) {
            for (int dz = -HOME_SEARCH_RADIUS; dz <= HOME_SEARCH_RADIUS; dz++) {
                int distanceSqr = dx * dx + dz * dz;
                if (distanceSqr > HOME_SEARCH_RADIUS * HOME_SEARCH_RADIUS) continue;
                int x = feet.getX() + dx;
                int z = feet.getZ() + dz;
                if (zone.hasColumn(x, z) || !level.hasChunkAt(cursor.set(x, feet.getY(), z))) continue;
                int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
                if (y > feet.getY() - MIN_HOME_DROP || !isStandable(level, cursor.set(x, y, z))) continue;
                double score = distanceSqr + (feet.getY() - y) * 0.25D;
                if (score < bestScore) {
                    bestScore = score;
                    best = cursor.immutable();
                }
            }
        }
        return best;
    }

    private static boolean isStandable(ServerLevel level, BlockPos pos) {
        BlockPos below = pos.below();
        if (!level.getBlockState(below).isFaceSturdy(level, below, Direction.UP) || level.getFluidState(pos).is(FluidTags.LAVA)) return false;
        return level.getBlockState(pos).getCollisionShape(level, pos).isEmpty() && level.getBlockState(pos.above()).getCollisionShape(level, pos.above()).isEmpty();
    }

    private void note(String text) {
        if (TraceHistory.isEnabled()) this.hunter.getTraceHistory().add(this.hunter.level().getGameTime(), "descent: " + text);
        HunterTrace trace = HunterTrace.of(this.hunter);
        if (trace != null) trace.note("DESCENT", text);
    }
}
