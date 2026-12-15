package de.teamlapen.vampirism.common.world.entity.hunter.squad.retreat;

import de.teamlapen.vampirism.common.core.ModMemoryTypes;
import de.teamlapen.vampirism.common.world.entity.ai.navigation.ThreatField;
import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import de.teamlapen.vampirism.common.world.entity.hunter.brain.HunterThreats;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.HunterSquad;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.PatrolArea;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.SquadContext;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.SquadOrder;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.*;

public class SquadRetreat {

    private static final double BREAK_RATIO = 0.25D;
    private static final double RALLY_THREAT_MARGIN = 2.0D;
    private static final double ROLLING_RATIO = 0.5D;
    private static final double RECOVERED_RATIO = 0.9D;
    public static final double CONFIDENT_RATIO = 1.5D;
    private static final double FAST_SHARE = 0.9D;
    private static final double SLOW_SHARE = 0.7D;
    private static final int CONFIRM_CYCLES = 2;
    private static final double MIN_RALLY_DISTANCE = 24.0D;
    private static final double SLOT_SPACING = 2.5D;
    private static final double CORE_OFFSET = 3.0D;
    private static final double LINE_STEP = 8.0D;
    private static final double WING_OFFSET = 1.25D;
    private static final double SLOT_ARRIVAL = 2.0D;
    private static final double SQUAD_ARRIVAL = 3.0D;
    private static final long SWAP_TICKS = 100L;
    private static final long SINGLE_HOLD_TICKS = 60L;
    private static final int MIN_TWO_WINGS = 3;
    private static final double FIGHT_BACK_DISTANCE = 4.0D;
    private static final long CALM_TICKS = 100L;
    private static final long UNSEEN_TICKS = 100L;
    private static final long REST_TICKS = 600L;
    private static final int MAX_RELOCATIONS = 4;
    private static final int LEADER_STUCK_CYCLES = 3;
    private static final long ARRIVAL_GRACE = 100L;
    private static final long STUCK_TICKS = 40L;
    private static final double STUCK_DISTANCE = 2.0D;
    private static final long CORNERED_FIGHT_TICKS = 100L;
    private static final long SIDESTEP_TICKS = 60L;
    private static final double SIDESTEP_DISTANCE = 8.0D;
    private static final double PATROL_FALLBACK_RADIUS = 16.0D;
    private static final long WOUNDED_UPDATE_TICKS = 20L;
    private static final double WOUNDED_MOVE_DISTANCE = 3.0D;
    private static final double PROTECTOR_HEALTH = 0.5D;
    private static final double BEHIND_PROTECTOR = 4.0D;
    private static final double BEHIND_BACKLINE = 6.0D;

    private final HunterSquad squad;
    private final ThreatTracker tracker = new ThreatTracker();
    private final Morale morale = new Morale();
    private final LeaderTrail trail = new LeaderTrail();
    private final ForbiddenZones zones = new ForbiddenZones();
    private final Set<LivingEntity> causes = new LinkedHashSet<>();
    private final Map<Hunter, Long> lastTargeted = new HashMap<>();
    private final Map<Hunter, Vec3> slots = new HashMap<>();
    private final Map<Hunter, Stuck> stuck = new HashMap<>();
    private final Map<Hunter, WoundedPlan> woundedPlans = new HashMap<>();
    private final Map<Hunter, Hunter> protectors = new HashMap<>();
    private final Set<Hunter> knownMembers = new HashSet<>();
    private final Set<Hunter> knownWounded = new HashSet<>();
    private @Nullable Hunter knownLeader;
    private List<LivingEntity> fieldThreats = List.of();
    private List<LivingEntity> invincibleThreats = List.of();

    private Variant variant = Variant.NONE;
    private @Nullable Variant pending;
    private int pendingCycles;
    private int recoveredCycles;
    private double ratio = Double.POSITIVE_INFINITY;
    private long now;

    private @Nullable RallyPlanner planner;
    private @Nullable Vec3 rally;
    private @Nullable Vec3 lastRally;
    private Vec3 axis = new Vec3(1.0D, 0.0D, 0.0D);
    private Vec3 threatCenter = Vec3.ZERO;
    private int relocations;
    private int leaderStuckCycles;
    private long leaderArrived = Long.MIN_VALUE;

    private final Rolling rolling = new Rolling();

    private @Nullable Cornered cornered;
    private long restUntil;
    private String event = "";

    public SquadRetreat(HunterSquad squad) {
        this.squad = squad;
    }

