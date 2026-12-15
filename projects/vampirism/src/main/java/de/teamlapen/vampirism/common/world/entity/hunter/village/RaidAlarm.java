package de.teamlapen.vampirism.common.world.entity.hunter.village;

import de.teamlapen.faction.api.factions.IFaction;
import de.teamlapen.faction.api.factions.IFactionHelper;
import de.teamlapen.faction.api.world.ICaptureAttributes;
import de.teamlapen.vampirism.common.core.ModFactions;
import de.teamlapen.vampirism.common.world.entity.ai.navigation.Passages;
import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.HunterSquad;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.SquadContext;
import de.teamlapen.vampirism.common.world.entity.hunter.trace.HunterTrace;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.NearestVisibleLivingEntities;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.BellBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.BitSet;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

public final class RaidAlarm {

    private static final Map<ServerLevel, Map<BlockPos, RaidAlarm>> ALARMS = new WeakHashMap<>();

    private static final int QUIET_TICKS = 1200;
    private static final int RING_COOLDOWN = 1200;
    private static final int RING_TIMEOUT = 600;
    private static final int RING_WINDUP = 10;
    private static final int RETRY_TICKS = 40;
    private static final int REVEAL_TICKS = 1200;
    private static final int FORGET_TICKS = 400;
    private static final int GLANCE_TICKS = 20;
    private static final double PARTICIPANT_MARGIN = 16.0D;
    private static final double REVEAL_ARRIVAL = 4.0D;
    private static final double UNWATCHED_DISTANCE = 48.0D;
    private static final double GLANCE_DISTANCE = 48.0D;
    private static final double EYE_HEIGHT = 1.6D;
    private static final float BELL_VOLUME = 2.0F;

    private final BlockPos totem;
    private long lastContact;
    private long lastUsed;
    private long lastRing = Long.MIN_VALUE / 2;
    private long nextAttempt;
    private @Nullable Ringer ringer;
    private List<Vec3> revealed = List.of();
    private long revealedAt;
    private final Map<HunterSquad, BitSet> checked = new WeakHashMap<>();
    private @Nullable ICaptureAttributes attributes;

    private RaidAlarm(BlockPos totem, long now) {
        this.totem = totem;
        this.lastContact = now;
        this.lastUsed = now;
    }

    public static RaidAlarm of(ServerLevel level, BlockPos totem) {
        long now = level.getGameTime();
        Map<BlockPos, RaidAlarm> alarms = ALARMS.computeIfAbsent(level, _ -> new HashMap<>());
        alarms.values().removeIf(alarm -> now - alarm.lastUsed > FORGET_TICKS);
        RaidAlarm alarm = alarms.computeIfAbsent(totem.immutable(), pos -> new RaidAlarm(pos, now));
        alarm.lastUsed = now;
        return alarm;
    }

    public static @Nullable RaidAlarm peek(ServerLevel level, BlockPos totem) {
        Map<BlockPos, RaidAlarm> alarms = ALARMS.get(level);
        return alarms != null ? alarms.get(totem) : null;
    }

    public static void onPlayerRing(ServerLevel level, Player player, BlockPos bell) {
        Holder<? extends IFaction<?>> faction = IFactionHelper.get().getFaction(player);
        if (player.isSpectator() || !IFaction.is(faction, ModFactions.HUNTER) && !IFaction.isNeutral(faction)) return;
        Map<BlockPos, RaidAlarm> alarms = ALARMS.get(level);
        if (alarms == null) return;
        long now = level.getGameTime();
        Vec3 center = Vec3.atCenterOf(bell);
        for (RaidAlarm alarm : List.copyOf(alarms.values())) {
            ICaptureAttributes attributes = alarm.attributes;
            if (attributes == null || now - alarm.lastUsed > FORGET_TICKS || !containsHorizontally(attributes.getVillageArea(), center)) continue;
            List<Hunter> participants = alarm.participants(level, attributes);
            if (participants.isEmpty()) continue;
            if (alarm.ringer != null) note(level, alarm.ringer.hunter, "player " + player.getName().getString() + " rang the bell first");
            for (Hunter hunter : participants) {
                HunterTrace trace = HunterTrace.of(hunter);
                if (trace != null) trace.note("RAID", "player " + player.getName().getString() + " rang the bell at " + bell.toShortString());
            }
            alarm.reveal(level, center, participants);
        }
    }

