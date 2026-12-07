package de.teamlapen.vampirism.common.world.entity.hunter.squad.march;

import de.teamlapen.vampirism.common.world.entity.ai.navigation.HunterPathNavigation;
import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

public final class MarchFollower {

    private static final double JOIN_DISTANCE = 2.5D;
    private static final double JOINED_DISTANCE = 1.2D;
    private static final double FAR_DISTANCE = 14.0D;
    private static final double RUN_LAG = 6.0D;
    private static final double WALK_LAG = 3.0D;
    private static final double LOOKAHEAD = 1.8D;
    private static final double NEIGHBOUR_DISTANCE = 1.2D;
    private static final int NEIGHBOUR_SLOW_TICKS = 10;
    private static final double NEIGHBOUR_SLOW = 0.8D;
    private static final double LADDER_WAIT = 2.0D;
    private static final double LADDER_MARGIN = 0.5D;
    private static final double GATHER_TOLERANCE = 0.5D;
    private static final double GATHER_PRECISE = 2.0D;
    private static final double REPATH_DISTANCE_SQR = 4.0D;
    private static final int REPATH_TICKS = 20;
    private static final double MIN_TEMPO = 0.005D;
    private static final double MIN_LATERAL = 0.3D;
    private static final double END_MARGIN = 0.5D;
    private static final double MAX_BEHIND_START = 6.0D;
    private static final double[] LATERAL_STEPS = {1.0D, 0.5D};

    private MarchFollower() {
    }

    public static void tick(ServerLevel level, Hunter hunter, SquadMarch march) {
        SquadMarch.Member member = march.member(hunter);
        if (member == null) return;
        long now = level.getGameTime();
        MarchPath path = march.path();

        if (path != null) {
            MarchPath.Projection projection = path.project(hunter.position(), member.hint);
            member.hint = projection.segment();
            member.s = projection.s();
            member.across = projection.lateral();
            double slotS = march.slotS(member, now);
            member.error = slotS - projection.s();
            member.joining = projection.distance() > JOIN_DISTANCE || (member.joining && projection.distance() > JOINED_DISTANCE);
            if (member.joining) member.error = Math.max(member.error, hunter.position().distanceTo(path.pointAt(slotS)));
            member.updatedAt = now;
        }

        if (hunter.getGaze().attention().wantsToListen(now)) {
            stand(hunter, member, SquadMarch.Mode.LISTEN);
        } else if (march.isGathering()) {
            gather(hunter, march, member, path, now);
        } else if (path == null || now < member.startAt || march.state() == SquadMarch.State.FINISHED) {
            stand(hunter, member, SquadMarch.Mode.WAIT);
        } else if (member.joining) {
            join(level, hunter, march, member, path, now);
        } else {
            follow(level, hunter, march, member, path, now);
        }
    }

    public static void release(Hunter hunter, @Nullable SquadMarch march) {
        SquadMarch.Member member = march != null ? march.member(hunter) : null;
        if (member == null) return;
        stand(hunter, member, SquadMarch.Mode.WAIT);
    }

    private static void stand(Hunter hunter, SquadMarch.Member member, SquadMarch.Mode mode) {
        member.mode = mode;
        member.tempo = 0.0D;
        member.running = false;
        PathNavigation navigation = hunter.getNavigation();
        if (member.navPath != null && navigation.getPath() == member.navPath) navigation.stop();
        member.navPath = null;
        member.joinTarget = null;
    }

    private static void join(ServerLevel level, Hunter hunter, SquadMarch march, SquadMarch.Member member, MarchPath path, long now) {
        double slotS = march.slotS(member, now);
        boolean far = hunter.position().distanceTo(path.pointAt(slotS)) > FAR_DISTANCE;
        member.running = far || member.error > RUN_LAG || (member.running && member.error > WALK_LAG);
        double tempo = march.tempoFor(member, Math.max(member.error, SquadMarch.FREE_ALONG + 1.0D));
        double gait = member.running ? Hunter.RUN_SPEED : hunter.calculateGaitFor(tempo);
        double s = Math.max(Math.min(Math.min(member.s, slotS), path.length()), -MAX_BEHIND_START);
        Vec3 target = path.pointAt(s);
        if (s < 0.0D && march.findFloor(level, target, Mth.floor(target.y), hunter) == null) target = path.pointAt(0.0D);
        moveTowards(hunter, member, target, gait, now);
        member.mode = SquadMarch.Mode.JOIN;
        member.tempo = member.running ? hunter.calculateRunVelocity() : tempo;
    }

    private static void gather(Hunter hunter, SquadMarch march, SquadMarch.Member member, @Nullable MarchPath path, long now) {
        Vec3 spot = member.circle;
        if (spot == null) {
            if (path == null || hunter.position().distanceTo(path.end()) <= FAR_DISTANCE / 2.0D) {
                stand(hunter, member, SquadMarch.Mode.GATHER);
                return;
            }
            spot = path.end();
        }
        double distance = Math.sqrt(hunter.position().distanceToSqr(spot.x, hunter.getY(), spot.z));
        if (distance <= GATHER_TOLERANCE && Math.abs(hunter.getY() - spot.y) < 1.0D) {
            stand(hunter, member, SquadMarch.Mode.GATHER);
            return;
        }
        double tempo = march.baseTempo() * member.styleSpeed;
        double gait = distance > FAR_DISTANCE ? Hunter.RUN_SPEED : hunter.calculateGaitFor(tempo);
        moveTowards(hunter, member, spot, gait, now);
        if (distance < GATHER_PRECISE && hunter.getNavigation() instanceof HunterPathNavigation navigation && navigation.isFollowingPlainly() && !needsClimb(hunter, spot, navigation.getPath())) {
            hunter.getMoveControl().setWantedPosition(spot.x, spot.y, spot.z, gait);
        }
        member.mode = SquadMarch.Mode.GATHER;
        member.tempo = tempo;
    }

