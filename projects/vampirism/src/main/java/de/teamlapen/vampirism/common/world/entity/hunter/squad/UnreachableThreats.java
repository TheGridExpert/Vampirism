package de.teamlapen.vampirism.common.world.entity.hunter.squad;

import de.teamlapen.vampirism.common.world.entity.ai.navigation.HunterPathFinder;
import de.teamlapen.vampirism.common.world.entity.ai.navigation.HunterPathNavigation;
import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import de.teamlapen.vampirism.common.world.entity.hunter.brain.HunterThreats;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.monster.Blaze;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Ghast;
import net.minecraft.world.entity.monster.Witch;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class UnreachableThreats {

    private static final int[] RECHECK_INTERVALS = {40, 80, 160, 320};
    private static final int FIELD_MIN_ENTRIES = 2;
    private static final double MOVED_HORIZONTAL = 3.0D;
    private static final double MOVED_VERTICAL = 1.0D;
    private static final double GLANCE_MOVE = 1.0D;
    private static final int OBSERVE_FORGET_TICKS = 600;
    private static final int STAND_DOWN_TICKS = 1200;
    private static final int SHOT_MEMORY = 200;
    private static final int BYPASS_INTERVAL = 100;
    private static final float BYPASS_SCALE = 2.0F;
    private static final int ENEMY_PROBE_INTERVAL = 40;
    private static final double DESCENT_HORIZONTAL = 4.0D;
    private static final double DESCENT_DROP = 3.0D;
    private static final double MEET_RADIUS = 6.0D;
    private static final double FORGET_DISTANCE = 48.0D;
    private static final double HEIGHT_REASON = 1.5D;
    private static final double MOB_SHOT_RANGE = 16.0D;
    private static final double PLAYER_SHOT_RANGE = 32.0D;
    private static final double PROTECT_RANGE = 16.0D;
    private static final int ENEMY_TERRAIN_RADIUS = 2;
    private static final int PATH_TERRAIN_RADIUS = 1;
    private static final double CORRIDOR_RADIUS = 4.0D;

    private static final double OBSERVE_SHARE = 0.05D;
    private static final double GUARD_SHARE = 0.5D;
    private static final double MEET_SHARE = 0.1D;
    private static final double COVER_MOVING_SHARE = 0.2D;
    private static final double COVER_SHARE = 0.15D;
    private static final double LURE_SHARE = 0.25D;

    public enum Response {
        BYPASS, COVER, MEET, LURE, SNIPE, OBSERVE
    }

    public enum Reason {
        NO_PATH, HEIGHT, WATER, LONG_PATH
    }

    public enum Role {
        GUARD(true), LURE(true), SNIPE(true), RETURN_FIRE(true), COVER(false), WITHDRAW(false), SIEGE(false);

        private final boolean mayEngage;

        Role(boolean mayEngage) {
            this.mayEngage = mayEngage;
        }

        public boolean mayEngage() {
            return this.mayEngage;
        }
    }

    private final HunterSquad squad;
    private final Map<LivingEntity, Entry> entries = new LinkedHashMap<>();
    private final Map<LivingEntity, Long> shots = new HashMap<>();
    private long nextBypass;
    private long nextEnemyProbe;
    private boolean membersChanged;

    public UnreachableThreats(HunterSquad squad) {
        this.squad = squad;
    }

    public void tick(ServerLevel level) {
        long now = level.getGameTime();
        List<Hunter> members = this.squad.members();
        this.shots.entrySet().removeIf(shot -> now - shot.getValue() > SHOT_MEMORY || !shot.getKey().isAlive());
        this.entries.values().removeIf(entry -> isGone(level, entry, members));
        for (Entry entry : List.copyOf(this.entries.values())) {
            detectChange(level, entry, now);
            if (!entry.dormant && now >= entry.nextCheck) recheck(level, entry, now);
            if (this.entries.get(entry.enemy) == entry) updateDormancy(entry, now);
        }
        this.membersChanged = false;
    }

    public void report(Hunter hunter, LivingEntity enemy, HunterPathNavigation.Probe probe) {
        if (!(hunter.level() instanceof ServerLevel level)) return;
        if (probe.reached()) {
            this.entries.remove(enemy);
            return;
        }
        long now = level.getGameTime();
        Entry entry = this.entries.computeIfAbsent(enemy, key -> new Entry(key, now));
        update(level, entry, hunter, probe, now);
    }

    public void onBlockChanged(BlockPos pos, long now) {
        if (this.entries.isEmpty()) return;
        Vec3 center = Vec3.atCenterOf(pos);
        for (Entry entry : this.entries.values()) {
            if (isNearCorridor(center, entry.checkedFrom, entry.enemy.position())) wake(entry, now);
        }
    }

    private static boolean isNearCorridor(Vec3 point, Vec3 from, Vec3 to) {
        Vec3 line = to.subtract(from);
        double lengthSqr = line.lengthSqr();
        double along = lengthSqr < 1.0E-6D ? 0.0D : Math.clamp(point.subtract(from).dot(line) / lengthSqr, 0.0D, 1.0D);
        return point.distanceToSqr(from.add(line.scale(along))) <= CORRIDOR_RADIUS * CORRIDOR_RADIUS;
    }

    public void recordShot(LivingEntity shooter, long now) {
        this.shots.put(shooter, now);
    }

    public void onMemberJoined() {
        if (!this.entries.isEmpty()) this.membersChanged = true;
    }

    public void absorb(UnreachableThreats other) {
        other.entries.forEach(this.entries::putIfAbsent);
        other.shots.forEach((shooter, time) -> this.shots.merge(shooter, time, Math::max));
        other.entries.clear();
        this.membersChanged = true;
    }

    public boolean contains(LivingEntity enemy) {
        return this.entries.containsKey(enemy);
    }

    public boolean isEmpty() {
        return this.entries.isEmpty();
    }

    public @Nullable Entry get(LivingEntity enemy) {
        return this.entries.get(enemy);
    }

    public boolean blocks(Hunter hunter, LivingEntity enemy) {
        Entry entry = this.entries.get(enemy);
        if (entry == null) return false;
        Role role = entry.roles.get(hunter);
        return role == null || !role.mayEngage();
    }

    public List<Entry> entries() {
        return List.copyOf(this.entries.values());
    }

    public List<Entry> active() {
        List<Entry> list = new ArrayList<>();
        for (Entry entry : this.entries.values()) {
            if (!entry.dormant) list.add(entry);
        }
        return list;
    }

    public boolean hasActive(Response response) {
        for (Entry entry : this.entries.values()) {
            if (!entry.dormant && entry.response == response) return true;
        }
        return false;
    }

    public void clearRoles() {
        for (Entry entry : this.entries.values()) entry.roles.clear();
    }

    public void assign(Entry entry, Hunter hunter, Role role) {
        entry.roles.put(hunter, role);
    }

    public @Nullable Role roleOf(Hunter hunter, LivingEntity enemy) {
        Entry entry = this.entries.get(enemy);
        return entry != null ? entry.roles.get(hunter) : null;
    }

    public @Nullable Entry findRole(Hunter hunter) {
        for (Entry entry : this.entries.values()) {
            if (entry.roles.containsKey(hunter)) return entry;
        }
        return null;
    }

    public double gazeShare(Hunter hunter, Entry entry, boolean walking) {
        if (entry.dormant) return 0.0D;
        Role role = entry.roles.get(hunter);
        if (role != null) {
            return switch (role) {
                case GUARD -> GUARD_SHARE;
                case LURE -> LURE_SHARE;
                case COVER, WITHDRAW, SIEGE -> walking ? COVER_MOVING_SHARE : COVER_SHARE;
                case SNIPE, RETURN_FIRE -> 0.0D;
            };
        }
        return switch (entry.response) {
            case MEET -> MEET_SHARE;
            case COVER -> walking ? COVER_MOVING_SHARE : COVER_SHARE;
            default -> OBSERVE_SHARE;
        };
    }

    public static double shotRange(LivingEntity enemy) {
        return enemy instanceof Player ? PLAYER_SHOT_RANGE : MOB_SHOT_RANGE;
    }

    private boolean isGone(ServerLevel level, Entry entry, List<Hunter> members) {
        LivingEntity enemy = entry.enemy;
        if (!enemy.isAlive() || enemy.isRemoved() || enemy.level() != level || !enemy.canBeSeenAsEnemy()) return true;
        for (Hunter member : members) {
            if (member.distanceTo(enemy) <= FORGET_DISTANCE) return false;
        }
        return true;
    }

    private void detectChange(ServerLevel level, Entry entry, long now) {
        LivingEntity enemy = entry.enemy;
        Vec3 pos = enemy.position();
        boolean moved = pos.subtract(entry.enemyPos).horizontalDistance() > MOVED_HORIZONTAL || Math.abs(pos.y - entry.enemyPos.y) > MOVED_VERTICAL;
        boolean attacked = enemy.getLastHurtMobTimestamp() != entry.attackStamp;
        long lastShot = this.shots.getOrDefault(enemy, Long.MIN_VALUE);
        boolean shot = lastShot > entry.seenShot;
        int terrain = terrainHash(level, entry);
        boolean terrainChanged = terrain != entry.terrainHash;
        entry.attackStamp = enemy.getLastHurtMobTimestamp();
        if (shot) entry.seenShot = lastShot;

        if (moved || attacked || shot || terrainChanged) {
            wake(entry, now);
            entry.terrainHash = terrain;
        } else if (this.membersChanged && !entry.dormant) {
            entry.interval = 0;
            entry.nextCheck = Math.min(entry.nextCheck, entry.checkedAt + RECHECK_INTERVALS[0]);
        }

        if (entry.dormant) return;
        if (pos.distanceTo(entry.glancePos) > GLANCE_MOVE || attacked || shot) {
            entry.glancePos = pos;
            for (Hunter member : this.squad.members()) member.getGaze().glance(enemy);
        }
    }

    private void wake(Entry entry, long now) {
        entry.dormant = false;
        entry.interval = 0;
        entry.nextCheck = Math.min(entry.nextCheck, entry.checkedAt + RECHECK_INTERVALS[0]);
        entry.changedAt = now;
        entry.enemyPos = entry.enemy.position();
        entry.bypassTried = false;
        entry.spots.clear();
        entry.rally = null;
        for (Hunter member : this.squad.members()) member.forgetReach(entry.enemy);
    }

    private void updateDormancy(Entry entry, long now) {
        if (entry.dormant) return;
        int idle = switch (entry.response) {
            case COVER, MEET, LURE -> STAND_DOWN_TICKS;
            case SNIPE -> entry.roles.isEmpty() ? OBSERVE_FORGET_TICKS : Integer.MAX_VALUE;
            default -> OBSERVE_FORGET_TICKS;
        };
        if (now - entry.changedAt >= idle) {
            entry.dormant = true;
            entry.roles.clear();
        }
    }

    private void recheck(ServerLevel level, Entry entry, long now) {
        Hunter checker = pickChecker(entry);
        if (checker == null || !(checker.getNavigation() instanceof HunterPathNavigation navigation)) {
            entry.nextCheck = now + RECHECK_INTERVALS[entry.interval];
            return;
        }
        BlockPos target = HunterPathNavigation.standingBlock(entry.enemy);
        HunterPathNavigation.Probe probe = this.entries.size() >= FIELD_MIN_ENTRIES ? navigation.probeField(target, Hunter.REACH_RANGE) : navigation.probeShared(target, Hunter.REACH_RANGE, 1.0F);
        if (!probe.isKnown()) {
            entry.nextCheck = now + 1;
            return;
        }
        if (!probe.reached() && probe.outcome().isLong() && HunterThreats.isActiveThreat(entry.enemy) && !entry.bypassTried && now >= this.nextBypass) {
            this.nextBypass = now + BYPASS_INTERVAL;
            entry.bypassTried = true;
            probe = navigation.probeShared(target, Hunter.REACH_RANGE, BYPASS_SCALE);
        }
        if (probe.reached()) {
            this.entries.remove(entry.enemy);
            checker.forgetReach(entry.enemy);
            return;
        }
        update(level, entry, checker, probe, now);
    }

    private @Nullable Hunter pickChecker(Entry entry) {
        Hunter best = null;
        double bestScore = Double.MAX_VALUE;
        for (Hunter member : this.squad.members()) {
            double score = member.distanceTo(entry.enemy);
            if (entry.checkedBy.contains(member.getUUID())) score += 1000.0D;
            if (!member.isMeleeClass()) score += 100.0D;
            if (score < bestScore) {
                bestScore = score;
                best = member;
            }
        }
        return best;
    }

    private void update(ServerLevel level, Entry entry, Hunter checker, HunterPathNavigation.Probe probe, long now) {
        LivingEntity enemy = entry.enemy;
        entry.checkedFrom = checker.position();
        entry.checkedBy.add(checker.getUUID());
        entry.checkedAt = now;
        entry.enemyPos = enemy.position();
        entry.pathEnd = probe.end();
        entry.outcome = probe.outcome();
        entry.reason = reasonOf(probe, enemy);
        classify(level, entry, checker, now);
        entry.terrainHash = terrainHash(level, entry);
        int interval = RECHECK_INTERVALS[entry.interval];
        entry.interval = Math.min(entry.interval + 1, RECHECK_INTERVALS.length - 1);
        entry.nextCheck = now + interval;
        if (entry.response == Response.BYPASS) entry.nextCheck = Math.max(now + 1, this.nextBypass);
        if (entry.enemyProbeDeferred) entry.nextCheck = Math.min(entry.nextCheck, Math.max(now + 1, this.nextEnemyProbe));
    }

    private void classify(ServerLevel level, Entry entry, Hunter checker, long now) {
        LivingEntity enemy = entry.enemy;
        entry.descent = null;
        entry.converge = null;
        entry.enemyProbeDeferred = false;
        entry.shoots = isShooter(enemy, now);
        entry.victim = findVictim(enemy);

        if (entry.outcome.isLong() && HunterThreats.isActiveThreat(enemy) && !entry.bypassTried) {
            entry.response = Response.BYPASS;
            return;
        }
        if (entry.shoots && reachesSquad(enemy)) {
            entry.response = Response.COVER;
            return;
        }
        if (enemy instanceof Player) {
            entry.descent = entry.pathEnd != null ? entry.pathEnd : enemy.blockPosition();
            entry.response = Response.MEET;
            return;
        }
        if (entry.victim != null || targetsProtected(enemy)) {
            if (canDropTo(enemy, entry.pathEnd)) {
                entry.descent = entry.pathEnd;
                entry.response = Response.MEET;
                return;
            }
            Hunter victim = entry.victim != null ? entry.victim : checker;
            BlockPos descent = probeEnemyDescent(level, entry, victim, now);
            if (descent != null) {
                if (entry.pathEnd != null && Vec3.atBottomCenterOf(descent).subtract(Vec3.atBottomCenterOf(entry.pathEnd)).horizontalDistance() <= MEET_RADIUS) {
                    entry.descent = descent;
                    entry.response = Response.MEET;
                    return;
                }
                if (entry.victim != null) {
                    entry.converge = descent;
                    entry.response = Response.LURE;
                    return;
                }
            }
        }
        entry.response = isSnipeable(enemy) ? Response.SNIPE : Response.OBSERVE;
    }

    private static Reason reasonOf(HunterPathNavigation.Probe probe, LivingEntity enemy) {
        if (probe.outcome().isLong()) return Reason.LONG_PATH;
        if (enemy.isInWater()) return Reason.WATER;
        BlockPos end = probe.end();
        if (end != null && enemy.getY() - end.getY() > HEIGHT_REASON) return Reason.HEIGHT;
        return Reason.NO_PATH;
    }

    public boolean isShooter(LivingEntity enemy, long now) {
        if (enemy.isHolding(stack -> stack.getItem() instanceof ProjectileWeaponItem || stack.getItem() instanceof TridentItem)) return true;
        if (enemy instanceof Witch || enemy instanceof Blaze || enemy instanceof Ghast || enemy instanceof WitherBoss) return true;
        Long shot = this.shots.get(enemy);
        return shot != null && now - shot <= SHOT_MEMORY;
    }

    private boolean reachesSquad(LivingEntity enemy) {
        double range = shotRange(enemy);
        for (Hunter member : this.squad.members()) {
            if (member.distanceTo(enemy) <= range && enemy.hasLineOfSight(member)) return true;
        }
        return false;
    }

    private @Nullable Hunter findVictim(LivingEntity enemy) {
        if (enemy instanceof Mob mob && mob.getTarget() instanceof Hunter hunter && this.squad.members().contains(hunter)) return hunter;
        return null;
    }

    private boolean targetsProtected(LivingEntity enemy) {
        if (!(enemy instanceof Mob mob)) return false;
        LivingEntity target = mob.getTarget();
        if (target == null || target instanceof Enemy || target instanceof Hunter) return false;
        for (Hunter member : this.squad.members()) {
            if (member.distanceTo(target) <= PROTECT_RANGE) return true;
        }
        return false;
    }

    private static boolean canDropTo(LivingEntity enemy, @Nullable BlockPos end) {
        if (end == null) return false;
        Vec3 bottom = Vec3.atBottomCenterOf(end);
        return bottom.subtract(enemy.position()).horizontalDistance() <= DESCENT_HORIZONTAL && enemy.getY() - bottom.y <= DESCENT_DROP;
    }

    private @Nullable BlockPos probeEnemyDescent(ServerLevel level, Entry entry, Hunter victim, long now) {
        if (!(entry.enemy instanceof Mob mob) || !(mob.getNavigation() instanceof GroundPathNavigation)) return null;
        if (now < this.nextEnemyProbe) {
            entry.enemyProbeDeferred = true;
            return null;
        }
        this.nextEnemyProbe = now + ENEMY_PROBE_INTERVAL;
        Path path = new GroundPathNavigation(mob, level).createPath(victim.blockPosition(), 1);
        if (path == null || !path.canReach()) return null;
        int ground = victim.getBlockY() + 1;
        for (int i = 0; i < path.getNodeCount(); i++) {
            Node node = path.getNode(i);
            if (node.y <= ground) return node.asBlockPos();
        }
        return path.getTarget();
    }

    private static boolean isSnipeable(LivingEntity enemy) {
        return enemy instanceof Enemy && !(enemy instanceof Player) && !HunterThreats.requiresProvocation(enemy) && HunterThreats.canShoot(enemy);
    }

    private static int terrainHash(ServerLevel level, Entry entry) {
        int hash = hashArea(level, entry.enemy.blockPosition(), ENEMY_TERRAIN_RADIUS, -3, 1);
        if (entry.pathEnd != null) hash = 31 * hash + hashArea(level, entry.pathEnd, PATH_TERRAIN_RADIUS, -1, 2);
        return hash;
    }

    private static int hashArea(ServerLevel level, BlockPos center, int radius, int minDy, int maxDy) {
        if (!level.isLoaded(center)) return 0;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        int hash = 1;
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                for (int dy = minDy; dy <= maxDy; dy++) {
                    cursor.set(center.getX() + dx, center.getY() + dy, center.getZ() + dz);
                    hash = 31 * hash + Block.getId(level.getBlockState(cursor));
                }
            }
        }
        return hash;
    }

    public static final class Entry {

        private final LivingEntity enemy;
        private final long since;
        private final Set<UUID> checkedBy = new HashSet<>();
        private final Map<Hunter, Role> roles = new LinkedHashMap<>();
        private Response response = Response.OBSERVE;
        private Reason reason = Reason.NO_PATH;
        private HunterPathFinder.Outcome outcome = HunterPathFinder.Outcome.CLOSED;
        private Vec3 checkedFrom;
        private Vec3 enemyPos;
        private Vec3 glancePos;
        private @Nullable BlockPos pathEnd;
        private @Nullable BlockPos descent;
        private @Nullable BlockPos converge;
        private @Nullable Hunter victim;
        private boolean shoots;
        private boolean dormant;
        private boolean bypassTried;
        private boolean enemyProbeDeferred;
        private int interval;
        private long checkedAt;
        private long nextCheck;
        private long changedAt;
        private int attackStamp;
        private long seenShot = Long.MIN_VALUE;
        private int terrainHash;
        private final Map<Hunter, Vec3> spots = new HashMap<>();
        private @Nullable Vec3 rally;

        private Entry(LivingEntity enemy, long now) {
            this.enemy = enemy;
            this.since = now;
            this.enemyPos = enemy.position();
            this.glancePos = enemy.position();
            this.checkedFrom = enemy.position();
            this.checkedAt = now;
            this.nextCheck = now;
            this.changedAt = now;
            this.attackStamp = enemy.getLastHurtMobTimestamp();
        }

        public LivingEntity enemy() {
            return this.enemy;
        }

        public long unreachableSince() {
            return this.since;
        }

        public Response response() {
            return this.response;
        }

        public Reason reason() {
            return this.reason;
        }

        public boolean isDormant() {
            return this.dormant;
        }

        public boolean shoots() {
            return this.shoots;
        }

        public @Nullable Hunter victim() {
            return this.victim;
        }

        public @Nullable BlockPos pathEnd() {
            return this.pathEnd;
        }

        public @Nullable BlockPos descent() {
            return this.descent;
        }

        public @Nullable BlockPos converge() {
            return this.converge;
        }

        public long nextCheck() {
            return this.nextCheck;
        }

        public Vec3 checkedFrom() {
            return this.checkedFrom;
        }

        public Map<Hunter, Role> roles() {
            return this.roles;
        }

        public @Nullable Vec3 spot(Hunter hunter) {
            return this.spots.get(hunter);
        }

        public void setSpot(Hunter hunter, @Nullable Vec3 spot) {
            if (spot == null) {
                this.spots.remove(hunter);
            } else {
                this.spots.put(hunter, spot);
            }
        }

        public @Nullable Vec3 rally() {
            return this.rally;
        }

        public void setRally(@Nullable Vec3 rally) {
            this.rally = rally;
        }
    }
}
