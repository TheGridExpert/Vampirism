package de.teamlapen.vampirism.common.world.entity.hunter.hearing;

import de.teamlapen.vampirism.common.core.ModMemoryTypes;
import de.teamlapen.vampirism.common.util.Helper;
import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import de.teamlapen.vampirism.common.world.entity.hunter.gaze.GazeInterest;
import de.teamlapen.vampirism.common.world.entity.hunter.gaze.GazeKind;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.HunterSquad;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.LostThreats;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.SquadContext;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.SquadOrder;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.schedule.Activity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

public class NoiseCheck {

    private static final int MIN_LOOK_TICKS = 20;
    private static final int MAX_LOOK_TICKS = 40;
    private static final int GO_TIMEOUT = 400;
    private static final int MIN_SEARCH_TICKS = 100;
    private static final int MAX_SEARCH_TICKS = 200;
    private static final int MIN_GLANCES = 2;
    private static final int MAX_GLANCES = 3;
    private static final int MIN_DASHES = 1;
    private static final int MAX_DASHES = 2;
    private static final int STALE_TICKS = 100;
    private static final int FRESH_TICKS = 40;
    private static final double APPROACH_OFFSET = 2.5D;
    private static final double COVER_OFFSET = 5.0D;
    private static final double ARRIVAL_DISTANCE = 2.0D;
    private static final double SEARCH_RADIUS = 5.0D;
    private static final double FOUND_RANGE = 8.0D;
    private static final double FOUND_STAND_OFF = 2.5D;
    private static final double ALARM_RING = 3.5D;
    private static final double ALARM_SPACING = 2.0D;
    private static final double SIGHT_RANGE_SQR = 16.0D * 16.0D;
    private static final double BOUND_STEP = 8.0D;
    private static final int BOUND_TIMEOUT = 100;
    private static final int BOUNDING_TIMEOUT_FACTOR = 2;

    public enum Phase {
        LOOK, GO, SEARCH
    }

    private final HunterSquad squad;
    private @Nullable Check check;

    public NoiseCheck(HunterSquad squad) {
        this.squad = squad;
    }

    public boolean isActive() {
        return this.check != null;
    }

    public void plan(SquadContext context) {
        long now = context.level().getGameTime();
        if (this.check != null && shouldAbort(context)) finish(now);
        if (this.check == null) {
            if (context.hasThreats() || this.squad.isRetreating()) return;
            HeardSource candidate = pickCandidate(context, now);
            LivingEntity quarry = candidate == null || candidate.concern() != Concern.ALARM ? pickQuarry(context, now) : null;
            if (quarry != null) {
                startHunt(context, quarry, now);
            } else if (candidate != null) {
                start(context, candidate, now);
            }
            if (this.check == null) return;
        }
        if (!advance(context, now)) return;
        issueOrders(context, now);
    }

    private boolean shouldAbort(SquadContext context) {
        Check check = this.check;
        if (check == null) return false;
        if (context.hasThreats() || this.squad.isRetreating()) return true;
        if (check.quarry != null && (!check.quarry.isAlive() || check.quarry.isRemoved())) return true;
        if (!isAvailable(check.lead) || (check.phase != Phase.LOOK && !context.isFree(check.lead))) return true;
        if (check.cover != null && !isAvailable(check.cover)) check.cover = null;
        check.followers.removeIf(follower -> !isAvailable(follower));
        return false;
    }

    private boolean isAvailable(Hunter hunter) {
        return hunter.isAlive() && !hunter.isRemoved() && this.squad.members().contains(hunter) && hunter.isRelaxed()
                && hunter.getBrain().isActive(Activity.IDLE) && !hunter.getBrain().hasMemoryValue(ModMemoryTypes.WOUNDED.get());
    }

    private @Nullable HeardSource pickCandidate(SquadContext context, long now) {
        HeardSounds sounds = this.squad.heardSounds();
        Vec3 center = context.squadCenter();
        return sounds.sources().stream()
                .filter(source -> source.concern() != Concern.NONE && !source.isHandled())
                .filter(source -> now - source.lastTime() <= STALE_TICKS && !sounds.isChecked(source.position(), now))
                .max(Comparator.<HeardSource>comparingInt(source -> source.concern().ordinal()).thenComparingDouble(source -> -source.position().distanceToSqr(center)))
                .orElse(null);
    }