    public void update(SquadContext context) {
        this.now = context.level().getGameTime();
        List<Hunter> members = context.members();
        Hunter leader = this.squad.leader();
        trackMembers(members, leader);
        this.morale.tick(this.now);
        if (leader != null && this.variant == Variant.NONE) this.trail.update(leader, this.now);

        List<LivingEntity> observed = new ArrayList<>(context.threats());
        observed.addAll(context.invincibleThreats());
        for (LivingEntity cause : this.causes) {
            if (!observed.contains(cause) && cause.isAlive() && cause.level() == context.level()) observed.add(cause);
        }
        for (LivingEntity threat : observed) {
            ThreatTracker.Track track = this.tracker.observe(threat, members, this.now);
            if (threat instanceof Mob mob && mob.getTarget() instanceof Hunter victim && members.contains(victim)) this.lastTargeted.put(victim, this.now);
            if (isInvincible(threat) && this.zones.isMarked(threat) && track.lastSeen() == this.now) this.zones.mark(threat, track.profile().safeRadius(), this.now);
        }
        this.morale.onThreatsKilled(this.tracker.countKilled(this.now));
        this.fieldThreats = List.copyOf(observed);
        this.invincibleThreats = List.copyOf(context.invincibleThreats());
        this.ratio = context.threats().isEmpty() ? Double.POSITIVE_INFINITY : CombatOutlook.ratio(context, this.morale.value());

        decide(context);
        if (this.variant != Variant.NONE) this.squad.raiseGuard(this.now);
    }

    private void trackMembers(List<Hunter> members, @Nullable Hunter leader) {
        for (Hunter known : this.knownMembers) {
            if (!members.contains(known) && known.isDeadOrDying()) this.morale.onMemberLost(known == this.knownLeader);
        }
        this.knownMembers.clear();
        this.knownMembers.addAll(members);
        this.knownLeader = leader;

        for (Hunter member : members) {
            if (member.isWounded() && this.knownWounded.add(member)) this.morale.onWounded();
        }
        this.knownWounded.removeIf(member -> !member.isWounded() || !members.contains(member));
        this.lastTargeted.keySet().removeIf(member -> !members.contains(member));
        this.slots.keySet().removeIf(member -> !members.contains(member));
        this.stuck.keySet().removeIf(member -> !members.contains(member));
        this.woundedPlans.keySet().removeIf(member -> !members.contains(member) || !member.isWounded());
        this.protectors.clear();
    }

    private void decide(SquadContext context) {
        List<LivingEntity> beatable = context.threats();
        List<LivingEntity> invincible = context.invincibleThreats();
        boolean invinciblePursuit = invincible.stream().anyMatch(threat -> track(threat).isPursuing());
        boolean invincibleNear = invincible.stream().anyMatch(threat -> track(threat).nearestDistance() < track(threat).profile().safeRadius());
        double squadSpeed = squadSpeed(context.members());
        boolean allSlow = !beatable.isEmpty() && beatable.stream().allMatch(threat -> this.tracker.chaseSpeed(threat) < SLOW_SHARE * squadSpeed);
        boolean breakByRatio = this.ratio < BREAK_RATIO && allSlow;
        boolean rollingByRatio = this.ratio < ROLLING_RATIO;

        if (this.cornered != null) {
            if (!tickCornered(context)) return;
        }

        if (invinciblePursuit && this.variant != Variant.BREAK) {
            enter(context, Variant.BREAK, "invincible pursues");
            return;
        }

        Variant desired = breakByRatio ? Variant.BREAK : rollingByRatio ? Variant.ROLLING : null;
        if (desired != null && desired.ordinal() > this.variant.ordinal()) {
            if (this.pending == desired) {
                this.pendingCycles++;
            } else {
                this.pending = desired;
                this.pendingCycles = 1;
            }
            if (this.pendingCycles >= CONFIRM_CYCLES) {
                enter(context, desired, desired == Variant.BREAK ? String.format(Locale.ROOT, "R %.2f, threats slow", this.ratio) : String.format(Locale.ROOT, "R %.2f", this.ratio));
                return;
            }
        } else {
            this.pending = null;
            this.pendingCycles = 0;
        }

        if (this.variant == Variant.NONE) {
            if (invincibleNear && this.pending == null) enter(context, Variant.QUIET, "invincible near");
            return;
        }

        for (LivingEntity threat : this.fieldThreats) {
            if (track(threat).isPursuing()) this.causes.add(threat);
        }

        if (this.variant == Variant.ROLLING) {
            this.recoveredCycles = this.ratio >= RECOVERED_RATIO ? this.recoveredCycles + 1 : 0;
            if (this.recoveredCycles >= CONFIRM_CYCLES) {
                finish("recovered", false);
                return;
            }
        }
        if (isOver(context)) {
            finish("threats gone", true);
            return;
        }
        updateRally(context);
    }

