package de.teamlapen.vampirism.common.world.entity.hunter.hearing;

import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import de.teamlapen.vampirism.common.world.entity.hunter.HunterPost;
import de.teamlapen.vampirism.common.world.entity.hunter.gaze.GazeInterest;
import de.teamlapen.vampirism.common.world.entity.hunter.gaze.GazeKind;
import de.teamlapen.vampirism.common.world.entity.hunter.lantern.HunterLantern;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.HunterSquad;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

public final class HearingReactions {

    private static final double WATER_LOOK_CHANCE = 0.25D;
    private static final double SIGHT_DISTANCE_SQR = 16.0D * 16.0D;
    private static final double SIGHT_ANGLE_COS = Math.cos(Math.toRadians(60.0D));
    private static final double STEPS_CHECK_DISTANCE = 12.0D;
    private static final double NEAR_HIT_DISTANCE = 3.0D;
    private static final double PATROL_MARGIN = 4.0D;
    private static final double LEADER_AREA_SQR = 16.0D * 16.0D;
    private static final double CAMP_MARGIN = 2.0D;
    private static final double POST_EXPLOSION_MARGIN = 8.0D;

    private HearingReactions() {
    }

    static void react(ServerLevel level, Hunter hunter, HunterSquad squad, HeardSource source, HeardMark mark) {
        long now = level.getGameTime();
        boolean hostile = mark.who().isHostile() || source.who().isHostile() || mark.kind() == SoundKind.HISS || mark.kind() == SoundKind.ROAR;
        hunter.getGaze().onHeard(mark.kind(), hostile, mark.emitter(), mark.estimate());
        boolean relaxed = !squad.isOnGuard(now) && !hunter.isFighting();
        boolean seen = isInSight(hunter, mark);
        boolean repelled = mark.kind() != SoundKind.EXPLOSION && mark.emitter() instanceof LivingEntity living && HunterLantern.ignores(hunter, living);
        Concern concern = repelled ? Concern.NONE : assess(squad, source, mark, relaxed, seen);
        source.raiseConcern(concern);
        if (!repelled && (concern == Concern.ALARM || raisesGuard(source, mark, relaxed))) squad.raiseGuard(now);
        look(hunter, source, mark, now, relaxed, seen, concern);
    }

    private static Concern assess(HunterSquad squad, HeardSource source, HeardMark mark, boolean relaxed, boolean seen) {
        return switch (mark.kind()) {
            case FIGHT, DEATH -> {
                Entity attacker = attackerOf(mark.emitter());
                if (attacker == null || attacker instanceof Hunter) yield Concern.NONE;
                if (mark.who() == NoiseMaker.HUNTER && !seen) yield Concern.ALARM;
                yield relaxed && mark.who() == NoiseMaker.VILLAGER ? Concern.HELP : Concern.NONE;
            }
            case STEPS -> relaxed && mark.walls() > 0 && !source.who().isFriendly() && source.hits() >= 2 && mark.distance() <= STEPS_CHECK_DISTANCE ? Concern.CHECK : Concern.NONE;
            case VOICE -> relaxed && source.who().isHostile() && isInPatrolArea(squad, source.position()) ? Concern.CHECK : Concern.NONE;
            case DOOR, BUILD -> relaxed && source.who() != NoiseMaker.HUNTER && isInPost(squad, source.position(), CAMP_MARGIN) ? Concern.CHECK : Concern.NONE;
            case EXPLOSION -> relaxed && isInPost(squad, source.position(), POST_EXPLOSION_MARGIN) ? Concern.CHECK : Concern.NONE;
            default -> Concern.NONE;
        };
    }

    private static boolean raisesGuard(HeardSource source, HeardMark mark, boolean relaxed) {
        return switch (mark.kind()) {
            case EXPLOSION, HISS, ROAR -> true;
            case VOICE -> relaxed && source.who().isHostile();
            default -> false;
        };
    }

    private static void look(Hunter hunter, HeardSource source, HeardMark mark, long now, boolean relaxed, boolean seen, Concern concern) {
        SoundKind kind = mark.kind();
        boolean quiet = kind == SoundKind.STEPS || kind == SoundKind.WATER || kind == SoundKind.DOOR || kind == SoundKind.BUILD;
        if (quiet && source.who().isFriendly()) return;
        if (seen && (kind == SoundKind.STEPS || kind == SoundKind.WATER)) return;
        if (kind == SoundKind.WATER && hunter.getRandom().nextDouble() >= WATER_LOOK_CHANCE) return;

        boolean urgent = concern == Concern.ALARM || (kind.isUrgent() && (kind != SoundKind.PROJECTILE_HIT || mark.distance() <= NEAR_HIT_DISTANCE));
        if (!source.tryNotify(hunter, now, urgent)) return;

        GazeInterest interest = mark.walls() == 0 && mark.emitter() != null && mark.who() != NoiseMaker.UNKNOWN
                ? GazeInterest.of(GazeKind.EVENT, mark.emitter()).withKey(source)
                : GazeInterest.at(GazeKind.EVENT, source.position()).withKey(source);
        hunter.getGaze().notify(interest, urgent);

        if (!relaxed && kind == SoundKind.STEPS && !seen && hunter.isRangedClass()) {
            hunter.getGaze().faceTowards(source.position());
        }
    }

    public static boolean isInSight(Hunter hunter, HeardMark mark) {
        if (mark.walls() != 0) return false;
        Vec3 toSound = mark.origin().subtract(hunter.getEyePosition());
        if (toSound.lengthSqr() > SIGHT_DISTANCE_SQR) return false;
        if (toSound.lengthSqr() < 1.0E-4D) return true;
        Vec3 view = Vec3.directionFromRotation(hunter.getXRot(), hunter.getYHeadRot());
        return view.dot(toSound.normalize()) >= SIGHT_ANGLE_COS;
    }

    private static @Nullable Entity attackerOf(@Nullable Entity victim) {
        if (!(victim instanceof LivingEntity living)) return null;
        DamageSource damage = living.getLastDamageSource();
        Entity attacker = damage != null ? damage.getEntity() : null;
        return attacker != null ? attacker : living.getKillCredit();
    }

    public static boolean isInPatrolArea(HunterSquad squad, Vec3 position) {
        HunterPost post = squad.post();
        if (post != null) return post.contains(BlockPos.containing(position), PATROL_MARGIN);
        Hunter leader = squad.leader();
        return leader != null && leader.distanceToSqr(position) <= LEADER_AREA_SQR;
    }

    private static boolean isInPost(HunterSquad squad, Vec3 position, double margin) {
        HunterPost post = squad.post();
        return post != null && post.contains(BlockPos.containing(position), margin);
    }
}