    private @Nullable LivingEntity pickQuarry(SquadContext context, long now) {
        if (this.squad.retreat().isResting(now)) return null;
        return this.squad.lostThreats().pick(context, now);
    }

    private void startHunt(SquadContext context, LivingEntity quarry, long now) {
        LostThreats.Sighting sighting = this.squad.lostThreats().get(quarry);
        if (sighting == null) return;
        List<Hunter> followers = new ArrayList<>(context.freeMembers(this::isAvailable));
        Vec3 point = sighting.position();
        Hunter lead = nearest(followers, point, Hunter::isMeleeClass);
        if (lead == null) lead = nearest(followers, point, _ -> true);
        if (lead == null) return;
        followers.remove(lead);
        this.squad.lostThreats().markSearched(quarry);
        Check check = new Check(null, quarry, Concern.ALARM, point, lead, null, followers, true);
        check.phase = Phase.GO;
        check.phaseEnd = now + goTimeout(Concern.ALARM);
        this.check = check;
    }

    private void start(SquadContext context, HeardSource source, long now) {
        source.markHandled();
        Concern concern = source.concern();
        boolean hostile = source.isHostile() || concern.isUrgent() || source.kind() == SoundKind.FIGHT || source.kind() == SoundKind.DEATH || source.kind() == SoundKind.EXPLOSION;
        Vec3 point = source.position();
        Hunter lead;
        Hunter cover = null;
        List<Hunter> followers = new ArrayList<>();
        if (concern == Concern.ALARM) {
            followers.addAll(context.freeMembers(this::isAvailable));
            lead = nearest(followers, point, Hunter::isMeleeClass);
            if (lead == null) lead = nearest(followers, point, _ -> true);
            if (lead == null) return;
            followers.remove(lead);
        } else {
            List<Hunter> free = context.freeMembers(this::isAvailable);
            if (free.size() > 1) free.remove(this.squad.leader());
            lead = nearest(free, point, Hunter::isMeleeClass);
            if (lead == null) lead = nearest(free, point, _ -> true);
            if (lead == null) return;
            if (hostile) {
                Hunter finalLead = lead;
                cover = nearest(context.freeMembers(this::isAvailable), point, hunter -> hunter != finalLead && hunter.isRangedClass());
            }
        }

        RandomSource random = context.level().getRandom();
        boolean skipLook = concern.isUrgent();
        Check check = new Check(source, null, concern, point, lead, cover, followers, hostile);
        check.phase = skipLook ? Phase.GO : Phase.LOOK;
        check.phaseEnd = skipLook ? now + goTimeout(concern) : now + Mth.nextInt(random, MIN_LOOK_TICKS, MAX_LOOK_TICKS);
        this.check = check;
    }

    private static int goTimeout(Concern concern) {
        return concern == Concern.ALARM ? GO_TIMEOUT * BOUNDING_TIMEOUT_FACTOR : GO_TIMEOUT;
    }

    private static @Nullable Hunter nearest(List<Hunter> hunters, Vec3 point, Predicate<Hunter> filter) {
        Hunter best = null;
        double bestDistance = Double.MAX_VALUE;
        for (Hunter hunter : hunters) {
            if (!filter.test(hunter)) continue;
            double distance = hunter.distanceToSqr(point);
            if (distance < bestDistance) {
                bestDistance = distance;
                best = hunter;
            }
        }
        return best;
    }