    private void enter(SquadContext context, Variant next, String reason) {
        boolean keepRally = this.variant != Variant.NONE && this.rally != null;
        Variant previous = this.variant;
        this.variant = next;
        this.pending = null;
        this.pendingCycles = 0;
        this.recoveredCycles = 0;
        this.event = previous.name().toLowerCase(Locale.ROOT) + " -> " + next.name().toLowerCase(Locale.ROOT) + ": " + reason;

        for (LivingEntity threat : context.threats()) {
            this.causes.add(threat);
        }
        for (LivingEntity threat : context.invincibleThreats()) {
            ThreatTracker.Track track = track(threat);
            if (track.nearestDistance() < track.profile().safeRadius() || track.isPursuing()) {
                this.causes.add(threat);
                if (next == Variant.BREAK || next == Variant.QUIET) this.zones.mark(threat, track.profile().safeRadius(), this.now);
            }
        }

        if (!keepRally) {
            this.relocations = 0;
            startRally(context, context.squadCenter(), false);
        }
        if (next == Variant.ROLLING) this.rolling.reset();
    }

    private void finish(String reason, boolean rest) {
        this.event = this.variant.name().toLowerCase(Locale.ROOT) + " ended: " + reason;
        if (rest && this.rally != null) {
            this.restUntil = this.now + REST_TICKS;
            this.squad.raiseGuard(this.now);
        }
        this.lastRally = this.rally;
        this.variant = Variant.NONE;
        this.causes.clear();
        this.planner = null;
        this.rally = null;
        this.cornered = null;
        this.rolling.reset();
        this.stuck.clear();
    }

    private boolean isOver(SquadContext context) {
        for (LivingEntity cause : this.causes) {
            if (!cause.isAlive() || cause.isRemoved() || cause.level() != context.level()) continue;
            ThreatTracker.Track track = this.tracker.get(cause);
            if (track == null) continue;
            ThreatProfile profile = track.profile();
            boolean distant = track.nearestDistance() > profile.safeRadius() && this.now - track.lastClosing() >= CALM_TICKS;
            boolean lost = this.now - track.lastSeen() >= UNSEEN_TICKS && nearestMemberDistance(context.members(), track.lastKnown()) > profile.dangerRadius();
            if (!distant && !lost) return false;
        }
        return true;
    }

    private void startRally(SquadContext context, Vec3 origin, boolean relocation) {
        List<LivingEntity> sources = this.causes.isEmpty() ? this.fieldThreats : List.copyOf(this.causes);
        this.threatCenter = averagePosition(sources, context.squadCenter());
        double distance = MIN_RALLY_DISTANCE;
        for (LivingEntity source : sources) {
            distance = Math.max(distance, this.tracker.profile(source).safeRadius());
        }
        this.planner = RallyPlanner.start(context, origin, this.threatCenter, sources, distance, relocation, this.trail, this.zones, this.now);
        this.leaderStuckCycles = 0;
        this.leaderArrived = Long.MIN_VALUE;
        adoptRally(this.planner.provisional());
    }

    private void adoptRally(RallyPlanner.@Nullable Candidate candidate) {
        if (candidate == null) return;
        this.rally = candidate.position();
        this.axis = RallyPlanner.horizontalDirection(this.threatCenter, this.rally, this.axis);
    }

    private void updateRally(SquadContext context) {
        Hunter leader = this.squad.leader();
        if (this.planner != null && this.planner.result() == null && leader != null) {
            this.planner.probe(leader, fieldFor(leader));
            if (this.planner.result() != null) {
                adoptRally(this.planner.result());
            } else if (this.planner.isExhausted()) {
                corner(context, "no path to rally");
                return;
            } else {
                adoptRally(this.planner.provisional());
            }
        }
        if (this.rally == null) {
            corner(context, "no rally point");
            return;
        }

        Vec3 point = this.rally;
        double memberDistance = nearestMemberDistance(context.members(), point);
        boolean threatened = this.fieldThreats.stream().anyMatch(threat -> threat.isAlive() && threat.position().distanceTo(point) < memberDistance - RALLY_THREAT_MARGIN);
        if (threatened) {
            this.event = "rally threatened, replanning";
            startRally(context, context.squadCenter(), false);
            return;
        }

        if (leader != null && leader.isAlive()) {
            Vec3 slot = this.slots.get(leader);
            boolean arrived = slot != null && horizontalDistance(leader.position(), slot) <= SQUAD_ARRIVAL;
            if (!arrived && leader.getBrain().hasMemoryValue(ModMemoryTypes.SQUAD_WITHDRAW.get()) && leader.getNavigation().isDone()) {
                this.leaderStuckCycles++;
            } else {
                this.leaderStuckCycles = 0;
            }
            if (this.leaderStuckCycles >= LEADER_STUCK_CYCLES) {
                this.event = "leader has no path, replanning";
                startRally(context, context.squadCenter(), false);
                return;
            }
            if (arrived && this.leaderArrived == Long.MIN_VALUE) this.leaderArrived = this.now;
            if (!arrived) this.leaderArrived = Long.MIN_VALUE;
        }

        if (squadArrived(context) && (this.variant != Variant.ROLLING || this.rolling.finalHolder)) relocate(context);
        if (this.variant == Variant.BREAK) checkStuck(context);
    }