    private static void moveTowards(Hunter hunter, SquadMarch.Member member, Vec3 target, double gait, long now) {
        PathNavigation navigation = hunter.getNavigation();
        boolean lost = member.navPath == null || navigation.getPath() != member.navPath || navigation.isDone();
        boolean moved = member.joinTarget == null || member.joinTarget.distanceToSqr(target) > REPATH_DISTANCE_SQR;
        if ((lost || moved) && now >= member.nextJoinPath) {
            member.nextJoinPath = now + REPATH_TICKS;
            member.joinTarget = target;
            Path route = navigation.createPath(BlockPos.containing(target), 0);
            member.navPath = route != null && navigation.moveTo(route, gait) ? navigation.getPath() : null;
            member.navVersion = -1;
        }
        navigation.setSpeedModifier(gait);
    }

    private static void follow(ServerLevel level, Hunter hunter, SquadMarch march, SquadMarch.Member member, MarchPath path, long now) {
        double error = member.error;
        member.running = error > RUN_LAG || (member.running && error > WALK_LAG);
        double tempo = march.tempoFor(member, error);
        for (SquadMarch.Member other : march.members()) {
            if (other == member || Double.isNaN(other.s) || other.s <= member.s) continue;
            if (other.hunter.distanceToSqr(hunter) < NEIGHBOUR_DISTANCE * NEIGHBOUR_DISTANCE) {
                member.slowUntil = now + NEIGHBOUR_SLOW_TICKS;
                break;
            }
        }
        if (now < member.slowUntil) tempo *= NEIGHBOUR_SLOW;
        if (!member.running && tempo < MIN_TEMPO) {
            stand(hunter, member, SquadMarch.Mode.HOLD);
            return;
        }

        MarchPath.Range next = path.nextBottleneck(member.s);
        if (next != null && next.kind() == MarchPath.Kind.LADDER && member.s < next.start() && member.s >= next.start() - LADDER_WAIT - LADDER_MARGIN && isLadderBusy(march, member, next)) {
            stand(hunter, member, SquadMarch.Mode.LADDER);
            return;
        }

        PathNavigation navigation = hunter.getNavigation();
        double gait = member.running ? Hunter.RUN_SPEED : hunter.calculateGaitFor(tempo);
        boolean lost = member.navPath == null || navigation.getPath() != member.navPath || member.navVersion != march.version() || navigation.isDone();
        if (lost) {
            if (member.s >= path.length() - END_MARGIN) {
                stand(hunter, member, SquadMarch.Mode.HOLD);
                return;
            }
            Path copy = path.copyPath();
            member.navPath = navigation.moveTo(copy, gait) ? navigation.getPath() : null;
            member.navVersion = march.version();
            member.joinTarget = null;
            if (member.navPath != null) member.navPath.setNextNodeIndex(path.nextNodeIndex(member.s));
        }
        Path current = member.navPath;
        boolean plain = navigation instanceof HunterPathNavigation hunterNavigation && hunterNavigation.isFollowingPlainly();
        if (current != null && plain) {
            int wanted = path.nextNodeIndex(member.s);
            int index = current.getNextNodeIndex();
            if (wanted > index && path.isPlainBetween(index, wanted)) current.setNextNodeIndex(wanted);
        }
        navigation.setSpeedModifier(gait);
        member.mode = SquadMarch.Mode.FOLLOW;
        member.tempo = member.running ? hunter.calculateRunVelocity() : tempo;

        if (current == null || !plain || navigation.isDone()) return;
        double s = Math.min(member.s + LOOKAHEAD, path.length());
        if (next != null && next.start() > member.s) s = Math.min(s, next.start());
        double slotLateral = march.slotLateral(member, now);
        double lateral = Mth.clamp(member.across, slotLateral - SquadMarch.FREE_ACROSS, slotLateral + SquadMarch.FREE_ACROSS);
        Vec3 carrot = offsetPoint(level, march, path, s, lateral, hunter);
        if (needsClimb(hunter, carrot, current)) return;
        hunter.getMoveControl().setWantedPosition(carrot.x, carrot.y, carrot.z, gait);
    }

    private static boolean needsClimb(Hunter hunter, Vec3 point, @Nullable Path path) {
        double step = hunter.maxUpStep();
        if (point.y - hunter.getY() > step) return true;
        if (path == null || path.isDone()) return false;
        return WalkNodeEvaluator.getFloorLevel(hunter.level(), path.getNextNodePos()) - hunter.getY() > step;
    }

    private static Vec3 offsetPoint(ServerLevel level, SquadMarch march, MarchPath path, double s, double lateral, Hunter hunter) {
        Vec3 base = path.pointAt(s);
        Vec3 side = path.sideAt(s);
        int y = Mth.floor(base.y);
        for (double step : LATERAL_STEPS) {
            double offset = lateral * step;
            if (Math.abs(offset) < MIN_LATERAL) break;
            Vec3 point = base.add(side.scale(offset));
            BlockPos floor = march.findFloor(level, point, y, hunter);
            if (floor == null || march.findFloor(level, base.add(side.scale(offset * 0.5D)), y, hunter) == null) continue;
            return new Vec3(point.x, floor.getY(), point.z);
        }
        return base;
    }

    private static boolean isLadderBusy(SquadMarch march, SquadMarch.Member member, MarchPath.Range ladder) {
        for (SquadMarch.Member other : march.members()) {
            if (other == member || Double.isNaN(other.s)) continue;
            if (other.hunter.onClimbable() && other.s >= ladder.start() - LADDER_MARGIN && other.s <= ladder.end() + LADDER_MARGIN) return true;
        }
        return false;
    }
}