    private boolean advance(SquadContext context, long now) {
        Check check = this.check;
        if (check == null) return false;
        HeardSource source = check.source;
        if (source != null && check.phase != Phase.SEARCH && (source.who().isFriendly() || isHarmlessInSight(source, check))) {
            finish(now);
            return false;
        }
        switch (check.phase) {
            case LOOK -> {
                if (source != null) check.point = source.position();
                if (now >= check.phaseEnd) {
                    check.phase = Phase.GO;
                    check.phaseEnd = now + goTimeout(check.concern);
                }
            }
            case GO -> {
                if (source != null && now - source.lastTime() <= FRESH_TICKS) check.point = source.position();
                if (check.approach != null && check.lead.position().distanceTo(check.approach) <= ARRIVAL_DISTANCE) {
                    startSearch(context, check, now);
                } else if (now >= check.phaseEnd) {
                    finish(now);
                    return false;
                }
            }
            case SEARCH -> {
                if (check.found == null && source != null) check.found = findPlayer(context, check);
                RandomSource random = context.level().getRandom();
                if (!check.glances.isEmpty() && check.glances.getFirst() <= now) {
                    check.glances.removeFirst();
                    Vec3 glance = around(check.point, random);
                    check.lead.getGaze().notify(GazeInterest.at(GazeKind.EVENT, glance), true);
                    if (check.cover != null) check.cover.getGaze().notify(GazeInterest.at(GazeKind.EVENT, glance), true);
                }
                if (check.found == null && !check.dashes.isEmpty() && check.dashes.getFirst() <= now) {
                    check.dashes.removeFirst();
                    check.searchSpot = context.findSafeGround(around(check.point, random), check.point.y);
                }
                if (now >= check.phaseEnd) {
                    finish(now);
                    return false;
                }
            }
        }
        return true;
    }

    private static boolean isHarmlessInSight(HeardSource source, Check check) {
        Entity emitter = source.emitter();
        if (emitter == null || !emitter.isAlive() || !NoiseMaker.of(emitter).isFriendly()) return false;
        return check.lead.distanceToSqr(emitter) <= SIGHT_RANGE_SQR && check.lead.hasLineOfSight(emitter);
    }

    private void startSearch(SquadContext context, Check check, long now) {
        RandomSource random = context.level().getRandom();
        int duration = Mth.nextInt(random, MIN_SEARCH_TICKS, MAX_SEARCH_TICKS);
        check.phase = Phase.SEARCH;
        check.phaseEnd = now + duration;
        check.glances.clear();
        check.dashes.clear();
        int glances = Mth.nextInt(random, MIN_GLANCES, MAX_GLANCES);
        for (int i = 0; i < glances; i++) {
            check.glances.add(now + (long) duration * i / glances);
        }
        int dashes = Mth.nextInt(random, MIN_DASHES, MAX_DASHES);
        for (int i = 0; i < dashes; i++) {
            check.dashes.add(now + (long) duration * (i + 1) / (dashes + 1));
        }
    }

    private static Vec3 around(Vec3 point, RandomSource random) {
        double angle = random.nextDouble() * Math.PI * 2.0D;
        double radius = SEARCH_RADIUS * Math.sqrt(random.nextDouble());
        return point.add(Math.cos(angle) * radius, 0.0D, Math.sin(angle) * radius);
    }

    private static @Nullable Player findPlayer(SquadContext context, Check check) {
        AABB area = AABB.ofSize(check.point, FOUND_RANGE * 2.0D, FOUND_RANGE, FOUND_RANGE * 2.0D);
        return context.level().getEntitiesOfClass(Player.class, area, player -> !player.isSpectator() && !Helper.isVampire(player) && !Helper.isHunter(player) && check.lead.hasLineOfSight(player)).stream()
                .min(Comparator.comparingDouble(player -> player.distanceToSqr(check.lead)))
                .orElse(null);
    }