    private boolean squadArrived(SquadContext context) {
        if (this.leaderArrived == Long.MIN_VALUE) return false;
        if (this.now - this.leaderArrived >= ARRIVAL_GRACE) return true;
        for (Hunter member : context.members()) {
            Vec3 slot = this.slots.get(member);
            if (slot != null && horizontalDistance(member.position(), slot) > SQUAD_ARRIVAL) return false;
        }
        return true;
    }

    private void relocate(SquadContext context) {
        if (this.rally == null) return;
        this.relocations++;
        if (this.relocations > MAX_RELOCATIONS) {
            corner(context, "relocations exhausted");
            return;
        }
        this.event = "arrived, relocating " + this.relocations + "/" + MAX_RELOCATIONS;
        startRally(context, this.rally, true);
        this.rolling.reset();
    }

    private void checkStuck(SquadContext context) {
        for (Hunter member : context.members()) {
            Stuck sample = this.stuck.get(member);
            if (sample == null || horizontalDistance(member.position(), sample.position()) >= STUCK_DISTANCE) {
                this.stuck.put(member, new Stuck(member.position(), this.now));
                continue;
            }
            if (this.now - sample.since() < STUCK_TICKS) continue;
            Vec3 slot = this.slots.get(member);
            if (slot != null && horizontalDistance(member.position(), slot) <= SQUAD_ARRIVAL) continue;
            boolean threatened = this.fieldThreats.stream().anyMatch(threat -> threat.isAlive() && threat.distanceTo(member) < track(threat).profile().dangerRadius());
            if (threatened) {
                corner(context, "stuck in flight");
                return;
            }
        }
    }

    private void corner(SquadContext context, String reason) {
        boolean invincible = this.causes.stream().anyMatch(cause -> cause.isAlive() && isInvincible(cause) && nearestMemberDistance(context.members(), cause.position()) < track(cause).profile().safeRadius());
        Map<Hunter, Vec3> sidesteps = new HashMap<>();
        if (invincible) {
            Vec3 side = sidestepDirection(context);
            for (Hunter member : context.members()) {
                sidesteps.put(member, context.findSafeGround(member.position().add(side.scale(SIDESTEP_DISTANCE)), member.getY()));
            }
        } else {
            this.variant = Variant.NONE;
            this.causes.clear();
            this.rally = null;
        }
        this.cornered = new Cornered(invincible ? CorneredMode.EVADE : CorneredMode.FIGHT, this.now + (invincible ? SIDESTEP_TICKS : CORNERED_FIGHT_TICKS), sidesteps);
        this.planner = null;
        this.stuck.clear();
        this.event = "cornered (" + reason + ")";
    }

    private boolean tickCornered(SquadContext context) {
        Cornered state = Objects.requireNonNull(this.cornered);
        if (this.now < state.until()) return false;
        this.cornered = null;
        if (state.mode() == CorneredMode.FIGHT) {
            this.event = "cornered fight over, deciding again";
        } else {
            this.event = "sidestep done, retrying";
            this.relocations = 0;
            startRally(context, context.squadCenter(), false);
        }
        return true;
    }

    private Vec3 sidestepDirection(SquadContext context) {
        Vec3 side = new Vec3(-this.axis.z, 0.0D, this.axis.x);
        Vec3 center = context.squadCenter();
        double left = RallyPlanner.clearance(center.add(side.scale(SIDESTEP_DISTANCE)), this.fieldThreats);
        double right = RallyPlanner.clearance(center.subtract(side.scale(SIDESTEP_DISTANCE)), this.fieldThreats);
        return left >= right ? side : side.reverse();
    }

    public void issueOrders(SquadContext context) {
        this.slots.clear();
        if (this.cornered != null) {
            this.cornered.sidesteps().forEach((member, spot) -> {
                if (context.members().contains(member)) context.claimOrder(member).withdraw(spot, true).weaponsReady();
            });
            return;
        }
        if (this.variant == Variant.NONE) {
            if (this.now < this.restUntil && !context.hasThreats() && this.lastRally != null) rest(context, this.lastRally);
            return;
        }
        if (this.rally == null) return;

        assignRallySlots(context, context.members());
        switch (this.variant) {
            case QUIET -> context.members().forEach(member -> orderToSlot(context, member, false));
            case BREAK -> context.members().forEach(member -> orderToSlot(context, member, true));
            case ROLLING -> this.rolling.issue(context);
            default -> {
            }
        }
    }

    public void finishOrders(SquadContext context) {
        if (this.cornered == null && this.variant == Variant.ROLLING && this.rally != null) this.rolling.hold(context);
    }

    private void rest(SquadContext context, Vec3 point) {
        this.rally = point;
        assignRallySlots(context, context.members());
        this.rally = null;
        Vec3 facing = point.subtract(this.axis.scale(LINE_STEP)).add(0.0D, 1.0D, 0.0D);
        for (Hunter member : context.members()) {
            Vec3 slot = this.slots.get(member);
            if (slot == null) continue;
            SquadOrder order = context.claimOrder(member).position(slot);
            if (horizontalDistance(member.position(), slot) <= SLOT_ARRIVAL) order.facing(facing);
        }
    }

