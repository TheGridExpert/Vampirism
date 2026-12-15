package de.teamlapen.vampirism.common.world.entity.hunter.squad.firing;

import de.teamlapen.vampirism.common.core.ModMemoryTypes;
import de.teamlapen.vampirism.common.world.entity.ai.behaviour.PreciseCrossbowAttack;
import de.teamlapen.vampirism.common.world.entity.ai.navigation.HunterPathNavigation;
import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import de.teamlapen.vampirism.common.world.entity.hunter.brain.HunterThreats;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.HunterSquad;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.SquadContext;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.UnreachableThreats;
import de.teamlapen.vampirism.common.world.entity.hunter.trace.HunterTrace;
import it.unimi.dsi.fastutil.longs.Long2IntMap;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.util.Unit;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public class FiringPositions {

    public static final int FLAG_SAFE = 1;
    public static final int FLAG_CHECKED = 2;
    public static final int FLAG_CHOSEN = 4;
    public static final int FLAG_CURRENT = 8;

    private static final int FIELD_INTERVAL = 20;
    private static final double FIELD_SHIFT = 3.0D;
    private static final double FIELD_CENTER_SHIFT = 6.0D;
    private static final int REVIEW_INTERVAL = 20;
    private static final double SAFE_MARGIN = 20.0D;
    private static final double MARGIN_CAP = 80.0D;
    private static final double MARGIN_SCALE = 20.0D;
    private static final double BAND_MIN = 10.0D;
    private static final double BAND_MAX = 16.0D;
    private static final double BAND_WIDTH = 6.0D;
    private static final double BAND_PENALTY = 0.3D;
    private static final int MAX_HEIGHT_BONUS = 4;
    private static final double SCREENED_BONUS = 1.5D;
    private static final double SCREEN_WIDTH = 2.0D;
    private static final double COVER_BONUS = 2.0D;
    private static final int MAX_ENEMY_SHOOTERS = 3;
    private static final double ENEMY_SHOT_RANGE = 32.0D;
    private static final double LINE_OF_FIRE_PENALTY = 4.0D;
    private static final double LINE_OF_FIRE_WIDTH = 0.8D;
    private static final double CROWD_PENALTY = 3.0D;
    private static final double CROWD_DISTANCE = 3.0D;
    private static final double PATH_PENALTY = 0.15D;
    private static final double DEAD_END_PENALTY = 2.0D;
    private static final int SAFE_ELEVATION = 3;
    private static final double SAFE_ELEVATION_MARGIN = 60.0D;
    private static final double CURRENT_BONUS = 3.0D;
    private static final double ABANDONED_PENALTY = 2.0D;
    private static final double ABANDONED_RADIUS = 2.0D;
    private static final int ABANDON_MEMORY = 200;
    private static final double SWITCH_GAIN = 4.0D;
    private static final int UNSEEN_SWITCH_TICKS = 40;
    private static final int UNSEEN_APPROACH_TICKS = 100;
    private static final int PEEK_AFTER_TICKS = 20;
    private static final double[] PEEK_SIDE_OFFSETS = {2.0D, 4.0D, 6.0D};
    private static final double PEEK_FORWARD = 2.0D;
    private static final double[] APPROACH_ANGLES = {0.0D, -35.0D, 35.0D, -70.0D, 70.0D};
    private static final int APPROACH_PROBES = 3;
    private static final double APPROACH_DETOUR = 2.5D;
    private static final int APPROACH_DETOUR_SLACK = 6;
    private static final int APPROACH_BLOCKED_TICKS = 200;
    private static final double APPROACH_RETRY_SHIFT = 4.0D;
    private static final int MAX_CANDIDATES = 24;
    private static final int CHECKED_CANDIDATES = 8;
    private static final double ARRIVAL_DISTANCE = 1.5D;
    private static final double PATH_FACTOR = 1.2D;
    private static final double PATH_SAMPLE_STEP = 2.0D;
    private static final double MIN_RUN_VELOCITY = 0.1D;
    private static final double ARC_HALF_ANGLE = Math.toRadians(60.0D);
    private static final int ARC_POINTS = 8;
    private static final double[] REAR_OFFSETS = {3.0D, 6.0D};
    private static final double REAR_SIDE_OFFSET = 2.0D;
    private static final int MAX_ELEVATIONS = 4;
    private static final double ELEVATION_RANGE = 20.0D;
    private static final int MIN_ELEVATION = 2;
    private static final int ELEVATION_REACH = 1;
    private static final int COVER_DIRECTIONS = 8;
    private static final double[] COVER_RADII = {3.0D, 6.0D};
    private static final int MAX_COVERS = 3;
    private static final double KNOWN_COVER_RANGE = 12.0D;
    private static final int THROUGH_DIRECTIONS = 16;
    private static final int MAX_THROUGH = 4;
    private static final double THROUGH_DETOUR = 1.5D;
    private static final int THROUGH_MIN_GAIN = 10;
    private static final int MAX_KNOWN_SPOTS = 24;
    private static final double KNOWN_SPOTS_AREA = 24.0D;
    private static final double WARRIOR_RANGE = 20.0D;
    private static final double BEHIND_WARRIOR = 2.0D;
    private static final double FLEE_DISTANCE = 8.0D;
    private static final int EMERGENCY_COMMIT = 30;
    private static final double EMERGENCY_EXIT_MARGIN = 10.0D;
    private static final int HOLD_TICKS = 30;
    private static final int MAX_HOLD_TICKS = 50;
    private static final int HOLD_SLACK = 10;
    private static final double HOLD_MIN_DISTANCE = 3.0D;
    private static final float[] FLEE_ANGLES = {0.0F, -40.0F, 40.0F, -80.0F, 80.0F};
    private static final double FLEE_TURN_PENALTY = 0.02D;
    private static final double FLEE_CLEAR_BONUS = 4.0D;
    private static final int HOLD_COOLDOWN = 60;
    private static final int URGENT_TICKS = 20;
    private static final int MOTION_SAMPLE_MAX = 40;
    private static final double MOTION_DECAY = 0.85D;
    private static final int MOTION_FORGET = 200;
    private static final int DEBUG_CELLS = 1200;

    private final HunterSquad squad;
    private final Map<Hunter, ShooterState> states = new HashMap<>();
    private final Map<LivingEntity, Motion> motions = new HashMap<>();
    private final List<BlockPos> knownSpots = new ArrayList<>();
    private @Nullable Vec3 knownSpotsArea;
    private @Nullable ApproachField field;
    private long[] debugCells = new long[0];
    private int[] debugTicks = new int[0];

    public FiringPositions(HunterSquad squad) {
        this.squad = squad;
    }

    public void tick(long now) {
        this.states.keySet().removeIf(shooter -> !shooter.isAlive() || !this.squad.members().contains(shooter));
        this.motions.entrySet().removeIf(entry -> !entry.getKey().isAlive() || now - entry.getValue().time > MOTION_FORGET);
        if (this.field != null && now - this.field.computedAt() > MOTION_FORGET) clearField();
    }

    public void absorb(FiringPositions other) {
        this.states.putAll(other.states);
        other.motions.forEach(this.motions::putIfAbsent);
    }

    public @Nullable ShooterState state(Hunter shooter) {
        return this.states.get(shooter);
    }

    public long[] debugCells() {
        return this.debugCells;
    }

    public int[] debugTicks() {
        return this.debugTicks;
    }

    public void plan(SquadContext context, Map<Hunter, LivingEntity> assignments) {
        if (assignments.isEmpty()) return;
        long now = context.level().getGameTime();
        trackMotion(context, now);

        Vec3 center = averagePosition(assignments.keySet());
        ApproachField field = updateField(context, center, now);
        FiringGround ground = new FiringGround(context.level(), context.pathfindingContext());
        rememberArea(center);
        List<LivingEntity> enemyShooters = findEnemyShooters(context, now);
        Map<LivingEntity, List<BlockPos>> throughSpots = new HashMap<>();

        List<Assignment> pending = new ArrayList<>();
        for (Map.Entry<Hunter, LivingEntity> entry : assignments.entrySet()) {
            ShooterState state = this.states.computeIfAbsent(entry.getKey(), _ -> new ShooterState());
            Hunter shooter = entry.getKey();
            double margin = calculateMarginHere(field, shooter, entry.getValue());
            pending.add(new Assignment(shooter, entry.getValue(), state, margin));
        }
        pending.sort(Comparator.comparingDouble(Assignment::margin));

        List<Vec3> taken = new ArrayList<>();
        for (int i = 0; i < pending.size(); i++) {
            Assignment assignment = pending.get(i);
            List<Vec3> neighbours = new ArrayList<>(taken);
            for (int j = i + 1; j < pending.size(); j++) {
                Assignment later = pending.get(j);
                neighbours.add(later.state().position != null ? later.state().position : later.shooter().position());
            }
            LivingEntity melee = assignment.shooter().getSidearm().threat();
            Vec3 position;
            if (melee != null) {
                context.markShooterThreat(melee);
                assignment.state().reason = "sidearm";
                position = assignment.shooter().position();
            } else {
                Planner planner = new Planner(context, field, ground, assignment.shooter(), assignment.target(), assignment.state(), neighbours, enemyShooters, throughSpots, now);
                position = planner.decide();
            }
            taken.add(position);
            context.claimOrder(assignment.shooter()).target(assignment.target()).position(position);
        }
    }

    private ApproachField updateField(SquadContext context, Vec3 center, long now) {
        ApproachField current = this.field;
        List<Pursuer> pursuers = new ArrayList<>();
        for (LivingEntity threat : context.threats()) {
            if (isEnemyShooter(threat, now)) continue;
            Motion motion = this.motions.get(threat);
            pursuers.add(Pursuer.of(threat, motion != null ? motion.speed : 0.0D));
        }
        if (current != null && !needsRefresh(current, pursuers, center, now)) return current;

        ApproachField computed = ApproachField.compute(context.pathfindingContext(), center, now, pursuers);
        this.field = computed;
        List<Long2IntMap.Entry> cells = computed.nearestCells(DEBUG_CELLS);
        this.debugCells = new long[cells.size()];
        this.debugTicks = new int[cells.size()];
        for (int i = 0; i < cells.size(); i++) {
            this.debugCells[i] = cells.get(i).getLongKey();
            this.debugTicks[i] = cells.get(i).getIntValue();
        }
        return computed;
    }

    private static boolean needsRefresh(ApproachField field, List<Pursuer> pursuers, Vec3 center, long now) {
        if (now - field.computedAt() >= FIELD_INTERVAL) return true;
        if (field.center().distanceTo(center) > FIELD_CENTER_SHIFT) return true;
        if (field.pursuers().size() != pursuers.size()) return true;
        for (Pursuer pursuer : pursuers) {
            if (!field.contains(pursuer.entity())) return true;
        }
        for (Pursuer recorded : field.pursuers()) {
            if (recorded.entity().position().distanceTo(recorded.position()) > FIELD_SHIFT) return true;
        }
        return false;
    }

    private void clearField() {
        this.field = null;
        this.debugCells = new long[0];
        this.debugTicks = new int[0];
    }

    private void trackMotion(SquadContext context, long now) {
        for (LivingEntity threat : context.threats()) {
            Motion motion = this.motions.get(threat);
            Vec3 position = threat.position();
            if (motion == null) {
                this.motions.put(threat, new Motion(position, now));
                continue;
            }
            long elapsed = now - motion.time;
            if (elapsed <= 0) continue;
            if (elapsed <= MOTION_SAMPLE_MAX) {
                double dx = position.x - motion.position.x;
                double dz = position.z - motion.position.z;
                double sample = Math.sqrt(dx * dx + dz * dz) / elapsed;
                motion.speed = Math.max(motion.speed * MOTION_DECAY, sample);
            }
            motion.position = position;
            motion.time = now;
        }
    }

    private void rememberArea(Vec3 center) {
        if (this.knownSpotsArea == null || this.knownSpotsArea.distanceTo(center) > KNOWN_SPOTS_AREA) {
            this.knownSpots.clear();
            this.knownSpotsArea = center;
        }
    }

    private void rememberSpot(BlockPos spot) {
        if (this.knownSpots.contains(spot)) return;
        if (this.knownSpots.size() >= MAX_KNOWN_SPOTS) this.knownSpots.removeFirst();
        this.knownSpots.add(spot);
    }

    private List<LivingEntity> findEnemyShooters(SquadContext context, long now) {
        Set<LivingEntity> shooters = new LinkedHashSet<>();
        for (LivingEntity threat : context.threats()) {
            if (isEnemyShooter(threat, now)) shooters.add(threat);
        }
        for (UnreachableThreats.Entry entry : this.squad.unreachable().active()) {
            if (entry.shoots()) shooters.add(entry.enemy());
        }
        Vec3 center = context.rangedCenter();
        return shooters.stream()
                .filter(LivingEntity::isAlive)
                .sorted(Comparator.comparingDouble(enemy -> enemy.distanceToSqr(center)))
                .limit(MAX_ENEMY_SHOOTERS)
                .toList();
    }

    private boolean isEnemyShooter(LivingEntity enemy, long now) {
        return this.squad.unreachable().isShooter(enemy, now);
    }

    private static double calculateMargin(ApproachField field, BlockPos cell, double travel, Hunter shooter, double targetDistance) {
        return field.arrival(cell) - travelTicks(shooter, travel) - shotTicks(shooter, targetDistance);
    }

    private static double travelTicks(Hunter shooter, double distance) {
        return distance * PATH_FACTOR / Math.max(MIN_RUN_VELOCITY, shooter.calculateRunVelocity());
    }

    public static double shotTicks(Hunter shooter, double targetDistance) {
        ItemStack crossbow = shooter.getItemInHand(ProjectileUtil.getWeaponHoldingHand(shooter, item -> item instanceof CrossbowItem));
        if (!(crossbow.getItem() instanceof CrossbowItem)) return PreciseCrossbowAttack.aimTicks(targetDistance);
        return PreciseCrossbowAttack.readyTicks(shooter, crossbow, targetDistance);
    }

    private static double calculateMarginHere(ApproachField field, Hunter shooter, LivingEntity target) {
        return calculateMargin(field, standingCell(shooter), 0.0D, shooter, shooter.position().distanceTo(target.position())) - PreciseCrossbowAttack.turnTicks(shooter, target.getEyePosition());
    }

    private static boolean isCharged(Hunter shooter) {
        ItemStack crossbow = shooter.getItemInHand(ProjectileUtil.getWeaponHoldingHand(shooter, item -> item instanceof CrossbowItem));
        return crossbow.getItem() instanceof CrossbowItem && CrossbowItem.isCharged(crossbow);
    }

    private static BlockPos standingCell(Hunter shooter) {
        Vec3 position = shooter.position();
        return BlockPos.containing(position.x, position.y + 0.01D, position.z);
    }

    private static Vec3 averagePosition(Iterable<Hunter> hunters) {
        double x = 0.0D;
        double y = 0.0D;
        double z = 0.0D;
        int count = 0;
        for (Hunter hunter : hunters) {
            x += hunter.getX();
            y += hunter.getY();
            z += hunter.getZ();
            count++;
        }
        return count == 0 ? Vec3.ZERO : new Vec3(x / count, y / count, z / count);
    }

    private static Vec3 horizontal(Vec3 vector, Vec3 fallback) {
        Vec3 flat = new Vec3(vector.x, 0.0D, vector.z);
        return flat.lengthSqr() < 1.0E-4D ? fallback : flat.normalize();
    }

    private static double distanceToSegment(Vec3 point, Vec3 start, Vec3 end) {
        Vec3 segment = end.subtract(start);
        double lengthSqr = segment.lengthSqr();
        double t = lengthSqr < 1.0E-6D ? 0.0D : Mth.clamp(point.subtract(start).dot(segment) / lengthSqr, 0.0D, 1.0D);
        return point.distanceTo(start.add(segment.scale(t)));
    }

    private final class Planner {

        private final SquadContext context;
        private final ApproachField field;
        private final FiringGround ground;
        private final Hunter shooter;
        private final LivingEntity target;
        private final ShooterState state;
        private final List<Vec3> neighbours;
        private final List<LivingEntity> enemyShooters;
        private final Map<LivingEntity, List<BlockPos>> throughSpots;
        private final long now;
        private final Vec3 here;
        private final BlockPos hereCell;
        private final double lower;
        private final double upper;
        private final int shots;

        private Planner(SquadContext context, ApproachField field, FiringGround ground, Hunter shooter, LivingEntity target, ShooterState state,
                        List<Vec3> neighbours, List<LivingEntity> enemyShooters, Map<LivingEntity, List<BlockPos>> throughSpots, long now) {
            this.context = context;
            this.field = field;
            this.ground = ground;
            this.shooter = shooter;
            this.target = target;
            this.state = state;
            this.neighbours = neighbours;
            this.enemyShooters = enemyShooters;
            this.throughSpots = throughSpots;
            this.now = now;
            this.here = shooter.position();
            this.hereCell = standingCell(shooter);
            this.lower = Math.max(BAND_MIN, HunterThreats.getMinShootDistance(target));
            this.upper = Math.max(BAND_MAX, this.lower + BAND_WIDTH);
            this.shots = shooter.getEntityData().get(Hunter.DATA_CROSSBOW_SHOTS);
        }

        private Vec3 decide() {
            ShooterState state = this.state;
            if (this.context.hasClearShot(this.shooter, this.here, this.target)) state.lastSeen = this.now;
            if (state.lastSeen == Long.MIN_VALUE) state.lastSeen = this.now;
            if (state.position == null) state.arrivedShots = this.shots;
            if (state.position != null && !state.arrived && this.here.distanceTo(state.position) <= ARRIVAL_DISTANCE) {
                state.arrived = true;
                state.approaching = false;
                state.arrivedShots = this.shots;
            }

            if (state.holdUntil > this.now) {
                if (this.shots == state.holdShots && isCharged(this.shooter)) {
                    Pursuer threat = this.field.nearestPursuer(this.here);
                    if (threat != null) this.context.markShooterThreat(threat.entity());
                    this.shooter.getBrain().setMemoryWithExpiry(ModMemoryTypes.URGENT_SHOT.get(), Unit.INSTANCE, URGENT_TICKS);
                    return holdPosition();
                }
                state.holdUntil = 0L;
            }

            Vec3 kept = keepCurrentPlan();
            if (kept != null) return kept;

            state.nextReview = this.now + REVIEW_INTERVAL;
            List<Candidate> candidates = evaluateCandidates();
            Candidate current = candidates.getFirst();
            Candidate best = null;
            for (Candidate candidate : candidates) {
                if (!candidate.eligible()) continue;
                if (best == null || candidate.total() > best.total()) best = candidate;
            }
            state.candidates = candidates;

            boolean currentUsable = current.valid() && current.margin() >= (state.emergency ? EMERGENCY_EXIT_MARGIN : 0.0D);
            if (!currentUsable) {
                if (best != null) return moveTo(best, current.valid() ? "unsafe" : "bad ground");
                return emergency(current);
            }
            if (isBlind() && !current.visible) {
                Candidate peek = findPeek(candidates, current);
                if (peek != null) return moveTo(peek, "no clear shot, stepping aside");
                if (this.now - state.lastSeen >= UNSEEN_APPROACH_TICKS && !isApproachBlocked()) {
                    Vec3 approach = findApproach();
                    if (approach != null) {
                        moveToPoint(approach, "no clear shot, closing in");
                        state.approaching = true;
                        return approach;
                    }
                    state.approachBlockedUntil = this.now + APPROACH_BLOCKED_TICKS;
                    state.approachBlockedAt = this.target.position();
                    trace("no route toward " + this.target.getName().getString() + ", holding for " + APPROACH_BLOCKED_TICKS + "t");
                }
            }
            boolean committed = this.shots != state.arrivedShots || this.now - state.lastSeen >= UNSEEN_SWITCH_TICKS;
            if (best != null && best != current && committed && best.total() - current.total() >= SWITCH_GAIN) {
                return moveTo(best, String.format(Locale.ROOT, "better by %.1f", best.total() - current.total()));
            }
            current.flags |= FLAG_CHOSEN;
            state.margin = current.margin();
            state.emergency = false;
            if (state.position == null || !state.arrived || state.position.distanceTo(this.here) > ARRIVAL_DISTANCE) {
                state.position = Vec3.atBottomCenterOf(this.hereCell);
                state.arrived = true;
                state.arrivedShots = this.shots;
                state.reason = "hold";
            }
            return state.position;
        }

        private @Nullable Vec3 keepCurrentPlan() {
            ShooterState state = this.state;
            if (state.position == null) return null;
            if (state.emergency) {
                if (this.now >= state.emergencyUntil || this.here.distanceTo(state.position) <= ARRIVAL_DISTANCE || !isPathClear(state.position)) return null;
                return state.position;
            }
            if (!state.arrived) {
                BlockPos destination = BlockPos.containing(state.position.x, state.position.y + 0.01D, state.position.z);
                double margin = calculateMargin(this.field, destination, this.here.distanceTo(state.position), this.shooter, state.position.distanceTo(this.target.position()));
                boolean shotKept = state.approaching ? isBlind() : this.context.hasClearShot(this.shooter, state.position, this.target);
                if (margin >= 0.0D && this.ground.isFiringSpot(destination) && shotKept) {
                    state.margin = margin;
                    return state.position;
                }
                state.reason = "destination lost";
                return null;
            }
            if (this.now >= state.nextReview) return null;
            double margin = calculateMarginHere(this.field, this.shooter, this.target);
            if (margin < 0.0D || !this.ground.isFiringSpot(this.hereCell)) return null;
            state.margin = margin;
            return state.position;
        }

        private boolean isApproachBlocked() {
            ShooterState state = this.state;
            if (state.approachBlockedAt == null) return false;
            if (this.now < state.approachBlockedUntil && this.target.position().distanceTo(state.approachBlockedAt) < APPROACH_RETRY_SHIFT) return true;
            state.approachBlockedAt = null;
            return false;
        }

        private boolean hasRoute(BlockPos spot) {
            if (!(this.shooter.getNavigation() instanceof HunterPathNavigation navigation)) return true;
            HunterPathNavigation.Probe probe = navigation.probeShared(spot, ELEVATION_REACH, 1.0F);
            if (!probe.reached()) return false;
            Path path = probe.path();
            if (path == null) return true;
            double straight = Math.sqrt(this.hereCell.distSqr(spot));
            return path.getNodeCount() <= straight * APPROACH_DETOUR + APPROACH_DETOUR_SLACK;
        }

        private void trace(String text) {
            HunterTrace trace = HunterTrace.of(this.shooter);
            if (trace != null) trace.note("FIRING", text);
        }

        private boolean isBlind() {
            return this.now - this.state.lastSeen >= PEEK_AFTER_TICKS;
        }

        private boolean isPeekable(Candidate candidate) {
            return candidate.valid() && candidate.margin() >= 0.0D && candidate.pathClear;
        }

        private @Nullable Candidate findPeek(List<Candidate> candidates, Candidate current) {
            Candidate best = null;
            for (Candidate candidate : candidates) {
                if (candidate == current || (candidate.flags & FLAG_CHECKED) == 0 || !candidate.visible || !candidate.reachable || !isPeekable(candidate)) continue;
                if (best == null || candidate.total() > best.total()) best = candidate;
            }
            return best;
        }

        private @Nullable Vec3 findApproach() {
            Vec3 away = horizontal(this.here.subtract(this.target.position()), this.context.front().reverse());
            List<BlockPos> clear = new ArrayList<>();
            List<BlockPos> blind = new ArrayList<>();
            for (double angle : APPROACH_ANGLES) {
                Vec3 point = this.target.position().add(away.yRot((float) Math.toRadians(angle)).scale(this.lower));
                BlockPos spot = this.ground.findSpot(point.x, point.z, this.target.getY());
                if (spot == null || spot.equals(this.hereCell)) continue;
                Vec3 feet = Vec3.atBottomCenterOf(spot);
                if (calculateMargin(this.field, spot, this.here.distanceTo(feet), this.shooter, feet.distanceTo(this.target.position())) < 0.0D || !isPathClear(feet)) continue;
                (this.context.hasClearShot(this.shooter, feet, this.target) ? clear : blind).add(spot);
            }
            clear.addAll(blind);
            int probes = 0;
            for (BlockPos spot : clear) {
                if (probes++ >= APPROACH_PROBES) break;
                if (hasRoute(spot)) return Vec3.atBottomCenterOf(spot);
            }
            return null;
        }

        private Vec3 moveToPoint(Vec3 feet, String reason) {
            ShooterState state = this.state;
            if (state.position != null && state.arrived) state.abandoned.add(new Abandoned(state.position, this.now));
            state.position = feet;
            state.arrived = false;
            state.approaching = false;
            state.margin = calculateMargin(this.field, BlockPos.containing(feet.x, feet.y + 0.01D, feet.z), this.here.distanceTo(feet), this.shooter, feet.distanceTo(this.target.position()));
            state.reason = reason;
            state.emergency = false;
            return feet;
        }

        private Vec3 moveTo(Candidate candidate, String reason) {
            ShooterState state = this.state;
            if (state.position != null && state.arrived) state.abandoned.add(new Abandoned(state.position, this.now));
            candidate.flags |= FLAG_CHOSEN;
            state.position = candidate.feet();
            state.arrived = false;
            state.approaching = false;
            state.margin = candidate.margin();
            state.reason = reason;
            state.emergency = false;
            return candidate.feet();
        }

        private Vec3 holdPosition() {
            this.state.reason = "emergency shot";
            this.state.emergency = true;
            this.state.emergencyUntil = 0L;
            return this.here;
        }

        private Vec3 emergency(Candidate current) {
            ShooterState state = this.state;
            state.margin = current.margin();
            Pursuer threat = this.field.nearestPursuer(this.here);
            if (threat != null) this.context.markShooterThreat(threat.entity());

            boolean contact = threat != null && threat.position().distanceTo(this.here) <= HOLD_MIN_DISTANCE;
            if (!contact && isCharged(this.shooter) && this.shooter.hasLineOfSight(this.target) && this.now - state.lastHold >= HOLD_COOLDOWN) {
                int needed = PreciseCrossbowAttack.urgentTicks() + (int) PreciseCrossbowAttack.turnTicks(this.shooter, this.target.getEyePosition()) + HOLD_SLACK;
                state.holdUntil = this.now + Mth.clamp(needed, HOLD_TICKS, MAX_HOLD_TICKS);
                state.holdShots = this.shots;
                state.lastHold = this.now;
                this.shooter.getBrain().setMemoryWithExpiry(ModMemoryTypes.URGENT_SHOT.get(), Unit.INSTANCE, URGENT_TICKS);
                return holdPosition();
            }

            state.emergency = true;
            state.arrived = false;
            Vec3 threatPosition = threat != null ? threat.position() : this.target.position();
            Hunter warrior = findNearestWarrior();
            Vec3 destination;
            BlockPos behindWarrior = warrior != null ? findBehind(warrior, threatPosition) : null;
            if (behindWarrior != null) {
                destination = Vec3.atBottomCenterOf(behindWarrior);
                state.reason = "to warriors";
            } else {
                Candidate safest = null;
                double threatDistance = this.here.distanceTo(threatPosition);
                for (Candidate candidate : state.candidates) {
                    if (candidate == current || !candidate.valid() || !candidate.reachable || !candidate.pathClear) continue;
                    if (candidate.margin() < 0.0D || candidate.feet().distanceTo(threatPosition) <= threatDistance) continue;
                    if (candidate.feet().y - this.here.y >= MIN_ELEVATION && ((candidate.flags & FLAG_CHECKED) == 0 || !candidate.visible)) continue;
                    if (safest == null || candidate.margin() > safest.margin()) safest = candidate;
                }
                if (safest != null) {
                    safest.flags |= FLAG_CHOSEN;
                    destination = safest.feet();
                } else {
                    destination = fleeDestination(threatPosition);
                }
                state.reason = "no safe spot";
            }
            state.position = destination;
            state.approaching = false;
            state.emergencyUntil = this.now + EMERGENCY_COMMIT;
            return destination;
        }

        private Vec3 fleeDestination(Vec3 threatPosition) {
            Vec3 push = Vec3.ZERO;
            for (Pursuer pursuer : this.field.pursuers()) {
                Vec3 away = this.here.subtract(pursuer.position());
                double distance = Math.max(1.0D, away.horizontalDistance());
                push = push.add(horizontal(away, Vec3.ZERO).scale(1.0D / (distance * distance)));
            }
            Vec3 base = horizontal(push, horizontal(this.here.subtract(threatPosition), new Vec3(1.0D, 0.0D, 0.0D)));
            Vec3 best = null;
            double bestScore = Double.NEGATIVE_INFINITY;
            for (float angle : FLEE_ANGLES) {
                Vec3 away = this.here.add(base.yRot(angle * Mth.DEG_TO_RAD).scale(FLEE_DISTANCE));
                BlockPos spot = this.ground.findSpot(away.x, away.z, this.here.y);
                if (spot == null) continue;
                Vec3 feet = Vec3.atBottomCenterOf(spot);
                double score = nearestPursuerDistance(feet) - Math.abs(angle) * FLEE_TURN_PENALTY;
                if (isPathClear(feet)) score += FLEE_CLEAR_BONUS;
                if (score > bestScore) {
                    bestScore = score;
                    best = feet;
                }
            }
            return best != null ? best : this.here.add(base.scale(FLEE_DISTANCE));
        }

        private double nearestPursuerDistance(Vec3 position) {
            double nearest = Double.MAX_VALUE;
            for (Pursuer pursuer : this.field.pursuers()) {
                nearest = Math.min(nearest, pursuer.position().distanceTo(position));
            }
            return nearest == Double.MAX_VALUE ? FLEE_DISTANCE : nearest;
        }

        private @Nullable BlockPos findBehind(Hunter warrior, Vec3 threatPosition) {
            Vec3 behind = warrior.position().add(horizontal(warrior.position().subtract(threatPosition), Vec3.ZERO).scale(BEHIND_WARRIOR));
            BlockPos spot = this.ground.findSpot(behind.x, behind.z, warrior.getY());
            if (spot == null) return null;
            Vec3 feet = Vec3.atBottomCenterOf(spot);
            if (calculateMargin(this.field, spot, this.here.distanceTo(feet), this.shooter, feet.distanceTo(this.target.position())) < 0.0D || !isPathClear(feet)) return null;
            return spot;
        }

        private @Nullable Hunter findNearestWarrior() {
            Hunter best = null;
            double bestDistance = WARRIOR_RANGE * WARRIOR_RANGE;
            for (Hunter member : this.context.members()) {
                if (member == this.shooter || !member.isAlive() || !member.isMeleeClass() || member.isRetreating()) continue;
                double distance = member.distanceToSqr(this.shooter);
                if (distance < bestDistance) {
                    bestDistance = distance;
                    best = member;
                }
            }
            return best;
        }

        private List<Candidate> evaluateCandidates() {
            LinkedHashSet<BlockPos> cells = new LinkedHashSet<>();
            cells.add(this.hereCell);
            boolean blind = isBlind();
            if (blind) addPeeks(cells);
            int peeks = cells.size() - 1;
            Pursuer nearest = this.field.nearestPursuer(this.here);
            Vec3 threatPosition = nearest != null ? nearest.position() : this.target.position();
            addArc(cells);
            addBehindWarriors(cells);
            addElevations(cells);
            addCovers(cells, threatPosition);
            cells.addAll(this.throughSpots.computeIfAbsent(this.target, _ -> findThroughSpots()));

            List<Candidate> candidates = new ArrayList<>();
            for (BlockPos cell : cells) {
                if (candidates.size() >= MAX_CANDIDATES) break;
                candidates.add(score(cell));
            }

            List<Candidate> ranked = new ArrayList<>(candidates.subList(1, candidates.size()));
            ranked.removeIf(candidate -> !candidate.safe());
            ranked.sort(Comparator.comparingDouble(Candidate::total).reversed());
            List<Candidate> checked = new ArrayList<>();
            checked.add(candidates.getFirst());
            checked.addAll(ranked.subList(0, Math.min(CHECKED_CANDIDATES, ranked.size())));
            for (int i = 1; i <= peeks && i < candidates.size(); i++) {
                Candidate peek = candidates.get(i);
                if (isPeekable(peek) && !checked.contains(peek)) checked.add(peek);
            }
            for (Candidate candidate : checked) {
                check(candidate);
            }
            return candidates;
        }

        private void addPeeks(Set<BlockPos> cells) {
            Vec3 toward = horizontal(this.target.position().subtract(this.here), this.context.front());
            Vec3 side = new Vec3(-toward.z, 0.0D, toward.x);
            for (double offset : PEEK_SIDE_OFFSETS) {
                for (int sign = -1; sign <= 1; sign += 2) {
                    Vec3 point = this.here.add(side.scale(sign * offset));
                    BlockPos spot = this.ground.findSpot(point.x, point.z, this.here.y);
                    if (spot != null) cells.add(spot);
                }
            }
            for (int sign = -1; sign <= 1; sign += 2) {
                Vec3 point = this.here.add(toward.scale(PEEK_FORWARD)).add(side.scale(sign * PEEK_SIDE_OFFSETS[1]));
                BlockPos spot = this.ground.findSpot(point.x, point.z, this.here.y);
                if (spot != null) cells.add(spot);
            }
        }

        private void addArc(Set<BlockPos> cells) {
            Vec3 direction = horizontal(this.here.subtract(this.target.position()), horizontal(this.context.rangedCenter().subtract(this.target.position()), this.context.front().reverse()));
            double base = Math.atan2(direction.z, direction.x);
            for (int i = 0; i < ARC_POINTS; i++) {
                double angle = base - ARC_HALF_ANGLE + 2.0D * ARC_HALF_ANGLE * i / (ARC_POINTS - 1);
                double radius = i % 2 == 0 ? this.lower + 1.5D : this.upper - 2.0D;
                BlockPos spot = this.ground.findSpot(this.target.getX() + Math.cos(angle) * radius, this.target.getZ() + Math.sin(angle) * radius, this.shooter.getY());
                if (spot != null) cells.add(spot);
            }
        }

        private void addBehindWarriors(Set<BlockPos> cells) {
            List<Hunter> warriors = this.context.members().stream().filter(member -> member.isAlive() && member.isMeleeClass() && !member.isRetreating()).toList();
            if (warriors.isEmpty()) return;
            Vec3 line = averagePosition(warriors);
            Pursuer pursuer = this.field.nearestPursuer(line);
            Vec3 enemy = pursuer != null ? pursuer.position() : this.target.position();
            Vec3 rear = horizontal(line.subtract(enemy), horizontal(this.here.subtract(this.target.position()), this.context.front().reverse()));
            Vec3 side = new Vec3(-rear.z, 0.0D, rear.x);
            for (double back : REAR_OFFSETS) {
                for (int sign = -1; sign <= 1; sign += 2) {
                    Vec3 point = line.add(rear.scale(back)).add(side.scale(sign * REAR_SIDE_OFFSET));
                    BlockPos spot = this.ground.findSpot(point.x, point.z, line.y);
                    if (spot != null) cells.add(spot);
                }
            }
        }

        private void addElevations(Set<BlockPos> cells) {
            List<BlockPos> elevations = new ArrayList<>(FiringPositions.this.knownSpots);
            for (Hunter member : this.context.members()) {
                member.getBrain().getMemory(ModMemoryTypes.LOOKOUT_CANDIDATES.get()).ifPresent(elevations::addAll);
            }
            double ideal = (this.lower + this.upper) / 2.0D;
            elevations.stream()
                    .distinct()
                    .filter(spot -> spot.getY() >= this.target.getBlockY() + MIN_ELEVATION && horizontalDistance(spot) <= ELEVATION_RANGE)
                    .sorted(Comparator.comparingDouble(spot -> Math.abs(horizontalDistance(spot) - ideal)))
                    .limit(MAX_ELEVATIONS)
                    .forEach(cells::add);
        }

        private void addCovers(Set<BlockPos> cells, Vec3 threat) {
            int found = 0;
            for (BlockPos known : FiringPositions.this.knownSpots) {
                if (found >= MAX_COVERS) return;
                if (known.closerToCenterThan(this.here, KNOWN_COVER_RANGE) && this.ground.isFiringSpot(known) && this.ground.isCover(known, threat) && cells.add(known)) found++;
            }
            for (double radius : COVER_RADII) {
                for (int i = 0; i < COVER_DIRECTIONS; i++) {
                    if (found >= MAX_COVERS) return;
                    double angle = Math.PI * 2.0D * i / COVER_DIRECTIONS;
                    BlockPos spot = this.ground.findSpot(this.here.x + Math.cos(angle) * radius, this.here.z + Math.sin(angle) * radius, this.here.y);
                    if (spot != null && this.ground.isCover(spot, threat) && cells.add(spot)) {
                        rememberSpot(spot);
                        found++;
                    }
                }
            }
        }

        private List<BlockPos> findThroughSpots() {
            if (this.field.isEmpty()) return List.of();
            List<Through> spots = new ArrayList<>();
            double[] radii = {this.lower, (this.lower + this.upper) / 2.0D, this.upper};
            for (double radius : radii) {
                for (int i = 0; i < THROUGH_DIRECTIONS; i++) {
                    double angle = Math.PI * 2.0D * i / THROUGH_DIRECTIONS;
                    BlockPos spot = this.ground.findSpot(this.target.getX() + Math.cos(angle) * radius, this.target.getZ() + Math.sin(angle) * radius, this.target.getY());
                    if (spot == null) continue;
                    Vec3 feet = Vec3.atBottomCenterOf(spot);
                    Pursuer pursuer = this.field.nearestPursuer(feet);
                    if (pursuer == null) continue;
                    int arrival = this.field.arrival(spot);
                    int straight = pursuer.straightTime(feet);
                    if (arrival < straight * THROUGH_DETOUR + THROUGH_MIN_GAIN) continue;
                    spots.add(new Through(spot, arrival / Math.max(1.0D, pursuer.position().distanceTo(feet))));
                }
            }
            return spots.stream().sorted(Comparator.comparingDouble(Through::ratio).reversed()).limit(MAX_THROUGH).map(Through::pos).toList();
        }

        private double horizontalDistance(BlockPos spot) {
            double dx = spot.getX() + 0.5D - this.target.getX();
            double dz = spot.getZ() + 0.5D - this.target.getZ();
            return Math.sqrt(dx * dx + dz * dz);
        }

        private Candidate score(BlockPos cell) {
            Vec3 feet = Vec3.atBottomCenterOf(cell);
            boolean current = cell.equals(this.hereCell);
            boolean valid = this.ground.isFiringSpot(cell);
            double travel = current ? 0.0D : this.here.distanceTo(feet);
            double targetDistance = feet.distanceTo(this.target.position());
            double margin = calculateMargin(this.field, cell, travel, this.shooter, targetDistance);
            boolean pathClear = current || isPathClear(feet);

            double score = 0.0D;
            if (targetDistance < this.lower) score -= BAND_PENALTY * Mth.square(this.lower - targetDistance);
            if (targetDistance > this.upper) score -= BAND_PENALTY * Mth.square(targetDistance - this.upper);
            score += Mth.clamp(margin, -MARGIN_CAP, MARGIN_CAP) / MARGIN_SCALE;
            int height = Mth.clamp(cell.getY() - this.target.getBlockY(), 0, MAX_HEIGHT_BONUS);
            score += height;
            Pursuer pursuer = this.field.nearestPursuer(feet);
            if (pursuer != null && isScreened(feet, pursuer.position())) score += SCREENED_BONUS;
            score -= PATH_PENALTY * travel;
            Vec3 away = horizontal(feet.subtract(pursuer != null ? pursuer.position() : this.target.position()), this.context.front().reverse());
            boolean safeHeight = cell.getY() - this.target.getBlockY() >= SAFE_ELEVATION && margin >= SAFE_ELEVATION_MARGIN;
            if (valid && !safeHeight && !this.ground.hasRetreat(cell, away)) score -= DEAD_END_PENALTY;
            if (current || (this.state.arrived && this.state.position != null && this.state.position.distanceTo(feet) <= ARRIVAL_DISTANCE)) score += CURRENT_BONUS;
            if (isAbandoned(feet)) score -= ABANDONED_PENALTY;
            if (valid && cell.getY() - this.target.getBlockY() >= SAFE_ELEVATION && horizontalDistance(cell) <= ELEVATION_RANGE) rememberSpot(cell);

            double crowd = 0.0D;
            for (Vec3 neighbour : this.neighbours) {
                if (neighbour.distanceTo(feet) < CROWD_DISTANCE) {
                    crowd = CROWD_PENALTY;
                    break;
                }
            }
            int flags = (valid && margin >= SAFE_MARGIN && pathClear ? FLAG_SAFE : 0) | (current ? FLAG_CURRENT : 0);
            Candidate candidate = new Candidate(feet, valid, margin, score - crowd, flags);
            candidate.pathClear = pathClear;
            return candidate;
        }

        private void check(Candidate candidate) {
            candidate.flags |= FLAG_CHECKED;
            candidate.visible = this.context.hasClearShot(this.shooter, candidate.feet(), this.target);
            if (candidate.visible && candidate.feet().y - this.here.y >= MIN_ELEVATION && this.shooter.getNavigation() instanceof HunterPathNavigation navigation) {
                candidate.reachable = navigation.probe(BlockPos.containing(candidate.feet()), ELEVATION_REACH, 1.0F).reached();
            }
            for (LivingEntity enemy : this.enemyShooters) {
                if (enemy == this.target && candidate.visible) {
                    candidate.score -= COVER_BONUS;
                    continue;
                }
                candidate.score += this.context.isHiddenFrom(enemy, candidate.feet(), ENEMY_SHOT_RANGE) ? COVER_BONUS : -COVER_BONUS;
            }
            Vec3 eye = candidate.feet().add(0.0D, this.shooter.getEyeHeight(), 0.0D);
            Vec3 aim = this.target.getBoundingBox().getCenter();
            for (Hunter member : this.context.members()) {
                if (member == this.shooter) continue;
                Vec3 body = member.getBoundingBox().getCenter();
                Vec3 shot = aim.subtract(eye);
                double along = body.subtract(eye).dot(shot) / Math.max(1.0E-6D, shot.lengthSqr());
                if (along > 0.05D && along < 0.95D && distanceToSegment(body, eye, aim) < LINE_OF_FIRE_WIDTH) {
                    candidate.score -= LINE_OF_FIRE_PENALTY;
                    break;
                }
            }
        }

        private boolean isPathClear(Vec3 destination) {
            double length = this.here.distanceTo(destination);
            for (double travelled = PATH_SAMPLE_STEP; travelled < length; travelled += PATH_SAMPLE_STEP) {
                Vec3 point = this.here.lerp(destination, travelled / length);
                if (this.field.arrivalAt(point) <= travelTicks(this.shooter, travelled)) return false;
            }
            return true;
        }

        private boolean isScreened(Vec3 feet, Vec3 enemy) {
            double enemyDistance = feet.distanceTo(enemy);
            for (Hunter member : this.context.members()) {
                if (member == this.shooter || !member.isAlive() || !member.isMeleeClass() || member.isRetreating()) continue;
                if (member.position().distanceTo(enemy) < enemyDistance && distanceToSegment(member.position(), feet, enemy) <= SCREEN_WIDTH) return true;
            }
            return false;
        }

        private boolean isAbandoned(Vec3 feet) {
            this.state.abandoned.removeIf(abandoned -> this.now - abandoned.time() > ABANDON_MEMORY);
            for (Abandoned abandoned : this.state.abandoned) {
                if (abandoned.position().distanceTo(feet) <= ABANDONED_RADIUS) return true;
            }
            return false;
        }
    }

    public static final class ShooterState {

        private @Nullable Vec3 position;
        private boolean arrived;
        private int arrivedShots;
        private long nextReview;
        private long lastSeen = Long.MIN_VALUE;
        private long holdUntil;
        private int holdShots;
        private long lastHold = Long.MIN_VALUE / 2;
        private boolean emergency;
        private long emergencyUntil;
        private boolean approaching;
        private long approachBlockedUntil;
        private @Nullable Vec3 approachBlockedAt;
        private double margin;
        private String reason = "";
        private List<Candidate> candidates = List.of();
        private final List<Abandoned> abandoned = new ArrayList<>();

        public double margin() {
            return this.margin;
        }

        public String reason() {
            return this.reason;
        }

        public boolean isEmergency() {
            return this.emergency;
        }

        public List<Candidate> candidates() {
            return this.candidates;
        }
    }

    public static final class Candidate {

        private final Vec3 feet;
        private final boolean valid;
        private final double margin;
        private double score;
        private int flags;
        private boolean visible = true;
        private boolean reachable = true;
        private boolean pathClear = true;

        private Candidate(Vec3 feet, boolean valid, double margin, double score, int flags) {
            this.feet = feet;
            this.valid = valid;
            this.margin = margin;
            this.score = score;
            this.flags = flags;
        }

        public Vec3 feet() {
            return this.feet;
        }

        public boolean valid() {
            return this.valid;
        }

        public double margin() {
            return this.margin;
        }

        public double total() {
            return this.score;
        }

        public int flags() {
            return this.flags;
        }

        public boolean safe() {
            return (this.flags & FLAG_SAFE) != 0;
        }

        private boolean eligible() {
            return safe() && (this.flags & FLAG_CHECKED) != 0 && this.visible && this.reachable;
        }
    }

    private record Assignment(Hunter shooter, LivingEntity target, ShooterState state, double margin) {
    }

    private record Abandoned(Vec3 position, long time) {
    }

    private record Through(BlockPos pos, double ratio) {
    }

    private static final class Motion {

        private Vec3 position;
        private long time;
        private double speed;

        private Motion(Vec3 position, long time) {
            this.position = position;
            this.time = time;
        }
    }
}