    private void issueOrders(SquadContext context, long now) {
        Check check = this.check;
        if (check == null || check.phase == Phase.LOOK) return;

        Vec3 direction = horizontal(check.point.subtract(check.lead.position()));
        if (direction == null) direction = horizontal(check.point.subtract(context.squadCenter()));
        if (direction == null) direction = context.front();
        if (check.phase == Phase.GO || check.approach == null) {
            check.approach = context.findSafeGround(check.point.subtract(direction.scale(APPROACH_OFFSET)), check.point.y);
            check.coverSpot = check.cover != null ? context.findSafeGround(check.approach.subtract(direction.scale(COVER_OFFSET)), check.approach.y) : null;
        }

        if (check.phase == Phase.GO && check.concern == Concern.ALARM) {
            issueBounds(context, check, direction, now);
            return;
        }

        SquadOrder lead = context.claimOrder(check.lead);
        if (check.phase == Phase.SEARCH && check.found != null) {
            Vec3 toPlayer = horizontal(check.found.position().subtract(check.lead.position()));
            Vec3 stand = toPlayer != null ? check.found.position().subtract(toPlayer.scale(FOUND_STAND_OFF)) : check.lead.position();
            lead.position(context.findSafeGround(stand, check.found.getY())).facing(check.found.getEyePosition());
        } else if (check.phase == Phase.SEARCH && check.searchSpot != null) {
            lead.position(check.searchSpot).facing(check.point).hurry();
        } else {
            lead.position(check.approach).facing(check.point);
            if (check.hostile || check.concern.isUrgent()) lead.hurry();
        }
        if (check.hostile) lead.weaponsReady();
        if (check.phase == Phase.GO) check.lead.getGaze().notify(GazeInterest.at(GazeKind.EVENT, check.point).withKey(check), false);

        if (check.cover != null && check.coverSpot != null && context.isFree(check.cover)) {
            SquadOrder cover = context.claimOrder(check.cover).position(check.coverSpot).facing(check.point).weaponsReady();
            if (check.phase == Phase.GO && check.hostile) cover.hurry();
        }

        for (int i = 0; i < check.followers.size(); i++) {
            Hunter follower = check.followers.get(i);
            if (!context.isFree(follower)) continue;
            SquadOrder order = context.claimOrder(follower).position(ringSpot(context, check, direction, i)).facing(check.point).weaponsReady();
            if (check.phase == Phase.GO) order.hurry();
        }
    }

    private static Vec3 ringSpot(SquadContext context, Check check, Vec3 direction, int index) {
        Vec3 side = new Vec3(-direction.z, 0.0D, direction.x);
        double offset = (index - (check.followers.size() - 1) / 2.0D) * ALARM_SPACING;
        Vec3 spot = check.point.subtract(direction.scale(ALARM_RING)).add(side.scale(offset));
        return context.findSafeGround(spot, check.point.y);
    }

    private void issueBounds(SquadContext context, Check check, Vec3 direction, long now) {
        Map<Hunter, Vec3> finals = new HashMap<>();
        if (check.approach != null) finals.put(check.lead, check.approach);
        for (int i = 0; i < check.followers.size(); i++) {
            finals.put(check.followers.get(i), ringSpot(context, check, direction, i));
        }
        List<Hunter> wingA = new ArrayList<>();
        List<Hunter> wingB = new ArrayList<>();
        wingA.add(check.lead);
        for (int i = 0; i < check.followers.size(); i++) {
            (i % 2 == 1 ? wingA : wingB).add(check.followers.get(i));
        }
        if (check.boundStart < 0L) {
            check.boundStart = now;
            check.movingA = true;
        }

        List<Hunter> moving = check.movingA ? wingA : wingB;
        List<Hunter> holding = check.movingA ? wingB : wingA;
        boolean arrived = moving.stream().allMatch(hunter -> isAt(hunter, check.bounds.get(hunter)));
        boolean holdersDone = holding.stream().allMatch(hunter -> isAt(hunter, finals.get(hunter)));
        if (arrived || now - check.boundStart >= BOUND_TIMEOUT) {
            if (!holding.isEmpty() && !holdersDone) {
                check.movingA = !check.movingA;
                check.boundStart = now;
                for (Hunter hunter : moving) {
                    check.holds.put(hunter, hunter.position());
                    check.bounds.remove(hunter);
                }
                List<Hunter> swap = moving;
                moving = holding;
                holding = swap;
            } else if (arrived) {
                check.boundStart = now;
                for (Hunter hunter : moving) check.bounds.remove(hunter);
            }
        }

        for (Hunter hunter : moving) {
            Vec3 target = finals.get(hunter);
            if (target == null || !context.isFree(hunter)) continue;
            Vec3 bound = check.bounds.computeIfAbsent(hunter, _ -> boundTowards(context, hunter, target));
            context.claimOrder(hunter).position(bound).facing(check.point).weaponsReady().hurry();
            if (hunter == check.lead) hunter.getGaze().notify(GazeInterest.at(GazeKind.EVENT, check.point).withKey(check), false);
        }
        for (Hunter hunter : holding) {
            if (!context.isFree(hunter)) continue;
            Vec3 hold = check.holds.computeIfAbsent(hunter, Hunter::position);
            context.claimOrder(hunter).position(hold).facing(check.point).weaponsReady();
        }
    }