    private void orderToSlot(SquadContext context, Hunter member, boolean run) {
        Vec3 slot = this.slots.get(member);
        if (slot == null) return;
        SquadOrder order = context.claimOrder(member).withdraw(slot, run);
        if (horizontalDistance(member.position(), slot) <= SLOT_ARRIVAL) order.facing(this.threatCenter.add(0.0D, 1.0D, 0.0D));
        if (run) order.weaponsReady();
    }

    private void assignRallySlots(SquadContext context, List<Hunter> members) {
        Vec3 point = Objects.requireNonNull(this.rally);
        Vec3 side = new Vec3(-this.axis.z, 0.0D, this.axis.x);
        List<Hunter> front = new ArrayList<>();
        List<Hunter> back = new ArrayList<>();
        for (Hunter member : members) {
            (isCore(member) ? back : front).add(member);
        }
        placeLine(context, front, point, side, 0.0D, this.slots);
        placeLine(context, back, point.add(this.axis.scale(CORE_OFFSET)), side, 0.0D, this.slots);
    }

    private static void placeLine(SquadContext context, List<Hunter> hunters, Vec3 center, Vec3 side, double offset, Map<Hunter, Vec3> into) {
        List<Hunter> ordered = hunters.stream().sorted(Comparator.comparingDouble(hunter -> hunter.position().dot(side))).toList();
        for (int i = 0; i < ordered.size(); i++) {
            Vec3 spot = center.add(side.scale((i - (ordered.size() - 1) / 2.0D) * SLOT_SPACING + offset));
            into.put(ordered.get(i), context.findSafeGround(spot, center.y));
        }
    }

    private static boolean isCore(Hunter hunter) {
        return hunter.isWounded() || hunter.isAlchemistClass();
    }

    public void planWounded(SquadContext context) {
        if (this.variant != Variant.NONE || this.cornered != null || !context.hasThreats()) return;
        for (Hunter wounded : context.freeMembers(Hunter::isWounded)) {
            LivingEntity pursuer = findPursuer(context, wounded);
            Hunter protector = findProtector(context, wounded, pursuer);
            Vec3 point;
            if (protector != null) {
                this.protectors.put(wounded, protector);
                Vec3 from = pursuer != null ? pursuer.position() : context.threatCenter();
                Vec3 away = RallyPlanner.horizontalDirection(from, protector.position(), context.front().reverse());
                point = protector.position().add(away.scale(BEHIND_PROTECTOR));
            } else {
                Vec3 backline = context.backlineCenter();
                Vec3 away = RallyPlanner.horizontalDirection(context.threatCenter(), backline, context.front().reverse());
                point = backline.add(away.scale(BEHIND_BACKLINE));
            }
            WoundedPlan plan = this.woundedPlans.get(wounded);
            if (plan == null || this.now - plan.time() >= WOUNDED_UPDATE_TICKS && plan.point().distanceTo(point) > WOUNDED_MOVE_DISTANCE) {
                plan = new WoundedPlan(context.findSafeGround(point, wounded.getY()), this.now);
                this.woundedPlans.put(wounded, plan);
            }
            context.claimOrder(wounded).withdraw(plan.point(), true);
        }
    }

    private static @Nullable LivingEntity findPursuer(SquadContext context, Hunter wounded) {
        LivingEntity best = null;
        double bestDistance = Double.MAX_VALUE;
        for (LivingEntity threat : context.threats()) {
            if (!(threat instanceof Mob mob) || mob.getTarget() != wounded) continue;
            double distance = threat.distanceToSqr(wounded);
            if (distance < bestDistance) {
                bestDistance = distance;
                best = threat;
            }
        }
        return best != null ? best : context.findNearestThreat(wounded.position(), _ -> true);
    }

    private static @Nullable Hunter findProtector(SquadContext context, Hunter wounded, @Nullable LivingEntity pursuer) {
        Hunter best = null;
        double bestDistance = Double.MAX_VALUE;
        for (Hunter member : context.members()) {
            if (member == wounded || member.isWounded() || !member.isAlive() || member.getHealth() < member.getMaxHealth() * PROTECTOR_HEALTH) continue;
            if (pursuer != null && !HunterThreats.canEngage(member, pursuer)) continue;
            double distance = member.distanceToSqr(wounded);
            if (distance < bestDistance) {
                bestDistance = distance;
                best = member;
            }
        }
        return best;
    }

    public boolean isProtecting(Hunter fighter, @Nullable Hunter victim) {
        return victim != null && this.protectors.get(victim) == fighter;
    }

    public ThreatField fieldFor(Hunter hunter) {
        if (this.fieldThreats.isEmpty()) return ThreatField.EMPTY;
        return ThreatField.of(hunter.position(), this.fieldThreats, this::dangerRadius);
    }

