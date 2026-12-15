package de.teamlapen.vampirism.common.world.entity.villager;

import de.teamlapen.faction.api.factions.IFaction;
import de.teamlapen.faction.api.factions.IFactionHelper;
import de.teamlapen.vampirism.common.core.ModFactions;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

final class MilitiaGroup {

    private static final Map<ServerLevel, Map<Key, MilitiaGroup>> GROUPS = new WeakHashMap<>();

    private static final int MEMBER_TIMEOUT = 40;
    private static final int FORGET_TICKS = 400;
    private static final int SCAN_INTERVAL = 10;
    private static final int SIGHTING_MEMORY = 200;
    private static final int SWEEP_TIMEOUT = 600;
    private static final double SIGHT_RANGE = 24.0D;
    private static final double AREA_MARGIN = 16.0D;
    private static final double ESCORT_RADIUS = 6.0D;
    private static final double LONE_PENALTY = 12.0D;
    private static final double SWITCH_GAIN = 4.0D;
    private static final double SWEEP_ARRIVAL = 4.0D;

    private final Key key;
    private final Map<UUID, Member> members = new HashMap<>();
    private final Map<LivingEntity, Long> known = new WeakHashMap<>();
    private List<LivingEntity> enemies = List.of();
    private @Nullable LivingEntity target;
    private @Nullable Vec3 sweepPoint;
    private long sweepUntil;
    private long lastUpdate = Long.MIN_VALUE;
    private long nextScan;
    private long lastUsed;

    private MilitiaGroup(Key key) {
        this.key = key;
    }

    static MilitiaGroup of(ServerLevel level, BlockPos totem, Holder<? extends IFaction<?>> side) {
        long now = level.getGameTime();
        Map<Key, MilitiaGroup> groups = GROUPS.computeIfAbsent(level, _ -> new HashMap<>());
        groups.values().removeIf(group -> now - group.lastUsed > FORGET_TICKS);
        MilitiaGroup group = groups.computeIfAbsent(new Key(totem.immutable(), IFaction.is(side, ModFactions.HUNTER)), MilitiaGroup::new);
        group.lastUsed = now;
        return group;
    }

    void join(Villager villager, long now) {
        this.members.put(villager.getUUID(), new Member(villager, now));
    }

    void update(ServerLevel level, AABB area, long now) {
        if (this.lastUpdate == now) return;
        this.lastUpdate = now;
        this.members.values().removeIf(member -> now - member.seen > MEMBER_TIMEOUT || !member.villager.isAlive());
        this.known.entrySet().removeIf(entry -> !entry.getKey().isAlive() || now - entry.getValue() > SIGHTING_MEMORY);
        if (now < this.nextScan) return;
        this.nextScan = now + SCAN_INTERVAL;
        this.enemies = level.getEntitiesOfClass(LivingEntity.class, area.inflate(AREA_MARGIN), this::isEnemy);
        for (LivingEntity enemy : this.enemies) {
            for (Member member : this.members.values()) {
                if (member.villager.distanceTo(enemy) <= SIGHT_RANGE && member.villager.getSensing().hasLineOfSight(enemy)) {
                    this.known.put(enemy, now);
                    break;
                }
            }
        }
        chooseTarget();
        if (this.target == null) updateSweep(level, area, now);
    }

    @Nullable LivingEntity target() {
        return this.target != null && this.target.isAlive() ? this.target : null;
    }

    boolean isEnemy(LivingEntity entity) {
        if (!entity.isAlive() || entity.isSpectator() || entity instanceof Player player && player.isCreative()) return false;
        Holder<? extends IFaction<?>> enemy = this.key.hunterSide ? ModFactions.VAMPIRE : ModFactions.HUNTER;
        return IFaction.is(IFactionHelper.get().getFaction(entity), enemy);
    }

    @Nullable Vec3 rallyPoint(Villager villager) {
        if (this.members.size() > 1) {
            Vec3 center = center();
            if (villager.position().distanceTo(center) > ESCORT_RADIUS) return center;
        }
        return this.sweepPoint;
    }

    int size() {
        return this.members.size();
    }

    private void chooseTarget() {
        if (this.known.isEmpty()) {
            this.target = null;
            return;
        }
        Vec3 center = center();
        LivingEntity best = null;
        double bestScore = Double.MAX_VALUE;
        double currentScore = Double.MAX_VALUE;
        for (LivingEntity enemy : this.known.keySet()) {
            double score = score(enemy, center);
            if (enemy == this.target) currentScore = score;
            if (score < bestScore) {
                bestScore = score;
                best = enemy;
            }
        }
        if (this.target == null || !this.known.containsKey(this.target) || bestScore + SWITCH_GAIN < currentScore) this.target = best;
    }

    private double score(LivingEntity enemy, Vec3 center) {
        int escorts = 0;
        for (LivingEntity other : this.enemies) {
            if (other != enemy && other.distanceTo(enemy) <= ESCORT_RADIUS) escorts++;
        }
        return enemy.position().distanceTo(center) + escorts * LONE_PENALTY;
    }

    private void updateSweep(ServerLevel level, AABB area, long now) {
        Vec3 center = center();
        if (this.sweepPoint != null && now < this.sweepUntil && horizontalDistance(center, this.sweepPoint) > SWEEP_ARRIVAL) return;
        Villager any = this.members.values().iterator().hasNext() ? this.members.values().iterator().next().villager : null;
        if (any == null) return;
        double x = Mth.lerp(any.getRandom().nextDouble(), area.minX, area.maxX);
        double z = Mth.lerp(any.getRandom().nextDouble(), area.minZ, area.maxZ);
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(x), Mth.floor(z));
        this.sweepPoint = new Vec3(x, y, z);
        this.sweepUntil = now + SWEEP_TIMEOUT;
    }

    private Vec3 center() {
        List<Vec3> positions = new ArrayList<>();
        for (Member member : this.members.values()) {
            positions.add(member.villager.position());
        }
        if (positions.isEmpty()) return Vec3.ZERO;
        Vec3 sum = Vec3.ZERO;
        for (Vec3 position : positions) {
            sum = sum.add(position);
        }
        return sum.scale(1.0D / positions.size());
    }

    private static double horizontalDistance(Vec3 a, Vec3 b) {
        double dx = a.x - b.x;
        double dz = a.z - b.z;
        return Math.sqrt(dx * dx + dz * dz);
    }

    private record Key(BlockPos totem, boolean hunterSide) {
    }

    private record Member(Villager villager, long seen) {
    }
}