    public void update(SquadContext context, ICaptureAttributes attributes, List<LivingEntity> opponents) {
        ServerLevel level = context.level();
        long now = level.getGameTime();
        this.attributes = attributes;
        if (now - this.revealedAt > REVEAL_TICKS && !this.revealed.isEmpty()) {
            this.revealed = List.of();
            this.checked.clear();
        }
        if (opponents.isEmpty() || hasContact(context, opponents)) {
            this.lastContact = now;
            if (this.ringer != null) {
                note(level, this.ringer.hunter, "alarm cancelled: opponents found");
                this.ringer = null;
            }
            return;
        }
        if (this.ringer != null) {
            if (now - this.ringer.since > RING_TIMEOUT) {
                note(level, this.ringer.hunter, "could not reach the bell in time, ringing elsewhere");
                this.ringer = null;
                ringUnseen(level, attributes, participants(level, attributes));
            }
            return;
        }
        if (now < this.nextAttempt) return;
        if (now - this.lastContact < QUIET_TICKS || now - this.lastRing < RING_COOLDOWN) return;
        raise(level, attributes);
    }

    public boolean directRinger(SquadContext context, ICaptureAttributes attributes) {
        Ringer ringer = this.ringer;
        if (ringer == null) return false;
        ServerLevel level = context.level();
        long now = level.getGameTime();
        Hunter hunter = null;
        for (Hunter member : context.members()) {
            if (member.getUUID().equals(ringer.hunter)) hunter = member;
        }
        if (hunter == null) {
            if (!(level.getEntity(ringer.hunter) instanceof Hunter other) || !other.isAlive() || !isParticipant(other, attributes)) this.ringer = null;
            return false;
        }
        if (!(level.getBlockState(ringer.bell).getBlock() instanceof BellBlock)) {
            note(level, ringer.hunter, "bell at " + ringer.bell.toShortString() + " is gone");
            this.ringer = null;
            return false;
        }
        if (!context.isFree(hunter)) return false;

        Vec3 center = Vec3.atCenterOf(ringer.bell);
        if (canReach(level, hunter, ringer.bell)) {
            if (ringer.reachedAt < 0) ringer.reachedAt = now;
            hunter.getGaze().capture(center, RING_WINDUP + GLANCE_TICKS);
            context.claimOrder(hunter).position(hunter.position()).facing(center);
            if (now - ringer.reachedAt >= RING_WINDUP) ring(level, hunter, ringer.bell, attributes);
        } else {
            ringer.reachedAt = -1;
            Vec3 spot = findRingingSpot(context, hunter, ringer.bell);
            context.claimOrder(hunter).position(spot != null ? spot : Vec3.atBottomCenterOf(ringer.bell)).hurry();
        }
        return true;
    }

    public @Nullable Vec3 revealedLead(HunterSquad squad, Vec3 center) {
        if (this.revealed.isEmpty()) return null;
        BitSet done = this.checked.computeIfAbsent(squad, _ -> new BitSet());
        int best = -1;
        double bestDistance = Double.MAX_VALUE;
        for (int i = 0; i < this.revealed.size(); i++) {
            if (done.get(i)) continue;
            double distance = horizontalDistance(center, this.revealed.get(i));
            if (distance <= REVEAL_ARRIVAL) {
                done.set(i);
                continue;
            }
            if (distance < bestDistance) {
                bestDistance = distance;
                best = i;
            }
        }
        return best >= 0 ? this.revealed.get(best) : null;
    }

    public List<Vec3> revealed() {
        return this.revealed;
    }

    public String describe(long now) {
        StringBuilder text = new StringBuilder("Raid alarm: quiet ").append((now - this.lastContact) / 20).append("s/").append(QUIET_TICKS / 20).append("s");
        if (now - this.lastRing < RING_COOLDOWN) text.append(" | cooldown ").append((RING_COOLDOWN - (now - this.lastRing)) / 20).append("s");
        if (this.ringer != null) text.append(" | ringer ").append(this.ringer.hunter.toString(), 0, 4).append(" -> ").append(this.ringer.bell.toShortString());
        if (!this.revealed.isEmpty()) text.append(String.format(Locale.ROOT, " | revealed %d for %ds", this.revealed.size(), (REVEAL_TICKS - (now - this.revealedAt)) / 20));
        return text.toString();
    }