    public ThreatField invincibleFieldFor(Hunter hunter) {
        if (this.invincibleThreats.isEmpty()) return ThreatField.EMPTY;
        return ThreatField.of(hunter.position(), this.invincibleThreats, this::dangerRadius);
    }

    public double dangerRadius(LivingEntity threat) {
        return this.tracker.profile(threat).dangerRadius();
    }

    public double safeRadius(LivingEntity threat) {
        return this.tracker.profile(threat).safeRadius();
    }

    public List<LivingEntity> invincibleThreats() {
        return this.invincibleThreats;
    }

    public boolean isFastPursuer(LivingEntity threat, Hunter hunter) {
        return this.variant == Variant.BREAK && this.tracker.chaseSpeed(threat) >= FAST_SHARE * hunter.calculateRunVelocity();
    }

    public void absorb(SquadRetreat other) {
        this.tracker.absorb(other.tracker);
        this.zones.absorb(other.zones, this.now);
    }

    public boolean isWithdrawing() {
        return this.variant != Variant.NONE || this.cornered != null && this.cornered.mode() == CorneredMode.EVADE;
    }

    public Variant variant() {
        return this.variant;
    }

    public double ratio() {
        return this.ratio;
    }

    public double morale() {
        return this.morale.value();
    }

    public long ticksSinceTargeted(Hunter hunter, long gameTime) {
        Long last = this.lastTargeted.get(hunter);
        return last == null ? Long.MAX_VALUE : gameTime - last;
    }

    public ForbiddenZones zones() {
        return this.zones;
    }

    public boolean isForbidden(BlockPos pos, long gameTime) {
        return this.zones.contains(pos, gameTime);
    }

    public @Nullable PatrolArea patrolOverride(BlockPos center, long gameTime) {
        if (this.lastRally == null || !this.zones.contains(center, gameTime)) return null;
        return new PatrolArea(BlockPos.containing(this.lastRally), (int) PATROL_FALLBACK_RADIUS);
    }

    public boolean isResting(long now) {
        return now < this.restUntil;
    }

    public boolean isInvincible(LivingEntity threat) {
        return HunterThreats.isAvoided(threat) || this.tracker.profile(threat).neverFight();
    }

    private ThreatTracker.Track track(LivingEntity threat) {
        ThreatTracker.Track track = this.tracker.get(threat);
        return track != null ? track : this.tracker.observe(threat, List.copyOf(this.knownMembers), this.now);
    }

    private static double squadSpeed(List<Hunter> members) {
        double slowest = Double.MAX_VALUE;
        for (Hunter member : members) {
            slowest = Math.min(slowest, member.calculateRunVelocity());
        }
        return slowest == Double.MAX_VALUE ? 0.0D : slowest;
    }

    private static double nearestMemberDistance(List<Hunter> members, Vec3 pos) {
        double best = Double.MAX_VALUE;
        for (Hunter member : members) {
            best = Math.min(best, member.position().distanceTo(pos));
        }
        return best;
    }

    private static Vec3 averagePosition(Collection<LivingEntity> entities, Vec3 fallback) {
        if (entities.isEmpty()) return fallback;
        double x = 0.0D, y = 0.0D, z = 0.0D;
        for (LivingEntity entity : entities) {
            x += entity.getX();
            y += entity.getY();
            z += entity.getZ();
        }
        return new Vec3(x / entities.size(), y / entities.size(), z / entities.size());
    }

    private static Vec3 averageOf(List<Hunter> hunters, Vec3 fallback) {
        if (hunters.isEmpty()) return fallback;
        double x = 0.0D, y = 0.0D, z = 0.0D;
        for (Hunter hunter : hunters) {
            x += hunter.getX();
            y += hunter.getY();
            z += hunter.getZ();
        }
        return new Vec3(x / hunters.size(), y / hunters.size(), z / hunters.size());
    }

    static double horizontalDistance(Vec3 first, Vec3 second) {
        double dx = first.x - second.x;
        double dz = first.z - second.z;
        return Math.sqrt(dx * dx + dz * dz);
    }

    public Debug debug() {
        List<Vec3> lines = new ArrayList<>();
        if (this.variant == Variant.ROLLING && this.rally != null && this.rolling.origin != null) {
            lines.add(this.rolling.lineCenter(this.rolling.line(0)));
            if (this.rolling.wingB.isEmpty()) {
                if (!this.rolling.holding) lines.add(this.rolling.lineCenter(this.rolling.lineA + 1));
            } else {
                lines.add(this.rolling.lineCenter(this.rolling.line(1)));
            }
        }
        List<Integer> wingA = this.rolling.wingA.stream().map(Hunter::getId).toList();
        List<Integer> wingB = this.rolling.wingB.stream().map(Hunter::getId).toList();
        List<ForbiddenZones.Zone> active = List.copyOf(this.zones.active(this.now));
        return new Debug(state(), this.variant, this.cornered != null ? this.cornered.mode().name().toLowerCase(Locale.ROOT) : null, this.ratio, this.morale.value(),
                Optional.ofNullable(this.rally), this.axis, Map.copyOf(this.slots), lines, wingA, wingB, this.rolling.holdingWingIsA(), this.trail.newestFirst(), active,
                this.planner != null ? this.planner.candidates() : List.of(), this.event);
    }