    private static Vec3 boundTowards(SquadContext context, Hunter hunter, Vec3 target) {
        Vec3 offset = target.subtract(hunter.position());
        if (offset.horizontalDistance() <= BOUND_STEP) return target;
        Vec3 step = new Vec3(offset.x, 0.0D, offset.z).normalize().scale(BOUND_STEP);
        return context.findSafeGround(hunter.position().add(step), hunter.getY());
    }

    private static boolean isAt(Hunter hunter, @Nullable Vec3 spot) {
        return spot != null && hunter.position().distanceTo(spot) <= ARRIVAL_DISTANCE;
    }

    private static @Nullable Vec3 horizontal(Vec3 vector) {
        Vec3 flat = new Vec3(vector.x, 0.0D, vector.z);
        return flat.lengthSqr() < 1.0E-4D ? null : flat.normalize();
    }

    private void finish(long now) {
        Check check = this.check;
        if (check == null) return;
        if (check.phase != Phase.LOOK) this.squad.heardSounds().markChecked(check.point, now);
        this.check = null;
    }

    public @Nullable Check check() {
        return this.check;
    }

    public static class Check {

        private final @Nullable HeardSource source;
        private final @Nullable LivingEntity quarry;
        private final Concern concern;
        private final Hunter lead;
        private @Nullable Hunter cover;
        private final List<Hunter> followers;
        private final boolean hostile;
        private final List<Long> glances = new ArrayList<>();
        private final List<Long> dashes = new ArrayList<>();
        private final Map<Hunter, Vec3> bounds = new HashMap<>();
        private final Map<Hunter, Vec3> holds = new HashMap<>();
        private boolean movingA = true;
        private long boundStart = -1L;
        private Vec3 point;
        private Phase phase = Phase.LOOK;
        private long phaseEnd;
        private @Nullable Vec3 approach;
        private @Nullable Vec3 coverSpot;
        private @Nullable Vec3 searchSpot;
        private @Nullable Player found;

        private Check(@Nullable HeardSource source, @Nullable LivingEntity quarry, Concern concern, Vec3 point, Hunter lead, @Nullable Hunter cover, List<Hunter> followers, boolean hostile) {
            this.source = source;
            this.quarry = quarry;
            this.concern = concern;
            this.point = point;
            this.lead = lead;
            this.cover = cover;
            this.followers = followers;
            this.hostile = hostile;
        }

        public @Nullable HeardSource source() {
            return this.source;
        }

        public @Nullable LivingEntity quarry() {
            return this.quarry;
        }

        public Concern concern() {
            return this.concern;
        }

        public Phase phase() {
            return this.phase;
        }

        public long phaseEnd() {
            return this.phaseEnd;
        }

        public Vec3 point() {
            return this.point;
        }

        public Hunter lead() {
            return this.lead;
        }

        public @Nullable Hunter cover() {
            return this.cover;
        }

        public List<Hunter> followers() {
            return this.followers;
        }

        public @Nullable Vec3 approach() {
            return this.approach;
        }

        public @Nullable Vec3 coverSpot() {
            return this.coverSpot;
        }

        public @Nullable Vec3 searchSpot() {
            return this.searchSpot;
        }

        public @Nullable Player found() {
            return this.found;
        }
    }
}
