package de.teamlapen.vampirism.common.world.entity.hunter.village;

import de.teamlapen.faction.api.event.FactionVillageEvent;
import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import de.teamlapen.vampirism.common.world.entity.hunter.HunterPost;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.HunterSquad;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class HunterDeparture {

    private static final double MEAN_STAY_DAYS = 1.0D;
    private static final double STAY_SPREAD_DAYS = 0.4D;
    private static final double MIN_STAY_DAYS = 0.7D;
    private static final double MAX_STAY_DAYS = 2.0D;
    private static final int DAY_TICKS = 24000;
    private static final int MIN_GARRISON = 2;
    private static final double RAID_REACH = 64.0D;
    private static final double EXIT_DISTANCE = 72.0D;
    private static final double PLAYER_AVOIDANCE = 0.7D;
    private static final double PLAYER_SEARCH_DISTANCE = 128.0D;
    private static final double VANISH_PLAYER_DISTANCE = 48.0D;
    private static final double VANISH_SIGHT_DISTANCE = 128.0D;
    private static final int CHECK_INTERVAL = 20;

    private final Hunter hunter;
    private long departAt = -1L;
    private @Nullable BlockPos exit;
    private boolean released;

    public HunterDeparture(Hunter hunter) {
        this.hunter = hunter;
    }

    public static void assignGarrison(FactionVillageEvent.UpdateCreaturesOnCaptureFinishEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        AABB village = event.getVillageArea();
        List<Hunter> hunters = new ArrayList<>(level.getEntitiesOfClass(Hunter.class, village.inflate(RAID_REACH), hunter -> hunter.isAlive() && !hunter.getDeparture().isScheduled() && (village.contains(hunter.position()) || hunter.getVillageCapture().isActive())));
        int keep = Math.max(MIN_GARRISON, event.getTotem().getGuardCapacity());
        hunters.sort(Comparator.comparingInt(Hunter::getFactionLevel).reversed());
        HunterPost post = HunterVillageCapture.villagePost(event.getVillageAreaReduced(), event.getTotem().position());
        for (Hunter hunter : hunters.subList(0, Math.min(keep, hunters.size()))) hunter.assignPost(post.center(), post.radius());
        if (hunters.size() <= keep) return;

        Map<Object, List<Hunter>> groups = new LinkedHashMap<>();
        for (Hunter hunter : hunters.subList(keep, hunters.size())) {
            HunterSquad squad = hunter.getSquad();
            groups.computeIfAbsent(squad != null ? squad : hunter, key -> new ArrayList<>()).add(hunter);
        }

        Vec3 origin = Vec3.atBottomCenterOf(event.getTotem().position());
        long now = level.getGameTime();
        for (List<Hunter> group : groups.values()) {
            long departAt = now + stayTicks(level.getRandom());
            BlockPos exit = findExit(level, origin, group);
            for (Hunter hunter : group) hunter.getDeparture().schedule(departAt, exit);
        }
    }

    private static long stayTicks(RandomSource random) {
        double days = Mth.clamp(MEAN_STAY_DAYS + random.nextGaussian() * STAY_SPREAD_DAYS, MIN_STAY_DAYS, MAX_STAY_DAYS);
        return Math.round(days * DAY_TICKS);
    }

    private static BlockPos findExit(ServerLevel level, Vec3 origin, List<Hunter> group) {
        Vec3 center = Vec3.ZERO;
        for (Hunter hunter : group) center = center.add(hunter.position());
        center = center.scale(1.0D / group.size());
        Vec3 direction = horizontal(center.subtract(origin));
        if (direction == null) {
            double angle = level.getRandom().nextDouble() * Math.PI * 2.0D;
            direction = new Vec3(Math.cos(angle), 0.0D, Math.sin(angle));
        }
        Player player = level.getNearestPlayer(origin.x, origin.y, origin.z, PLAYER_SEARCH_DISTANCE, false);
        if (player != null) {
            Vec3 toPlayer = horizontal(player.position().subtract(origin));
            if (toPlayer != null) {
                Vec3 away = horizontal(direction.subtract(toPlayer.scale(PLAYER_AVOIDANCE)));
                if (away != null) direction = away;
            }
        }
        BlockPos column = BlockPos.containing(origin.add(direction.scale(EXIT_DISTANCE)));
        if (!level.hasChunkAt(column)) return column.atY(Mth.floor(origin.y));
        return level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
    }

    private static @Nullable Vec3 horizontal(Vec3 vector) {
        Vec3 flat = new Vec3(vector.x, 0.0D, vector.z);
        return flat.lengthSqr() < 1.0E-4D ? null : flat.normalize();
    }

    public void schedule(long departAt, BlockPos exit) {
        this.departAt = departAt;
        this.exit = exit;
        this.released = false;
    }

    public void load(long departAt, @Nullable BlockPos exit) {
        this.departAt = exit != null ? departAt : -1L;
        this.exit = exit;
    }

    public boolean isScheduled() {
        return this.departAt >= 0L;
    }

    public long departAt() {
        return this.departAt;
    }

    public @Nullable BlockPos exit() {
        return this.exit;
    }

    public boolean isDeparting() {
        return isScheduled() && this.hunter.level().getGameTime() >= this.departAt;
    }

    public @Nullable Vec3 destination() {
        return isDeparting() && this.exit != null ? Vec3.atBottomCenterOf(this.exit) : null;
    }

    public void tick(ServerLevel level) {
        if (!isDeparting() || this.hunter.tickCount % CHECK_INTERVAL != 0) return;
        if (!this.released) {
            this.released = true;
            HunterSquad squad = this.hunter.getSquad();
            if (squad != null) squad.releaseForDeparture(this.hunter);
        }
        if (canVanish(level)) this.hunter.discard();
    }

    private boolean canVanish(ServerLevel level) {
        if (this.hunter.isFighting()) return false;
        for (ServerPlayer player : level.players()) {
            if (player.isSpectator()) continue;
            double distance = player.distanceTo(this.hunter);
            if (distance < VANISH_PLAYER_DISTANCE) return false;
            if (distance < VANISH_SIGHT_DISTANCE && player.hasLineOfSight(this.hunter)) return false;
        }
        return true;
    }
}