    public String state() {
        if (this.cornered != null) return "cornered";
        return switch (this.variant) {
            case QUIET -> "on guard (quiet withdrawal)";
            case ROLLING -> "withdrawing";
            case BREAK -> "fleeing";
            case NONE -> this.squad.threatCount() > 0 ? "fighting" : this.squad.isOnGuard(this.now) ? "on guard" : "relaxed";
        };
    }

    public enum Variant {
        NONE, QUIET, ROLLING, BREAK
    }

    private enum CorneredMode {
        FIGHT, EVADE
    }

    private record Cornered(CorneredMode mode, long until, Map<Hunter, Vec3> sidesteps) {
    }

    private record Stuck(Vec3 position, long since) {
    }

    private record WoundedPlan(Vec3 point, long time) {
    }

    public record Debug(String state, Variant variant, @Nullable String cornered, double ratio, double morale, Optional<Vec3> rally, Vec3 axis, Map<Hunter, Vec3> slots,
                        List<Vec3> lines, List<Integer> wingA, List<Integer> wingB, boolean holdingA, List<Vec3> trail, List<ForbiddenZones.Zone> zones,
                        List<RallyPlanner.Candidate> candidates, String event) {
    }

    private class Rolling {

        private final List<Hunter> wingA = new ArrayList<>();
        private final List<Hunter> wingB = new ArrayList<>();
        private final Set<Hunter> fightingBack = new HashSet<>();
        private @Nullable Vec3 origin;
        private boolean aHolds = true;
        private boolean holding = true;
        private int lineA;
        private int lineB;
        private long phaseStart;
        private boolean finalRetreat;
        private boolean finalHolder;

        void reset() {
            this.wingA.clear();
            this.wingB.clear();
            this.fightingBack.clear();
            this.origin = null;
            this.aHolds = true;
            this.holding = true;
            this.lineA = 0;
            this.lineB = 1;
            this.finalRetreat = false;
            this.finalHolder = false;
        }

        boolean holdingWingIsA() {
            return this.aHolds;
        }

        int line(int index) {
            return index == 0 ? (this.aHolds ? this.lineA : this.lineB) : (this.aHolds ? this.lineB : this.lineA);
        }

        Vec3 lineCenter(int line) {
            return Objects.requireNonNull(this.origin).add(axis.scale(line * LINE_STEP));
        }

        private double along(Vec3 pos) {
            Vec3 delta = pos.subtract(Objects.requireNonNull(this.origin));
            return delta.x * axis.x + delta.z * axis.z;
        }

        private void setup(SquadContext context) {
            List<Hunter> cover = context.members().stream()
                    .filter(member -> !isCore(member))
                    .sorted(Comparator.comparingDouble(member -> member.position().distanceToSqr(threatCenter)))
                    .toList();
            for (int i = 0; i < cover.size(); i++) {
                (cover.size() < MIN_TWO_WINGS || i % 2 == 0 ? this.wingA : this.wingB).add(cover.get(i));
            }
            this.origin = averageOf(cover, context.squadCenter());
            this.phaseStart = now;
        }

        private void refreshWings(SquadContext context) {
            List<Hunter> members = context.members();
            this.wingA.removeIf(member -> !members.contains(member) || isCore(member));
            this.wingB.removeIf(member -> !members.contains(member) || isCore(member));
            for (Hunter member : members) {
                if (isCore(member) || this.wingA.contains(member) || this.wingB.contains(member)) continue;
                (this.wingB.isEmpty() || this.wingA.size() <= this.wingB.size() ? this.wingA : this.wingB).add(member);
            }
            if (this.wingA.isEmpty() && !this.wingB.isEmpty()) {
                this.wingA.addAll(this.wingB);
                this.wingB.clear();
                this.aHolds = true;
                this.lineA = Math.max(this.lineA, this.lineB);
            }
        }

        void issue(SquadContext context) {
            if (this.origin == null) setup(context);
            refreshWings(context);
            for (Hunter member : context.members()) {
                if (isCore(member)) orderToSlot(context, member, true);
            }
            if (this.wingA.isEmpty()) return;

            Vec3 point = Objects.requireNonNull(rally);
            double rallyAlong = along(point);
            if (this.wingB.isEmpty()) {
                issueSingle(context, rallyAlong);
            } else {
                issueDouble(context, rallyAlong);
            }
        }

