package de.teamlapen.vampirism.common.world.entity.hunter.squad.march;

import de.teamlapen.vampirism.common.core.ModMemoryTypes;
import de.teamlapen.vampirism.common.world.entity.ai.behaviour.PatrolAroundHome;
import de.teamlapen.vampirism.common.world.entity.ai.navigation.HunterNodeEvaluator;
import de.teamlapen.vampirism.common.world.entity.ai.navigation.HunterPathNavigation;
import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import de.teamlapen.vampirism.common.world.entity.hunter.HunterPost;
import de.teamlapen.vampirism.common.world.entity.hunter.brain.HunterAi;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.HunterSquad;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.PatrolArea;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.PatrolZone;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.pathfinder.PathfindingContext;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public class SquadMarch {

    public static final double FREE_ALONG = 1.2D;
    public static final double FREE_ACROSS = 0.8D;
    private static final double RELAXED_TEMPO = 0.9D;
    private static final double GUARD_TEMPO = 0.85D;
    private static final double SLOW_LAG = 3.0D;
    private static final double SLOWER_LAG = 6.0D;
    private static final double WAIT_LAG = 10.0D;
    private static final double SLOW_FACTOR = 0.6D;
    private static final double SLOWER_FACTOR = 0.3D;
    private static final double RELEASE_LAG = 6.0D;
    private static final int MAX_LAG_WAIT = 100;
    private static final double CATCH_UP_GAIN = 0.15D;
    private static final double MIN_TEMPO_FACTOR = 0.6D;
    private static final double MAX_TEMPO_FACTOR = 1.35D;
    private static final double BOTTLENECK_HOLD = 4.0D;
    private static final double BOTTLENECK_NEAR = 6.0D;
    private static final double PASSED_MARGIN = 0.5D;
    private static final int MAX_BOTTLENECK_WAIT = 200;
    private static final double WIDTH_LOOKAHEAD = 12.0D;
    private static final double WIDTH_STEP = 2.0D;
    private static final int WIDTH_REACH = 4;
    private static final int WIDTH_INTERVAL = 20;
    private static final int NARROW_WIDTH = 3;
    private static final int WIDE_WIDTH = 7;
    private static final int FORM_CONFIRMATIONS = 2;
    private static final int FORM_BLEND = 40;
    private static final double ROW_SPACING = 2.5D;
    private static final double STROLL_SIDE = 1.0D;
    private static final double TRIO_SIDE = 1.2D;
    private static final double TRIO_MIDDLE_BACK = 0.7D;
    private static final double SINGLE_SPACING = 2.0D;
    private static final double PAIR_SIDE = 1.5D;
    private static final double WEDGE_SIDE = 2.0D;
    private static final double MAX_WEDGE_SIDE = 4.0D;
    private static final double GUARD_SCALE = 1.3D;
    private static final double SCOUT_LEAD = 4.0D;
    private static final double MIN_PAIR_SIDE = 0.6D;
    private static final double SINGLE_STYLE_SHARE = 0.25D;
    private static final double STYLE_ACROSS = 0.4D;
    private static final double STYLE_ALONG = 0.6D;
    private static final double STYLE_SPEED = 0.05D;
    private static final double DRIFT = 0.5D;
    private static final int MIN_DRIFT_PERIOD = 120;
    private static final int MAX_DRIFT_PERIOD = 300;
    private static final int MIN_START_DELAY = 2;
    private static final int MAX_START_DELAY = 8;
    private static final double MIN_CIRCLE = 1.5D;
    private static final double MAX_CIRCLE = 2.5D;
    private static final double TIGHT_CIRCLE = 1.0D;
    private static final int MIN_PAUSE = 40;
    private static final int MAX_PAUSE = 120;
    private static final double MIN_PAUSE_FACTOR = 2.5D;
    private static final double MAX_PAUSE_FACTOR = 3.5D;
    private static final double FULL_PAUSE_LENGTH = 8.0D;
    private static final double MIN_PAUSE_SCALE = 0.3D;
    private static final int RETRY_DELAY = 40;
    private static final int TARGET_TRIES = 16;
    private static final int TETHER_RADIUS = 8;
    private static final double MIN_LEG = 6.0D;
    private static final double MIN_PATH_LENGTH = 1.0D;
    private static final float GROUP_LEAP_COST = 2.0F;
    private static final double NOVICE_MAX_DIFFICULTY = 0.6D;
    private static final int NOVICE_LEVEL = 5;
    private static final float EDGE_MALUS = 2.0F;
    private static final int STANDABLE_CACHE_TICKS = 100;
    private static final int STALE_TICKS = 20;
    private static final double EYE_HEIGHT = 1.6D;
    private static final double WATCH_DISTANCE = 4.0D;
    private static final long STYLE_SALT = 0x5DEECE66DL;

    public enum Form {
        STROLL, SINGLE, PAIRS, WEDGE
    }

    public enum State {
        IDLE, MOVING, PAUSED, FINISHED
    }

    public enum Mode {
        WAIT, JOIN, FOLLOW, HOLD, GATHER, LISTEN, LADDER
    }

    public static final class Member {

        final Hunter hunter;
        final double styleAcross;
        final double styleAlong;
        final double styleSpeed;
        final double circleRadius;
        final double phaseAlong;
        final double phaseAcross;
        final int periodAlong;
        final int periodAcross;
        int index;
        double back;
        double lateral;
        double fromBack;
        double fromLateral;
        long blendStart = Long.MIN_VALUE;
        long startAt;
        double s = Double.NaN;
        double across;
        double error;
        double tempo;
        int hint = -1;
        boolean running;
        boolean joining = true;
        long slowUntil;
        long updatedAt = Long.MIN_VALUE;
        Mode mode = Mode.WAIT;
        @Nullable Path navPath;
        int navVersion = -1;
        @Nullable Vec3 joinTarget;
        long nextJoinPath;
        @Nullable Vec3 circle;

        Member(Hunter hunter) {
            this.hunter = hunter;
            RandomSource random = RandomSource.create(hunter.getUUID().getLeastSignificantBits() ^ STYLE_SALT);
            this.styleAcross = (random.nextDouble() * 2.0D - 1.0D) * STYLE_ACROSS;
            this.styleAlong = (random.nextDouble() * 2.0D - 1.0D) * STYLE_ALONG;
            this.styleSpeed = 1.0D + (random.nextDouble() * 2.0D - 1.0D) * STYLE_SPEED;
            this.circleRadius = Mth.nextDouble(random, MIN_CIRCLE, MAX_CIRCLE);
            this.phaseAlong = random.nextDouble() * Math.PI * 2.0D;
            this.phaseAcross = random.nextDouble() * Math.PI * 2.0D;
            this.periodAlong = Mth.nextInt(random, MIN_DRIFT_PERIOD, MAX_DRIFT_PERIOD);
            this.periodAcross = Mth.nextInt(random, MIN_DRIFT_PERIOD, MAX_DRIFT_PERIOD);
        }

        public Hunter hunter() {
            return this.hunter;
        }

        public double error() {
            return this.error;
        }

        public double tempo() {
            return this.tempo;
        }

        public Mode mode() {
            return this.mode;
        }

        public boolean isRunning() {
            return this.running;
        }
    }

    public record SlotMark(Hunter hunter, Vec3 position, Vec3 direction) {}

    private final HunterSquad squad;
    private final boolean pair;
    private final List<Member> members = new ArrayList<>();
    private final Map<Hunter, Member> byHunter = new HashMap<>();
    private final Set<Hunter> ignored = new HashSet<>();
    private final Set<MarchPath.Range> released = new HashSet<>();
    private final Map<Long, Boolean> standable = new HashMap<>();
    private @Nullable BlockPos destination;
    private @Nullable MarchPath path;
    private int version;
    private double anchor;
    private double baseTempo;
    private double tempo;
    private State state = State.IDLE;
    private long pauseUntil;
    private long lagWaitStart = -1L;
    private MarchPath.@Nullable Range holding;
    private long holdStart;
    private Form form = Form.STROLL;
    private @Nullable Form pendingForm;
    private int pendingCount;
    private int width = WIDTH_REACH * 2 + 1;
    private long nextWidthCheck;
    private boolean guard;
    private boolean held;
    private @Nullable BlockPos tether;
    private @Nullable Hunter rosterLeader;
    private long standableExpiry;
    private String event = "";

    public SquadMarch(HunterSquad squad) {
        this(squad, false, null);
    }

    private SquadMarch(HunterSquad squad, boolean pair, @Nullable BlockPos destination) {
        this.squad = squad;
        this.pair = pair;
        this.destination = destination;
    }

    public static SquadMarch pair(HunterSquad squad, Hunter initiator, Hunter partner, BlockPos destination, long now) {
        SquadMarch march = new SquadMarch(squad, true, destination);
        march.updateRoster(List.of(initiator, partner), now);
        return march;
    }

    public static @Nullable SquadMarch of(Hunter hunter) {
        return hunter.getBrain().getMemory(ModMemoryTypes.SQUAD_MARCH.get()).orElse(null);
    }

    public void plan(ServerLevel level, List<Hunter> marchers, boolean guard, @Nullable BlockPos tether, boolean held) {
        long now = level.getGameTime();
        this.tether = tether;
        this.held = held;
        boolean guardChanged = this.guard != (guard && !this.pair);
        this.guard = guard && !this.pair;
        updateRoster(marchers, now);
        if (this.members.isEmpty()) {
            reset();
            return;
        }
        this.baseTempo = this.members.stream().mapToDouble(member -> member.hunter.calculateWalkVelocity()).min().orElse(0.0D) * (this.guard ? GUARD_TEMPO : RELAXED_TEMPO);

        switch (this.state) {
            case IDLE, PAUSED -> {
                if (now < this.pauseUntil || this.held) break;
                if (this.pair && this.state == State.PAUSED) {
                    this.state = State.FINISHED;
                } else {
                    startLeg(level, now);
                }
            }
            case MOVING -> {
                if (now >= this.nextWidthCheck) {
                    this.width = measureWidth(level);
                    this.nextWidthCheck = now + WIDTH_INTERVAL;
                    evaluateForm(now, true);
                } else if (guardChanged) {
                    evaluateForm(now, true);
                } else {
                    evaluateForm(now, false);
                }
            }
            default -> {
            }
        }
        if (guardChanged && this.state != State.MOVING) assignSlots(now, true);
    }

    public void tick(ServerLevel level) {
        long now = level.getGameTime();
        if (this.state != State.MOVING || this.path == null) {
            this.tempo = 0.0D;
            return;
        }

        double maxLag = 0.0D;
        Hunter worst = null;
        for (Member member : this.members) {
            if (member.updatedAt < now - STALE_TICKS) continue;
            if (this.ignored.contains(member.hunter)) {
                if (member.error < RELEASE_LAG) this.ignored.remove(member.hunter);
                continue;
            }
            if (member.error > maxLag) {
                maxLag = member.error;
                worst = member.hunter;
            }
        }

        double correction = maxLag <= SLOW_LAG ? 1.0D : maxLag <= SLOWER_LAG ? SLOW_FACTOR : maxLag <= WAIT_LAG ? SLOWER_FACTOR : 0.0D;
        if (correction == 0.0D) {
            if (this.lagWaitStart < 0L) this.lagWaitStart = now;
            if (now - this.lagWaitStart >= MAX_LAG_WAIT) {
                for (Member member : this.members) {
                    if (member.error > WAIT_LAG) this.ignored.add(member.hunter);
                }
                this.lagWaitStart = -1L;
                this.event = "stopped waiting for " + (worst != null ? worst.getName().getString() : "laggards");
            }
        } else {
            this.lagWaitStart = -1L;
        }
        if (this.held) correction = 0.0D;

        double length = this.path.length();
        double next = Math.min(this.anchor + this.baseTempo * correction, length);
        MarchPath.Range blocking = null;
        for (MarchPath.Range range : this.path.bottlenecks()) {
            if (this.released.contains(range) || hasPassed(range)) continue;
            double cap = range.end() + BOTTLENECK_HOLD;
            if (next >= cap) {
                blocking = range;
                next = Math.max(this.anchor, cap);
            }
            break;
        }
        if (blocking != null && next <= this.anchor) {
            if (this.holding != blocking) {
                this.holding = blocking;
                this.holdStart = now;
            } else if (now - this.holdStart >= MAX_BOTTLENECK_WAIT) {
                this.released.add(blocking);
                this.holding = null;
                this.event = "stopped waiting at " + blocking.kind().name().toLowerCase(Locale.ROOT);
            }
        } else {
            this.holding = null;
        }

        this.tempo = Math.max(0.0D, next - this.anchor);
        this.anchor = next;
        if (this.anchor >= length && this.holding == null) arrive(level, now);
    }

    private boolean hasPassed(MarchPath.Range range) {
        for (Member member : this.members) {
            if (this.ignored.contains(member.hunter)) continue;
            if (Double.isNaN(member.s) || member.s < range.end() + PASSED_MARGIN) return false;
        }
        return true;
    }

    private void arrive(ServerLevel level, long now) {
        this.state = State.PAUSED;
        RandomSource random = level.getRandom();
        double length = this.path != null ? this.path.length() : FULL_PAUSE_LENGTH;
        double base = Mth.nextInt(random, MIN_PAUSE, MAX_PAUSE);
        double factor = Mth.nextDouble(random, MIN_PAUSE_FACTOR, MAX_PAUSE_FACTOR);
        double scale = Mth.clamp(length / FULL_PAUSE_LENGTH, MIN_PAUSE_SCALE, 1.0D);
        this.pauseUntil = now + Math.round(base * factor * scale);
        this.tempo = 0.0D;
        this.event = "arrived, pause " + (this.pauseUntil - now) + "t";
        if (isGathering()) placeCircle(level);
    }

    private void placeCircle(ServerLevel level) {
        if (this.path == null) return;
        Vec3 center = this.path.end();
        List<Member> around = new ArrayList<>(this.members);
        around.sort(Comparator.comparingDouble(member -> Mth.atan2(member.hunter.getZ() - center.z, member.hunter.getX() - center.x)));
        Member first = around.getFirst();
        double start = Mth.atan2(first.hunter.getZ() - center.z, first.hunter.getX() - center.x);
        for (int i = 0; i < around.size(); i++) {
            Member member = around.get(i);
            double angle = start + Math.PI * 2.0D * i / around.size();
            member.circle = null;
            for (double radius : new double[]{member.circleRadius, MIN_CIRCLE, TIGHT_CIRCLE}) {
                Vec3 spot = center.add(Math.cos(angle) * radius, 0.0D, Math.sin(angle) * radius);
                BlockPos floor = findFloor(level, spot, Mth.floor(center.y), member.hunter);
                BlockPos middle = findFloor(level, center.lerp(spot, 0.5D), Mth.floor(center.y), member.hunter);
                if (floor != null && middle != null) {
                    member.circle = new Vec3(spot.x, floor.getY(), spot.z);
                    break;
                }
            }
        }
    }

    private void startLeg(ServerLevel level, long now) {
        Member builder = builder();
        Hunter hunter = builder.hunter;
        BlockPos target = this.pair ? this.destination : pickDestination(level, hunter, now);
        if (target == null || !(hunter.getNavigation() instanceof HunterPathNavigation navigation)) {
            this.pauseUntil = now + RETRY_DELAY;
            if (this.pair) this.state = State.FINISHED;
            return;
        }
        MarchPath path = MarchPath.of(level, navigation.createGroupPath(target, rules()));
        if (path == null || path.length() < MIN_PATH_LENGTH) {
            this.pauseUntil = now + RETRY_DELAY;
            if (this.pair) this.state = State.FINISHED;
            return;
        }

        this.path = path;
        this.version++;
        this.destination = target;
        this.state = State.MOVING;
        this.holding = null;
        this.released.clear();
        this.ignored.clear();
        this.lagWaitStart = -1L;
        this.standable.clear();
        this.anchor = path.project(hunter.position(), -1).s() + backOf(builder, now);
        int count = this.members.size();
        for (int i = 0; i < count; i++) {
            Member member = this.members.get(i);
            member.startAt = now + MIN_START_DELAY + (count > 1 ? Math.round((float) (MAX_START_DELAY - MIN_START_DELAY) * member.index / (count - 1)) : 0);
            member.hint = -1;
            member.circle = null;
            member.s = Double.NaN;
            member.updatedAt = Long.MIN_VALUE;
        }
        this.width = measureWidth(level);
        this.nextWidthCheck = now + WIDTH_INTERVAL;
        this.pendingForm = null;
        this.pendingCount = 0;
        Form desired = desiredForm();
        if (desired != this.form) {
            this.form = desired;
            assignSlots(now, true);
        }
        this.event = String.format(Locale.ROOT, "new leg %.0f blocks", path.length());
    }

    private Member builder() {
        Hunter leader = this.squad.leader();
        Member member = leader != null ? this.byHunter.get(leader) : null;
        return member != null && !this.pair ? member : this.members.getFirst();
    }

    private HunterNodeEvaluator.GroupRules rules() {
        boolean novice = this.members.stream().anyMatch(member -> member.hunter.getFactionLevel() <= NOVICE_LEVEL);
        return new HunterNodeEvaluator.GroupRules(GROUP_LEAP_COST, novice ? NOVICE_MAX_DIFFICULTY : Double.MAX_VALUE, EDGE_MALUS);
    }

    private @Nullable BlockPos pickDestination(ServerLevel level, Hunter hunter, long now) {
        HunterPost post = this.squad.post();
        PatrolArea area = this.tether != null ? new PatrolArea(this.tether, TETHER_RADIUS)
                : post != null ? new PatrolArea(post.center(), post.radius())
                : hunter.getBrain().getMemory(MemoryModuleType.HOME).map(home -> new PatrolArea(home.pos(), hunter.getPatrolRadius(HunterAi.PATROL_RADIUS))).orElse(null);
        if (area == null) return null;
        PatrolArea override = this.squad.retreat().patrolOverride(area.center(), now);
        if (override != null) area = override;
        PatrolZone zone = this.squad.getPatrolZone(level, area);
        BlockPos best = null;
        double bestDistance = -1.0D;
        for (int i = 0; i < TARGET_TRIES; i++) {
            BlockPos target = PatrolAroundHome.findDryTarget(level, hunter, area, zone);
            if (target == null || this.squad.retreat().isForbidden(target, now)) continue;
            double distance = target.distSqr(hunter.blockPosition());
            if (distance >= MIN_LEG * MIN_LEG) return target;
            if (distance > bestDistance) {
                bestDistance = distance;
                best = target;
            }
        }
        return best;
    }

    public void reset() {
        if (this.pair) this.state = State.FINISHED;
        if (this.path == null && this.state != State.MOVING && this.state != State.PAUSED) return;
        this.path = null;
        this.state = this.pair ? State.FINISHED : State.IDLE;
        this.tempo = 0.0D;
        this.holding = null;
        this.pauseUntil = 0L;
        this.event = "reset";
        for (Member member : this.members) {
            member.navPath = null;
            member.circle = null;
        }
    }

    private void updateRoster(List<Hunter> hunters, long now) {
        Hunter leader = this.squad.leader();
        boolean same = hunters.size() == this.members.size() && this.byHunter.keySet().containsAll(hunters) && (this.pair || leader == this.rosterLeader);
        if (same) return;
        this.rosterLeader = leader;

        this.members.removeIf(member -> !hunters.contains(member.hunter));
        this.byHunter.keySet().retainAll(hunters);
        for (Hunter hunter : hunters) {
            if (this.byHunter.containsKey(hunter)) continue;
            Member member = new Member(hunter);
            member.startAt = now;
            this.members.add(member);
            this.byHunter.put(hunter, member);
        }
        if (!this.pair) orderByRoles(leader);
        assignSlots(now, true);
        if (!this.pair && (this.form == Form.STROLL || this.form == Form.PAIRS)) sortRows(now);
    }

    private void orderByRoles(@Nullable Hunter leader) {
        Vec3 heading = heading();
        Comparator<Member> front = Comparator.comparingDouble(member -> -(member.hunter.getX() * heading.x + member.hunter.getZ() * heading.z));
        List<Member> melee = new ArrayList<>(this.members.stream().filter(member -> member.hunter != leader && member.hunter.isMeleeClass()).sorted(front).toList());
        List<Member> ranged = this.members.stream().filter(member -> member.hunter != leader && member.hunter.isRangedClass()).sorted(front).toList();
        List<Member> alchemists = this.members.stream().filter(member -> member.hunter != leader && member.hunter.isAlchemistClass()).sorted(front).toList();
        List<Member> others = this.members.stream().filter(member -> member.hunter != leader && !member.hunter.isMeleeClass() && !member.hunter.isRangedClass() && !member.hunter.isAlchemistClass()).toList();
        int half = (melee.size() + 1) / 2;
        List<Member> order = new ArrayList<>(melee.subList(0, half));
        Member leaderMember = leader != null ? this.byHunter.get(leader) : null;
        if (leaderMember != null) order.add(leaderMember);
        order.addAll(ranged);
        order.addAll(melee.subList(half, melee.size()));
        order.addAll(others);
        order.addAll(alchemists);
        this.members.clear();
        this.members.addAll(order);
    }

    private void sortRows(long now) {
        Vec3 heading = heading();
        Vec3 side = new Vec3(-heading.z, 0.0D, heading.x);
        Map<Long, List<Member>> rows = new HashMap<>();
        for (Member member : this.members) {
            rows.computeIfAbsent(Math.round(member.back / ROW_SPACING), _ -> new ArrayList<>()).add(member);
        }
        boolean changed = false;
        for (List<Member> row : rows.values()) {
            if (row.size() < 2) continue;
            List<Integer> indices = row.stream().map(member -> member.index).sorted(Comparator.comparingDouble(index -> this.members.get(index).lateral)).toList();
            List<Member> byPosition = row.stream().sorted(Comparator.comparingDouble(member -> member.hunter.getX() * side.x + member.hunter.getZ() * side.z)).toList();
            for (int i = 0; i < indices.size(); i++) {
                if (this.members.get(indices.get(i)) != byPosition.get(i)) changed = true;
            }
            Member[] placed = new Member[indices.size()];
            for (int i = 0; i < indices.size(); i++) placed[i] = byPosition.get(i);
            for (int i = 0; i < indices.size(); i++) this.members.set(indices.get(i), placed[i]);
        }
        if (changed) assignSlots(now, true);
    }

    private Vec3 heading() {
        if (this.path != null) return this.path.directionAt(this.anchor);
        Vec3 heading = this.squad.heading();
        return heading.horizontalDistanceSqr() < 1.0E-4D ? new Vec3(1.0D, 0.0D, 0.0D) : heading;
    }

    private void evaluateForm(long now, boolean measured) {
        Form desired = desiredForm();
        if (desired == this.form) {
            this.pendingForm = null;
            this.pendingCount = 0;
            return;
        }
        if (desired == Form.SINGLE && isNearBottleneck()) {
            switchForm(desired, now);
            return;
        }
        if (!measured) return;
        if (desired == this.pendingForm) {
            this.pendingCount++;
        } else {
            this.pendingForm = desired;
            this.pendingCount = 1;
        }
        if (this.pendingCount >= FORM_CONFIRMATIONS) switchForm(desired, now);
    }

    private void switchForm(Form form, long now) {
        this.event = "form " + this.form.name().toLowerCase(Locale.ROOT) + " -> " + form.name().toLowerCase(Locale.ROOT);
        this.form = form;
        this.pendingForm = null;
        this.pendingCount = 0;
        assignSlots(now, true);
    }

    private Form desiredForm() {
        if (isNearBottleneck() || this.width < NARROW_WIDTH) return Form.SINGLE;
        if (!this.guard) return Form.STROLL;
        return this.width >= WIDE_WIDTH ? Form.WEDGE : Form.PAIRS;
    }

    private boolean isNearBottleneck() {
        if (this.path == null) return false;
        for (MarchPath.Range range : this.path.bottlenecks()) {
            if (this.released.contains(range) || range.start() - this.anchor > BOTTLENECK_NEAR) continue;
            if (!hasPassed(range)) return true;
        }
        return false;
    }

    private void assignSlots(long now, boolean blend) {
        Map<Member, double[]> offsets = computeOffsets();
        for (int i = 0; i < this.members.size(); i++) {
            Member member = this.members.get(i);
            double[] offset = offsets.getOrDefault(member, new double[]{0.0D, 0.0D});
            if (blend && member.blendStart != Long.MIN_VALUE) {
                member.fromBack = currentBack(member, now);
                member.fromLateral = currentLateral(member, now);
            } else {
                member.fromBack = offset[0];
                member.fromLateral = offset[1];
            }
            member.blendStart = now;
            member.back = offset[0];
            member.lateral = offset[1];
            member.index = i;
        }
    }

    private Map<Member, double[]> computeOffsets() {
        Map<Member, double[]> result = new HashMap<>();
        int count = this.members.size();
        if (count == 0) return result;
        boolean scout = this.guard && count > 1 && isScout(this.members.getFirst());
        switch (this.form) {
            case SINGLE -> {
                double spacing = SINGLE_SPACING * (this.guard ? GUARD_SCALE : 1.0D);
                for (int i = 0; i < count; i++) {
                    double back = scout && i > 0 ? SCOUT_LEAD + (i - 1) * spacing : i * spacing;
                    result.put(this.members.get(i), new double[]{back, 0.0D});
                }
            }
            case STROLL -> {
                boolean trio = count >= 3 && count % 2 == 1;
                for (int i = 0; i < count; i++) {
                    double[] offset;
                    if (count == 1) {
                        offset = new double[]{0.0D, 0.0D};
                    } else if (trio && i >= count - 3) {
                        int place = i - (count - 3);
                        double back = (count - 3) / 2 * ROW_SPACING;
                        offset = place == 1 ? new double[]{back + TRIO_MIDDLE_BACK, 0.0D} : new double[]{back, place == 0 ? -TRIO_SIDE : TRIO_SIDE};
                    } else {
                        offset = new double[]{i / 2 * ROW_SPACING, i % 2 == 0 ? -STROLL_SIDE : STROLL_SIDE};
                    }
                    result.put(this.members.get(i), offset);
                }
            }
            case PAIRS -> {
                double row = ROW_SPACING * GUARD_SCALE;
                double side = PAIR_SIDE * GUARD_SCALE;
                int first = scout ? 1 : 0;
                double base = scout ? SCOUT_LEAD : 0.0D;
                if (scout) result.put(this.members.getFirst(), new double[]{0.0D, 0.0D});
                for (int i = first; i < count; i++) {
                    int place = i - first;
                    boolean alone = place % 2 == 0 && i == count - 1;
                    result.put(this.members.get(i), new double[]{base + place / 2 * row, alone ? 0.0D : place % 2 == 0 ? -side : side});
                }
            }
            case WEDGE -> computeWedge(result);
        }
        return result;
    }

    private void computeWedge(Map<Member, double[]> result) {
        Member tip = this.members.getFirst();
        result.put(tip, new double[]{0.0D, 0.0D});
        Hunter leader = this.squad.leader();
        Member leaderMember = leader != null && tip.hunter != leader ? this.byHunter.get(leader) : null;
        Deque<Member> left = new ArrayDeque<>();
        Deque<Member> right = new ArrayDeque<>();
        List<Member> center = new ArrayList<>();
        for (Member member : this.members) {
            if (member == tip || member == leaderMember) continue;
            if (member.hunter.isAlchemistClass()) {
                center.add(member);
            } else if (member.hunter.isRangedClass()) {
                right.add(member);
            } else {
                left.add(member);
            }
        }
        double row = ROW_SPACING * GUARD_SCALE;
        int rows = 0;
        for (int k = 1; leaderMember != null || !left.isEmpty() || !right.isEmpty(); k++) {
            double back = SCOUT_LEAD + (k - 1) * row;
            double side = Math.min(WEDGE_SIDE * k * GUARD_SCALE, MAX_WEDGE_SIDE);
            Member leftMember = leaderMember != null ? leaderMember : !left.isEmpty() ? left.poll() : right.poll();
            leaderMember = null;
            if (leftMember != null) result.put(leftMember, new double[]{back, -side});
            Member rightMember = !right.isEmpty() ? right.poll() : left.poll();
            if (rightMember != null) result.put(rightMember, new double[]{back, side});
            rows = k;
        }
        for (int j = 0; j < center.size(); j++) {
            result.put(center.get(j), new double[]{SCOUT_LEAD + Math.max(1, rows + j - 1) * row, 0.0D});
        }
    }

    private boolean isScout(Member member) {
        return member.hunter.isMeleeClass() && member.hunter != this.squad.leader();
    }

    private double currentBack(Member member, long now) {
        return Mth.lerp(blend(member, now), member.fromBack, member.back);
    }

    private double currentLateral(Member member, long now) {
        return Mth.lerp(blend(member, now), member.fromLateral, member.lateral);
    }

    private static double blend(Member member, long now) {
        return Mth.clamp((now - member.blendStart) / (double) FORM_BLEND, 0.0D, 1.0D);
    }

    private static double drift(double phase, int period, long now) {
        return DRIFT * Math.sin(Math.PI * 2.0D * now / period + phase);
    }

    private double backOf(Member member, long now) {
        return currentBack(member, now) + member.styleAlong + drift(member.phaseAlong, member.periodAlong, now);
    }

    public double slotS(Member member, long now) {
        return this.anchor - backOf(member, now);
    }

    public double slotLateral(Member member, long now) {
        double base = currentLateral(member, now);
        double personal = member.styleAcross + drift(member.phaseAcross, member.periodAcross, now);
        if (this.form == Form.SINGLE) personal *= SINGLE_STYLE_SHARE;
        double lateral = base + personal;
        if (Math.abs(base) >= MIN_PAIR_SIDE) {
            double sign = Math.signum(base);
            lateral = sign * Math.max(MIN_PAIR_SIDE, lateral * sign);
        }
        return lateral;
    }

    public double tempoFor(Member member, double error) {
        double tempo;
        if (error > FREE_ALONG) {
            tempo = this.baseTempo * Mth.clamp(1.0D + CATCH_UP_GAIN * (error - FREE_ALONG), MIN_TEMPO_FACTOR, MAX_TEMPO_FACTOR);
        } else if (this.state != State.MOVING) {
            tempo = 0.0D;
        } else if (error < -FREE_ALONG) {
            tempo = this.tempo * Mth.clamp(1.0D + CATCH_UP_GAIN * (error + FREE_ALONG), MIN_TEMPO_FACTOR, MAX_TEMPO_FACTOR);
        } else {
            tempo = this.tempo;
        }
        return tempo * member.styleSpeed;
    }

    public boolean isGathering() {
        return this.state == State.PAUSED && !this.guard && this.members.size() >= 2;
    }

    public @Nullable Vec3 facingFor(Member member, long now) {
        if (this.state == State.PAUSED && isGathering() && this.path != null) return this.path.end().add(0.0D, EYE_HEIGHT, 0.0D);
        if (this.state == State.PAUSED && this.guard) {
            Float yaw = this.squad.watch().yawFor(member.hunter);
            if (yaw != null) return member.hunter.getEyePosition().add(Vec3.directionFromRotation(0.0F, yaw).scale(WATCH_DISTANCE));
        }
        if (this.holding != null && this.path != null && member.index == 0 && member.mode == Mode.HOLD) {
            return this.path.pointAt(this.holding.start()).add(0.0D, EYE_HEIGHT, 0.0D);
        }
        return null;
    }

    public boolean isRowPartner(Hunter hunter, Hunter other) {
        if (this.form != Form.STROLL || this.state == State.PAUSED) return false;
        Member a = this.byHunter.get(hunter);
        Member b = this.byHunter.get(other);
        return a != null && b != null && Math.round(a.back / ROW_SPACING) == Math.round(b.back / ROW_SPACING);
    }

    public @Nullable BlockPos findFloor(Level level, Vec3 point, int referenceY, Hunter hunter) {
        int x = Mth.floor(point.x);
        int z = Mth.floor(point.z);
        for (int dy : new int[]{0, 1, -1}) {
            BlockPos pos = new BlockPos(x, referenceY + dy, z);
            if (isStandable(level, pos, hunter)) return pos;
        }
        return null;
    }

    private boolean isStandable(Level level, BlockPos pos, Hunter hunter) {
        long now = level.getGameTime();
        if (now >= this.standableExpiry) {
            this.standable.clear();
            this.standableExpiry = now + STANDABLE_CACHE_TICKS;
        }
        return this.standable.computeIfAbsent(pos.asLong(), _ -> evaluateStandable(level, pos, hunter));
    }

    private static boolean evaluateStandable(Level level, BlockPos pos, Hunter hunter) {
        BlockPos head = pos.above();
        BlockState headState = level.getBlockState(head);
        if (!headState.getCollisionShape(level, head).isEmpty() || !headState.getFluidState().isEmpty()) return false;
        if (!level.getFluidState(pos).isEmpty()) return false;
        return WalkNodeEvaluator.getPathTypeStatic(new PathfindingContext(level, hunter), pos.mutable()) == PathType.WALKABLE;
    }

    private int measureWidth(ServerLevel level) {
        if (this.path == null || this.members.isEmpty()) return WIDTH_REACH * 2 + 1;
        Hunter probe = this.members.getFirst().hunter;
        int narrowest = WIDTH_REACH * 2 + 1;
        double from = Math.max(0.0D, this.anchor);
        double to = Math.min(this.path.length(), from + WIDTH_LOOKAHEAD);
        for (double s = from; s <= to; s += WIDTH_STEP) {
            Vec3 point = this.path.pointAt(s);
            Vec3 side = this.path.sideAt(s);
            int width = 1 + reach(level, point, side, probe) + reach(level, point, side.reverse(), probe);
            narrowest = Math.min(narrowest, width);
        }
        return narrowest;
    }

    private int reach(ServerLevel level, Vec3 point, Vec3 direction, Hunter probe) {
        int y = Mth.floor(point.y);
        int count = 0;
        for (int k = 1; k <= WIDTH_REACH; k++) {
            BlockPos floor = findFloor(level, point.add(direction.scale(k)), y, probe);
            if (floor == null) break;
            y = floor.getY();
            count++;
        }
        return count;
    }

    public List<SlotMark> slotMarks(long now) {
        List<SlotMark> marks = new ArrayList<>();
        if (this.path == null) return marks;
        for (Member member : this.members) {
            if (this.state == State.PAUSED && isGathering() && member.circle != null) {
                marks.add(new SlotMark(member.hunter, member.circle, this.path.directionAt(this.path.length())));
                continue;
            }
            double s = slotS(member, now);
            marks.add(new SlotMark(member.hunter, this.path.pointAt(s).add(this.path.sideAt(s).scale(slotLateral(member, now))), this.path.directionAt(s)));
        }
        return marks;
    }

    public @Nullable Member member(Hunter hunter) {
        return this.byHunter.get(hunter);
    }

    public List<Member> members() {
        return this.members;
    }

    public @Nullable MarchPath path() {
        return this.path;
    }

    public int version() {
        return this.version;
    }

    public double anchor() {
        return this.anchor;
    }

    public double tempo() {
        return this.tempo;
    }

    public double baseTempo() {
        return this.baseTempo;
    }

    public State state() {
        return this.state;
    }

    public Form form() {
        return this.form;
    }

    public int width() {
        return this.width;
    }

    public boolean isGuard() {
        return this.guard;
    }

    public boolean isPair() {
        return this.pair;
    }

    public boolean isPaused() {
        return this.state != State.MOVING;
    }

    public boolean isFinished() {
        return this.state == State.FINISHED;
    }

    public long pauseLeft(long now) {
        return Math.max(0L, this.pauseUntil - now);
    }

    public MarchPath.@Nullable Range holding() {
        return this.holding;
    }

    public long holdTicks(long now) {
        return this.holding != null ? now - this.holdStart : 0L;
    }

    public boolean isHeld() {
        return this.held;
    }

    public @Nullable BlockPos tether() {
        return this.tether;
    }

    public boolean isIgnored(Hunter hunter) {
        return this.ignored.contains(hunter);
    }

    public long lagWaitTicks(long now) {
        return this.lagWaitStart < 0L ? 0L : now - this.lagWaitStart;
    }

    public String event() {
        return this.event;
    }

    public boolean contains(Hunter hunter) {
        return this.byHunter.containsKey(hunter);
    }

    public void remove(Hunter hunter) {
        Member member = this.byHunter.remove(hunter);
        if (member != null) this.members.remove(member);
    }
}