    private static boolean hasContact(SquadContext context, List<LivingEntity> opponents) {
        for (LivingEntity threat : context.threats()) {
            if (opponents.contains(threat)) return true;
        }
        for (Hunter member : context.members()) {
            if (member.getBrain().getMemory(MemoryModuleType.ATTACK_TARGET).filter(opponents::contains).isPresent()) return true;
            NearestVisibleLivingEntities visible = member.getBrain().getMemory(MemoryModuleType.NEAREST_VISIBLE_LIVING_ENTITIES).orElse(null);
            if (visible == null) continue;
            for (LivingEntity opponent : opponents) {
                if (visible.contains(opponent)) return true;
            }
        }
        return false;
    }

    private void raise(ServerLevel level, ICaptureAttributes attributes) {
        List<Hunter> participants = participants(level, attributes);
        if (participants.isEmpty()) return;
        BlockPos bell = findBell(level, attributes);
        if (bell != null) {
            Hunter nearest = participants.stream()
                    .filter(hunter -> hunter.getSquad() != null && !hunter.getBrain().hasMemoryValue(MemoryModuleType.ATTACK_TARGET))
                    .min(Comparator.comparingDouble(hunter -> hunter.distanceToSqr(Vec3.atCenterOf(bell))))
                    .orElse(null);
            if (nearest != null) {
                this.ringer = new Ringer(nearest.getUUID(), bell, level.getGameTime());
                note(level, nearest.getUUID(), "no opponent seen for " + (level.getGameTime() - this.lastContact) / 20 + "s, going to ring the bell at " + bell.toShortString());
                return;
            }
        }
        ringUnseen(level, attributes, participants);
    }

    private void ringUnseen(ServerLevel level, ICaptureAttributes attributes, List<Hunter> participants) {
        AABB area = attributes.getVillageArea();
        List<ServerPlayer> players = level.players().stream().filter(player -> !player.isSpectator()).toList();
        Hunter best = null;
        double bestDistance = -1.0D;
        for (Hunter hunter : participants) {
            if (!containsHorizontally(area, hunter.position())) continue;
            double nearest = Double.MAX_VALUE;
            boolean seen = false;
            for (ServerPlayer player : players) {
                double distance = player.distanceTo(hunter);
                nearest = Math.min(nearest, distance);
                if (distance < UNWATCHED_DISTANCE && player.hasLineOfSight(hunter)) seen = true;
            }
            if (!seen && nearest > bestDistance) {
                bestDistance = nearest;
                best = hunter;
            }
        }
        if (best == null) {
            this.nextAttempt = level.getGameTime() + RETRY_TICKS;
            return;
        }
        level.playSound(null, best.getX(), best.getEyeY(), best.getZ(), SoundEvents.BELL_BLOCK, SoundSource.BLOCKS, BELL_VOLUME, 1.0F);
        note(level, best.getUUID(), "rang an unseen bell, nearest player " + (bestDistance == Double.MAX_VALUE ? "none" : String.format(Locale.ROOT, "%.1f", bestDistance)));
        reveal(level, best.getEyePosition(), participants);
    }

    private void ring(ServerLevel level, Hunter hunter, BlockPos bell, ICaptureAttributes attributes) {
        hunter.swing(InteractionHand.MAIN_HAND);
        if (level.getBlockState(bell).getBlock() instanceof BellBlock block) {
            Direction side = Direction.getApproximateNearest(hunter.getX() - (bell.getX() + 0.5D), 0.0D, hunter.getZ() - (bell.getZ() + 0.5D));
            block.attemptToRing(hunter, level, bell, side);
        }
        note(level, hunter.getUUID(), "rang the bell at " + bell.toShortString());
        reveal(level, Vec3.atCenterOf(bell), participants(level, attributes));
    }

