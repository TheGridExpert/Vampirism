package de.teamlapen.vampirism.common.world.entity.hunter.squad.retreat;

import de.teamlapen.vampirism.common.world.entity.ai.navigation.HunterPathNavigation;
import de.teamlapen.vampirism.common.world.entity.ai.navigation.ThreatField;
import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import de.teamlapen.vampirism.common.world.entity.hunter.HunterPost;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.SquadContext;
import de.teamlapen.vampirism.common.world.entity.hunter.village.HunterVillageCapture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public class RallyPlanner {

    private static final double MAX_HOME_DISTANCE = 64.0D;
    private static final double HOME_MAX_DEVIATION = 100.0D;
    private static final double RELOCATION_MAX_DEVIATION = 60.0D;
    private static final double HOME_BONUS = 12.0D;
    private static final double TRAIL_BONUS = 8.0D;
    private static final double VILLAGE_RALLY_MARGIN = 8.0D;
    private static final double DEVIATION_PENALTY = 0.05D;
    private static final double[] FAN_ANGLES = {0.0D, 30.0D, -30.0D, 60.0D, -60.0D, 90.0D, -90.0D};
    private static final int PROBES_PER_CYCLE = 3;
    private static final float PROBE_SCALE = 1.5F;
    private static final int PROBE_REACH = 2;

    private final List<Candidate> candidates;
    private final List<LivingEntity> threats;
    private int next;
    private @Nullable Candidate bestPartial;
    private double bestPartialGap = Double.MAX_VALUE;
    private @Nullable Candidate result;

    private RallyPlanner(List<Candidate> candidates, List<LivingEntity> threats) {
        this.candidates = candidates;
        this.threats = threats;
    }

    public static RallyPlanner start(SquadContext context, Vec3 origin, Vec3 threatCenter, List<LivingEntity> threats, double distance, boolean relocation, LeaderTrail trail, ForbiddenZones zones, long now) {
        Vec3 rear = horizontalDirection(threatCenter, origin, context.front().reverse());
        double maxDeviation = relocation ? RELOCATION_MAX_DEVIATION : HOME_MAX_DEVIATION;
        Vec3 squadCenter = context.squadCenter();
        List<Candidate> found = new ArrayList<>();

        Hunter leader = context.squad().leader();
        HunterVillageCapture village = leader != null && leader.getVillageCapture().isActive() ? leader.getVillageCapture() : null;
        GlobalPos home =leader != null ? leader.getBrain().getMemory(MemoryModuleType.HOME).orElse(null) : null;
        List<Vec3> homes = new ArrayList<>();
        if (home != null && home.dimension() == context.level().dimension()) homes.add(Vec3.atBottomCenterOf(home.pos()));
        HunterPost post = context.squad().post();
        if (post != null) homes.add(Vec3.atBottomCenterOf(post.center()));
        for (Vec3 pos : homes) {
            if (pos.distanceTo(squadCenter) < MAX_HOME_DISTANCE && deviation(rear, origin, pos) <= maxDeviation) {
                found.add(new Candidate(context.findSafeGround(pos, pos.y), 0.0D, Source.HOME));
            }
        }

        double squadClearance = clearance(squadCenter, threats);
        for (Vec3 point : trail.newestFirst()) {
            if (point.distanceTo(threatCenter) <= distance || clearance(point, threats) < squadClearance) continue;
            if (relocation && deviation(rear, origin, point) > RELOCATION_MAX_DEVIATION) continue;
            found.add(new Candidate(point, 0.0D, Source.TRAIL));
            break;
        }

        for (double angle : FAN_ANGLES) {
            if (Math.abs(angle) > maxDeviation) continue;
            double radians = Math.toRadians(angle);
            Vec3 direction = new Vec3(rear.x * Math.cos(radians) - rear.z * Math.sin(radians), 0.0D, rear.x * Math.sin(radians) + rear.z * Math.cos(radians));
            found.add(new Candidate(context.findSafeGround(origin.add(direction.scale(distance)), origin.y), 0.0D, Source.FAN));
        }

        List<Candidate> scored = new ArrayList<>();
        for (Candidate candidate : found) {
            Vec3 pos = candidate.position();
            if (zones.contains(pos, now)) continue;
            if (village != null && !village.containsHorizontally(pos, VILLAGE_RALLY_MARGIN)) continue;
            double squadDistance = squadCenter.distanceTo(pos);
            if (threats.stream().anyMatch(threat -> threat.position().distanceTo(pos) < squadDistance)) continue;
            double bonus = switch (candidate.source()) {
                case HOME -> HOME_BONUS;
                case TRAIL -> TRAIL_BONUS;
                case FAN -> 0.0D;
            };
            double score = Math.min(clearance(pos, threats), 2.0D * distance) - DEVIATION_PENALTY * deviation(rear, origin, pos) + bonus;
            scored.add(new Candidate(pos, score, candidate.source()));
        }
        scored.sort(Comparator.comparingDouble(Candidate::score).reversed());
        return new RallyPlanner(scored, threats);
    }

    public void probe(Hunter leader, ThreatField field) {
        if (this.result != null || !(leader.getNavigation() instanceof HunterPathNavigation navigation)) return;
        double leaderClearance = clearance(leader.position(), this.threats);
        for (int probes = 0; probes < PROBES_PER_CYCLE && this.next < this.candidates.size(); probes++) {
            Candidate candidate = this.candidates.get(this.next++);
            HunterPathNavigation.Probe probe = navigation.probe(BlockPos.containing(candidate.position()), PROBE_REACH, PROBE_SCALE, field);
            if (probe.reached()) {
                this.result = candidate;
                return;
            }
            BlockPos end = probe.end();
            if (end == null) continue;
            Vec3 endPos = Vec3.atBottomCenterOf(end);
            double gap = endPos.distanceTo(candidate.position());
            if (clearance(endPos, this.threats) > leaderClearance && gap < this.bestPartialGap) {
                this.bestPartialGap = gap;
                this.bestPartial = candidate;
            }
        }
        if (this.next >= this.candidates.size() && this.result == null) this.result = this.bestPartial;
    }

    public @Nullable Candidate result() {
        return this.result;
    }

    public boolean isExhausted() {
        return this.result == null && this.next >= this.candidates.size();
    }

    public @Nullable Candidate provisional() {
        if (this.result != null) return this.result;
        return this.next < this.candidates.size() ? this.candidates.get(this.next) : this.bestPartial;
    }

    public List<Candidate> candidates() {
        return this.candidates;
    }

    static double clearance(Vec3 pos, List<LivingEntity> threats) {
        double best = Double.MAX_VALUE;
        for (LivingEntity threat : threats) {
            best = Math.min(best, threat.position().distanceTo(pos));
        }
        return best;
    }

    private static double deviation(Vec3 rear, Vec3 origin, Vec3 pos) {
        Vec3 direction = new Vec3(pos.x - origin.x, 0.0D, pos.z - origin.z);
        if (direction.lengthSqr() < 1.0E-4) return 0.0D;
        double cos = Math.max(-1.0D, Math.min(1.0D, direction.normalize().dot(rear)));
        return Math.toDegrees(Math.acos(cos));
    }

    static Vec3 horizontalDirection(Vec3 from, Vec3 to, Vec3 fallback) {
        Vec3 delta = new Vec3(to.x - from.x, 0.0D, to.z - from.z);
        return delta.lengthSqr() < 1.0E-4 ? fallback : delta.normalize();
    }

    public enum Source {
        HOME, TRAIL, FAN
    }

    public record Candidate(Vec3 position, double score, Source source) {
    }
}