        private void issueSingle(SquadContext context, double rallyAlong) {
            if (this.finalRetreat) {
                this.wingA.forEach(member -> orderToSlot(context, member, true));
                return;
            }
            if (this.holding) {
                if (now - this.phaseStart < SINGLE_HOLD_TICKS) return;
                if (rallyAlong - (this.lineA + 1) * LINE_STEP < LINE_STEP) {
                    this.finalRetreat = true;
                    this.wingA.forEach(member -> orderToSlot(context, member, true));
                    return;
                }
                this.holding = false;
                this.phaseStart = now;
            }
            Map<Hunter, Vec3> targets = lineSlots(context, this.wingA, this.lineA + 1, 0.0D);
            boolean arrived = withdrawTo(context, targets);
            if (arrived || now - this.phaseStart >= SWAP_TICKS) {
                this.lineA++;
                this.holding = true;
                this.phaseStart = now;
            }
        }

        private void issueDouble(SquadContext context, double rallyAlong) {
            List<Hunter> retreating = this.aHolds ? this.wingB : this.wingA;
            int holderLine = this.aHolds ? this.lineA : this.lineB;
            if (this.finalHolder) {
                this.wingA.forEach(member -> orderToSlot(context, member, true));
                this.wingB.forEach(member -> orderToSlot(context, member, true));
                return;
            }
            if (this.finalRetreat) {
                retreating.forEach(member -> orderToSlot(context, member, true));
                boolean arrived = retreating.stream().allMatch(member -> horizontalDistance(member.position(), slots.getOrDefault(member, member.position())) <= SLOT_ARRIVAL);
                if (arrived || now - this.phaseStart >= SWAP_TICKS) {
                    this.finalHolder = true;
                    this.phaseStart = now;
                }
                return;
            }

            int retreatLine = holderLine + 1;
            if (rallyAlong - retreatLine * LINE_STEP < LINE_STEP) {
                this.finalRetreat = true;
                this.phaseStart = now;
                retreating.forEach(member -> orderToSlot(context, member, true));
                return;
            }
            if (this.aHolds) {
                this.lineB = retreatLine;
            } else {
                this.lineA = retreatLine;
            }
            Map<Hunter, Vec3> targets = lineSlots(context, retreating, retreatLine, this.aHolds ? WING_OFFSET : 0.0D);
            boolean arrived = withdrawTo(context, targets);
            if (arrived || now - this.phaseStart >= SWAP_TICKS) {
                this.aHolds = !this.aHolds;
                this.phaseStart = now;
                this.fightingBack.clear();
            }
        }

        private boolean withdrawTo(SquadContext context, Map<Hunter, Vec3> targets) {
            boolean arrived = true;
            for (Map.Entry<Hunter, Vec3> entry : targets.entrySet()) {
                Hunter member = entry.getKey();
                LivingEntity attacker = findAttacker(context, member);
                if (attacker != null || this.fightingBack.contains(member) && member.getTarget() != null && member.getTarget().isAlive()) {
                    if (attacker != null) this.fightingBack.add(member);
                    LivingEntity target = attacker != null ? attacker : member.getTarget();
                    context.claimOrder(member).target(target).position(member.position()).weaponsReady();
                    continue;
                }
                this.fightingBack.remove(member);
                slots.put(member, entry.getValue());
                context.claimOrder(member).withdraw(entry.getValue(), true).weaponsReady();
                if (horizontalDistance(member.position(), entry.getValue()) > SLOT_ARRIVAL) arrived = false;
            }
            return arrived;
        }

        void hold(SquadContext context) {
            if (this.origin == null || this.finalHolder) return;
            List<Hunter> holders;
            int line;
            double offset;
            if (this.wingB.isEmpty()) {
                if (!this.holding || this.finalRetreat) return;
                holders = this.wingA;
                line = this.lineA;
                offset = 0.0D;
            } else {
                holders = this.aHolds ? this.wingA : this.wingB;
                line = this.aHolds ? this.lineA : this.lineB;
                offset = this.aHolds ? 0.0D : WING_OFFSET;
            }
            Map<Hunter, Vec3> targets = lineSlots(context, holders, line, offset);
            Vec3 facing = threatCenter.add(0.0D, 1.0D, 0.0D);
            targets.forEach((member, slot) -> {
                slots.put(member, slot);
                context.claimOrder(member).position(slot).facing(facing).weaponsReady();
            });
        }

        private Map<Hunter, Vec3> lineSlots(SquadContext context, List<Hunter> wing, int line, double offset) {
            Map<Hunter, Vec3> result = new LinkedHashMap<>();
            Vec3 center = lineCenter(line);
            Vec3 side = new Vec3(-axis.z, 0.0D, axis.x);
            placeLine(context, wing, new Vec3(center.x, averageOf(wing, center).y, center.z), side, offset, result);
            return result;
        }

        private @Nullable LivingEntity findAttacker(SquadContext context, Hunter member) {
            for (LivingEntity threat : context.threats()) {
                if (threat instanceof Mob mob && mob.getTarget() == member && threat.distanceTo(member) < FIGHT_BACK_DISTANCE) return threat;
            }
            return null;
        }
    }
}