    private void reveal(ServerLevel level, Vec3 source, List<Hunter> participants) {
        long now = level.getGameTime();
        this.ringer = null;
        this.lastRing = now;
        this.lastContact = now;
        if (participants.isEmpty()) return;
        this.revealed = participants.getFirst().getVillageCapture().findOpponents(level).stream().map(Entity::position).toList();
        this.revealedAt = now;
        this.checked.clear();
        for (Hunter hunter : participants) {
            if (!hunter.getBrain().hasMemoryValue(MemoryModuleType.ATTACK_TARGET) && hunter.getEyePosition().distanceTo(source) <= GLANCE_DISTANCE) {
                hunter.getGaze().capture(source, GLANCE_TICKS);
            }
            HunterTrace trace = HunterTrace.of(hunter);
            if (trace != null) trace.note("RAID", "alarm revealed " + this.revealed.size() + " opponents");
        }
    }

    private List<Hunter> participants(ServerLevel level, ICaptureAttributes attributes) {
        return level.getEntitiesOfClass(Hunter.class, attributes.getVillageArea().inflate(PARTICIPANT_MARGIN), hunter -> hunter.isAlive() && isParticipant(hunter, attributes));
    }

    private boolean isParticipant(Hunter hunter, ICaptureAttributes attributes) {
        ICaptureAttributes own = hunter.getVillageCapture().attributes();
        return own != null && own.getPosition().equals(this.totem);
    }

    private @Nullable BlockPos findBell(ServerLevel level, ICaptureAttributes attributes) {
        AABB area = attributes.getVillageArea();
        int radius = Mth.ceil(Math.max(area.getXsize(), area.getZsize()));
        return level.getPoiManager().findClosest(type -> type.is(PoiTypes.MEETING), attributes.getPosition(), radius, PoiManager.Occupancy.ANY)
                .filter(pos -> containsHorizontally(area, Vec3.atCenterOf(pos)) && level.getBlockState(pos).getBlock() instanceof BellBlock)
                .orElse(null);
    }

    private static @Nullable Vec3 findRingingSpot(SquadContext context, Hunter hunter, BlockPos bell) {
        Vec3 center = Vec3.atCenterOf(bell);
        Vec3 best = null;
        double bestDistance = Double.MAX_VALUE;
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            BlockPos column = bell.relative(direction);
            Vec3 spot = context.findStandingSpot(column.getX() + 0.5D, column.getZ() + 0.5D, bell.getY());
            if (spot == null || spot.add(0.0D, EYE_HEIGHT, 0.0D).distanceTo(center) > Passages.HAND_REACH) continue;
            double distance = spot.distanceToSqr(hunter.position());
            if (distance < bestDistance) {
                bestDistance = distance;
                best = spot;
            }
        }
        return best;
    }

    private static boolean canReach(ServerLevel level, Hunter hunter, BlockPos bell) {
        Vec3 eye = hunter.getEyePosition();
        Vec3 center = Vec3.atCenterOf(bell);
        if (eye.distanceTo(center) > Passages.HAND_REACH) return false;
        BlockHitResult hit = level.clip(new ClipContext(eye, center, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, hunter));
        return hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(bell);
    }

    private static void note(ServerLevel level, UUID hunterId, String text) {
        if (level.getEntity(hunterId) instanceof Hunter hunter) {
            HunterTrace trace = HunterTrace.of(hunter);
            if (trace != null) trace.note("RAID", text);
        }
    }

    private static boolean containsHorizontally(AABB area, Vec3 pos) {
        return pos.x >= area.minX && pos.x <= area.maxX && pos.z >= area.minZ && pos.z <= area.maxZ;
    }

    private static double horizontalDistance(Vec3 a, Vec3 b) {
        double dx = a.x - b.x;
        double dz = a.z - b.z;
        return Math.sqrt(dx * dx + dz * dz);
    }

    private static final class Ringer {

        private final UUID hunter;
        private final BlockPos bell;
        private final long since;
        private long reachedAt = -1;

        private Ringer(UUID hunter, BlockPos bell, long since) {
            this.hunter = hunter;
            this.bell = bell;
            this.since = since;
        }
    }
}
