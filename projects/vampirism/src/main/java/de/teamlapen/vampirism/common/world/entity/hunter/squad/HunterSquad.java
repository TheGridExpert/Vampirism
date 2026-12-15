package de.teamlapen.vampirism.common.world.entity.hunter.squad;

import de.teamlapen.vampirism.common.core.ModMemoryTypes;
import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import de.teamlapen.vampirism.common.world.entity.hunter.HunterPost;
import de.teamlapen.vampirism.common.world.entity.hunter.LookoutSpots;
import de.teamlapen.vampirism.common.world.entity.hunter.crucifix.CrucifixOrders;
import de.teamlapen.vampirism.common.world.entity.hunter.hearing.HeardSounds;
import de.teamlapen.vampirism.common.world.entity.hunter.hearing.NoiseCheck;
import de.teamlapen.vampirism.common.world.entity.hunter.routine.PastimePlanner;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.firing.FiringPositions;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.march.MarchPath;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.march.SquadMarch;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.retreat.SquadRetreat;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.tactic.FocusFireTactic;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.tactic.MarchTactic;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.tactic.NoiseCheckTactic;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.tactic.RetreatTactic;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.tactic.UnreachableTactic;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.tactic.VillageCaptureTactic;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.tactic.WoundedTactic;
import de.teamlapen.vampirism.common.world.entity.hunter.village.VillageSweep;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.schedule.Activity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.*;

public class HunterSquad {

    private static final int STABLE_SIZE = 5;
    private static final double MEMBER_BASE_STRENGTH = 5.0D;
    private static final double TRANSFER_COST = 4.0D;
    private static final double COMPOSITION_PENALTY = 6.0D;
    private static final double MIN_REBALANCE_GAIN = 4.0D;
    private static final int REBALANCE_RECHECK = 200;
    private static final int THINK_INTERVAL = 10;
    private static final int REDUCED_THINK_INTERVAL = 40;
    private static final int ORDER_TTL = 30; // TTL = time to live: ticks before a squad order expires from a hunter's memory
    private static final double MAX_LEADER_DISTANCE = 40.0D;
    private static final Comparator<Hunter> LEADER_ORDER = Comparator.comparing((Hunter hunter) -> !hunter.isAlchemistClass()).thenComparingInt(HunterSquad::calculateLeadershipScore);
    private static final double HEADING_MIN_SPEED_SQR = 0.0004D;
    private static final int GUARD_DURATION = 600;
    private static final int THREAT_MEMORY = 60;
    private static final double POST_STRAGGLER_MARGIN = 8.0D;
    private static final int BANNER_MIN_SIZE = 5;
    private static final int MAX_CACHED_ZONES = 4;
    private static final int BANNER_SUMMON_CHANCE = 60;
    private static final int BANNER_COOLDOWN = 6000;
    private static final double BANNER_RECOVERY_RANGE = 32.0D;
    private static final int BANNER_RECOVERY_TIMEOUT = 600;
    private static final double PAIR_RANGE = 16.0D;

    private final UUID id;
    private final int thinkOffset;
    private final List<Hunter> members = new ArrayList<>();
    private @Nullable Hunter leader;
    private SquadStrategy strategy = GeneralStrategy.INSTANCE;
    private Vec3 heading = new Vec3(1, 0, 0);
    private boolean disbanded;
    private long guardUntil;
    private boolean wasEngaged;
    private final Map<LivingEntity, Long> rememberedThreats = new HashMap<>();
    private final Map<LivingEntity, Long> heldBack = new HashMap<>();
    private int threatCount;
    private long bannerCooldownUntil;
    private @Nullable ItemEntity droppedBanner;
    private int bannerPursuitTicks;
    private final Set<UUID> abandonedBanners = new HashSet<>();
    private final Map<Hunter, BlockPos> lookoutClaims = new HashMap<>();
    private final Map<PatrolArea, PatrolZone> patrolZones = new HashMap<>();
    private final Map<HunterSquad, RebalanceCheck> rebalanceChecks = new HashMap<>();
    private final UnreachableThreats unreachable = new UnreachableThreats(this);
    private final HeardSounds heardSounds = new HeardSounds();
    private final NoiseCheck noiseCheck = new NoiseCheck(this);
    private final LostThreats lostThreats = new LostThreats();
    private final FiringPositions firing = new FiringPositions(this);
    private @Nullable VillageSweep villageSweep;
    private final CrucifixOrders crucifixOrders = new CrucifixOrders();
    private final SquadRetreat retreat = new SquadRetreat(this);
    private final WatchSectors watch = new WatchSectors(this);
    private final SquadMarch march = new SquadMarch(this);
    private final List<SquadMarch> pairs = new ArrayList<>();
    private boolean hadLoneOrders;

    private HunterSquad(UUID id) {
        this.id = id;
        this.thinkOffset = Math.floorMod(id.hashCode(), THINK_INTERVAL);
    }

    public static void tickMember(ServerLevel level, Hunter hunter) {
        HunterSquad squad = hunter.getSquad();
        if (squad == null || squad.disbanded || !squad.members.contains(hunter)) {
            UUID id = squad == null && hunter.getSquadId() != null ? hunter.getSquadId() : UUID.randomUUID();
            squad = new HunterSquad(id);
            squad.addMember(hunter);
        }

        squad.tickForMember(level, hunter);
    }

    private void tickForMember(ServerLevel level, Hunter hunter) {
        if (this.leader == null || !isActiveMember(this.leader, level)) {
            this.members.removeIf(member -> !isActiveMember(member, level));
            electLeader();
        }

        if (hunter != this.leader) return;
        this.march.tick(level);
        for (SquadMarch pair : this.pairs) {
            pair.tick(level);
        }
        int interval = this.members.stream().allMatch(Hunter::isReducedAi) ? REDUCED_THINK_INTERVAL : THINK_INTERVAL;
        if ((level.getGameTime() + this.thinkOffset) % interval != 0) return;

        planOrders(level);
    }

    public SquadMarch march() {
        return this.march;
    }

    public List<SquadMarch> pairs() {
        return Collections.unmodifiableList(this.pairs);
    }

    public @Nullable SquadMarch pairOf(Hunter hunter) {
        for (SquadMarch pair : this.pairs) {
            if (pair.contains(hunter)) return pair;
        }
        return null;
    }

    public void removePair(SquadMarch pair) {
        this.pairs.remove(pair);
    }

    public void clearPairs() {
        this.pairs.clear();
    }

    public boolean proposePair(ServerLevel level, Hunter initiator, BlockPos target) {
        if (post() == null || this.members.size() < 2 || pairOf(initiator) != null || !MarchTactic.canMarch(initiator)) return false;
        Hunter partner = this.members.stream()
                .filter(member -> member != initiator && pairOf(member) == null && isIdleForPair(member) && member.distanceTo(initiator) <= PAIR_RANGE)
                .min(Comparator.comparingDouble(initiator::distanceToSqr))
                .orElse(null);
        if (partner == null) return false;

        SquadMarch pair = SquadMarch.pair(this, initiator, partner, target, level.getGameTime());
        pair.plan(level, List.of(initiator, partner), false, null, false);
        if (pair.isFinished()) return false;
        this.pairs.add(pair);
        for (Hunter hunter : List.of(initiator, partner)) {
            hunter.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
            hunter.getBrain().setMemoryWithExpiry(ModMemoryTypes.SQUAD_MARCH.get(), pair, ORDER_TTL);
        }
        return true;
    }

    private static boolean isIdleForPair(Hunter hunter) {
        Brain<Hunter> brain = hunter.getBrain();
        return MarchTactic.canMarch(hunter) && brain.isActive(Activity.IDLE)
                && !brain.hasMemoryValue(MemoryModuleType.WALK_TARGET)
                && !brain.hasMemoryValue(ModMemoryTypes.LOOKOUT_SPOT.get())
                && !brain.hasMemoryValue(ModMemoryTypes.SQUAD_POSITION.get())
                && !hunter.getGaze().attention().wantsToListen(hunter.level().getGameTime());
    }

    private void planOrders(ServerLevel level) {
        this.members.removeIf(member -> !isActiveMember(member, level));
        if (this.leader == null || !this.members.contains(this.leader)) electLeader();
        if (this.leader == null) return;

        updateHeading();
        kickStragglers();
        dismissExcessMembers();
        mergeWithVisibleSquads(level.getGameTime());
        promoteStrongerLeader();
        updateBanner(level);
        PastimePlanner.tick(level, this);
        this.unreachable.tick(level);
        this.heardSounds.tick(level.getGameTime());
        this.firing.tick(level.getGameTime());
        if (this.unreachable.hasActive(UnreachableThreats.Response.COVER)) {
            this.guardUntil = level.getGameTime() + GUARD_DURATION;
        }
        this.watch.tick(level.getGameTime());

        if (isApproachingVillage()) {
            this.march.reset();
            this.pairs.clear();
            SquadContext context = SquadContext.create(level, this);
            VillageCaptureTactic.approach(context);
            context.applyOrders(ORDER_TTL);
            this.hadLoneOrders = true;
            return;
        }

        if (isDeparting()) {
            SquadContext context = SquadContext.create(level, this);
            if (!context.hasThreats()) {
                this.march.reset();
                this.pairs.clear();
                for (Hunter member : context.freeMembers(member -> member.getDeparture().isDeparting())) {
                    Vec3 destination = member.getDeparture().destination();
                    if (destination != null) context.claimOrder(member).position(destination);
                }
                context.applyOrders(ORDER_TTL);
                this.hadLoneOrders = true;
                return;
            }
        }

        if (this.members.size() < 2) {
            this.march.reset();
            this.pairs.clear();
            planLoneOrders(level);
            return;
        }

        SquadContext context = SquadContext.create(level, this);
        rememberThreats(context.getReportedThreats(), level.getGameTime());
        this.lostThreats.observe(context.getReportedThreats(), level.getGameTime());
        this.threatCount = context.threats().size();
        if (context.hasThreats()) {
            this.guardUntil = level.getGameTime() + GUARD_DURATION;
        }
        this.strategy.tick(context);
        context.applyOrders(ORDER_TTL);
        boolean engaged = context.hasThreats() || isOnGuard(level.getGameTime());
        if (engaged != this.wasEngaged) {
            this.wasEngaged = engaged;
            for (Hunter member : this.members) {
                if (member != this.leader) member.getGaze().glanceAtLeader(this.leader);
            }
        }
    }

    private void planLoneOrders(ServerLevel level) {
        if (this.members.isEmpty()) return;
        SquadContext context = SquadContext.create(level, this);
        this.threatCount = context.threats().size();
        this.lostThreats.observe(context.getReportedThreats(), level.getGameTime());
        RetreatTactic.INSTANCE.apply(context);
        WoundedTactic.INSTANCE.apply(context);
        boolean shooting = this.members.getFirst().isRangedClass() && this.members.getFirst().getBrain().hasMemoryValue(MemoryModuleType.ATTACK_TARGET);
        if (shooting) FocusFireTactic.INSTANCE.apply(context);
        UnreachableTactic.INSTANCE.apply(context);
        NoiseCheckTactic.INSTANCE.apply(context);
        VillageCaptureTactic.INSTANCE.apply(context);
        boolean ordered = context.hasOrders();
        if (ordered || this.hadLoneOrders) context.applyOrders(ORDER_TTL);
        this.hadLoneOrders = ordered;
    }

    public UnreachableThreats unreachable() {
        return this.unreachable;
    }

    public LostThreats lostThreats() {
        return this.lostThreats;
    }

    public HeardSounds heardSounds() {
        return this.heardSounds;
    }

    public NoiseCheck noiseCheck() {
        return this.noiseCheck;
    }

    public FiringPositions firing() {
        return this.firing;
    }

    public VillageSweep villageSweep(ServerLevel level, BlockPos totem, AABB area) {
        if (this.villageSweep == null || !this.villageSweep.isFor(totem)) this.villageSweep = VillageSweep.create(level, totem, area);
        return this.villageSweep;
    }

    public CrucifixOrders crucifixOrders() {
        return this.crucifixOrders;
    }

    public SquadRetreat retreat() {
        return this.retreat;
    }

    public WatchSectors watch() {
        return this.watch;
    }

    public void raiseGuard(long gameTime) {
        this.guardUntil = Math.max(this.guardUntil, gameTime + GUARD_DURATION);
    }

    private void rememberThreats(List<LivingEntity> threats, long gameTime) {
        for (LivingEntity threat : threats) {
            this.rememberedThreats.put(threat, gameTime);
        }
    }

    public void holdBack(LivingEntity provoker, long until) {
        this.heldBack.merge(provoker, until, Math::max);
    }

    public boolean isHeldBack(LivingEntity threat, long gameTime) {
        this.heldBack.entrySet().removeIf(entry -> gameTime >= entry.getValue() || !entry.getKey().isAlive());
        return this.heldBack.containsKey(threat);
    }

    public Set<LivingEntity> getRememberedThreats(long gameTime) {
        this.rememberedThreats.entrySet().removeIf(entry -> gameTime - entry.getValue() > THREAT_MEMORY || !entry.getKey().isAlive());
        return this.rememberedThreats.keySet();
    }

    public int threatCount() {
        return this.threatCount;
    }

    private void updateHeading() {
        MarchPath path = this.march.path();
        if (path != null && this.march.state() == SquadMarch.State.MOVING) {
            this.heading = path.directionAt(this.march.anchor());
            return;
        }
        Vec3 movement = this.leader.getDeltaMovement();
        Vec3 horizontal = new Vec3(movement.x, 0, movement.z);
        if (horizontal.lengthSqr() > HEADING_MIN_SPEED_SQR) {
            this.heading = horizontal.normalize();
        }
    }

    private void kickStragglers() {
        if (this.leader.isFighting()) return;

        HunterPost post = post();
        for (Hunter member : List.copyOf(this.members)) {
            if (member == this.leader || member.distanceTo(this.leader) <= MAX_LEADER_DISTANCE) continue;
            if (post != null && post.equals(member.getPost()) && post.contains(member.blockPosition(), POST_STRAGGLER_MARGIN)) continue;

            detachMember(member);
        }
    }

    private void dismissExcessMembers() {
        int excess = this.members.size() - maxSize();
        if (excess <= 0) return;

        this.members.stream()
                .filter(member -> member != this.leader)
                .sorted(Comparator.comparingInt(HunterSquad::calculateLeadershipScore))
                .limit(excess)
                .toList()
                .forEach(this::detachMember);
    }

    public int maxSize() {
        return this.leader != null ? this.leader.getMaxSquadSize() : Hunter.BASE_SQUAD_SIZE;
    }

    private void mergeWithVisibleSquads(long gameTime) {
        Set<HunterSquad> visible = new LinkedHashSet<>();
        for (Hunter member : this.members) {
            for (LivingEntity seen : member.getBrain().getMemory(ModMemoryTypes.NEAREST_VISIBLE_HUNTERS.get()).orElse(List.of())) {
                if (!(seen instanceof Hunter other) || !other.isAlive()) continue;

                HunterSquad otherSquad = other.getSquad();
                if (otherSquad == null || otherSquad == this || otherSquad.disbanded || !otherSquad.members.contains(other)) continue;
                visible.add(otherSquad);
            }
        }

        for (HunterSquad other : visible) {
            if (this.disbanded || this.leader == null || isRetreating()) return;
            if (other.disbanded || other.isRetreating() || other.isApproachingVillage() != isApproachingVillage() || other.isDeparting() != isDeparting()) continue;

            if (shouldAbsorb(other)) {
                absorbSquad(other);
            } else if (!other.shouldAbsorb(this) && needsRebalanceCheck(other, gameTime)) {
                rebalanceWith(other);
            }
        }
    }

    private boolean needsRebalanceCheck(HunterSquad other, long gameTime) {
        this.rebalanceChecks.entrySet().removeIf(entry -> entry.getKey().disbanded || gameTime - entry.getValue().time() >= REBALANCE_RECHECK);
        RebalanceCheck check = new RebalanceCheck(rosterSignature(), other.rosterSignature(), gameTime);
        RebalanceCheck previous = this.rebalanceChecks.get(other);
        if (previous != null && previous.matches(check) && gameTime - previous.time() < REBALANCE_RECHECK) return false;

        this.rebalanceChecks.put(other, check);
        return true;
    }

    private int rosterSignature() {
        return 31 * this.members.hashCode() + System.identityHashCode(this.leader);
    }

    private record RebalanceCheck(int ownRoster, int otherRoster, long time) {

        boolean matches(RebalanceCheck other) {
            return this.ownRoster == other.ownRoster && this.otherRoster == other.otherRoster;
        }
    }

    private void rebalanceWith(HunterSquad other) {
        if (other.leader == null || this.leader.isFighting() || other.leader.isFighting()) return;

        List<List<Hunter>> outgoing = listTransfers(this.members, other.leader);
        List<List<Hunter>> incoming = listTransfers(other.members, this.leader);
        double bestCost = calculateSplitCost(this.members, other.members, 0) - MIN_REBALANCE_GAIN;
        List<Hunter> bestOut = null;
        List<Hunter> bestIn = null;

        for (List<Hunter> out : outgoing) {
            for (List<Hunter> in : incoming) {
                if (out.isEmpty() && in.isEmpty()) continue;

                List<Hunter> here = new ArrayList<>(this.members);
                here.removeAll(out);
                here.addAll(in);
                List<Hunter> there = new ArrayList<>(other.members);
                there.removeAll(in);
                there.addAll(out);
                if (!isValidSplit(here, this.members.size()) || !isValidSplit(there, other.members.size())) continue;

                double cost = calculateSplitCost(here, there, out.size() + in.size());
                if (cost < bestCost) {
                    bestCost = cost;
                    bestOut = out;
                    bestIn = in;
                }
            }
        }

        if (bestOut == null) return;
        transfer(bestOut, this, other);
        transfer(bestIn, other, this);
        electLeader();
        other.electLeader();
    }

    private static List<List<Hunter>> listTransfers(List<Hunter> members, Hunter destinationLeader) {
        List<Hunter> movable = members.stream()
                .filter(member -> !member.isWounded())
                .filter(member -> member.distanceTo(destinationLeader) < MAX_LEADER_DISTANCE)
                .toList();

        List<List<Hunter>> transfers = new ArrayList<>();
        transfers.add(List.of());
        for (int i = 0; i < movable.size(); i++) {
            transfers.add(List.of(movable.get(i)));
            for (int j = i + 1; j < movable.size(); j++) {
                transfers.add(List.of(movable.get(i), movable.get(j)));
            }
        }
        return transfers;
    }

    private static boolean isValidSplit(List<Hunter> squad, int originalSize) {
        if (squad.isEmpty() || squad.size() < Math.min(originalSize, STABLE_SIZE)) return false;
        Hunter leader = squad.stream().max(LEADER_ORDER).orElseThrow();
        return squad.size() <= leader.getMaxSquadSize();
    }

    private static double calculateSplitCost(List<Hunter> first, List<Hunter> second, int transfers) {
        return Math.abs(calculateStrength(first) - calculateStrength(second)) + transfers * TRANSFER_COST + calculateCompositionPenalty(first) + calculateCompositionPenalty(second);
    }

    private static double calculateStrength(List<Hunter> squad) {
        double strength = 0;
        for (Hunter member : squad) {
            strength += MEMBER_BASE_STRENGTH + member.getFactionLevel();
        }
        return strength;
    }

    private static double calculateCompositionPenalty(List<Hunter> squad) {
        if (squad.size() < 2) return 0;
        boolean hasRanged = squad.stream().anyMatch(Hunter::isRangedClass);
        boolean hasMelee = squad.stream().anyMatch(Hunter::isMeleeClass);
        return hasRanged && hasMelee ? 0 : COMPOSITION_PENALTY;
    }

    private static void transfer(List<Hunter> hunters, HunterSquad from, HunterSquad to) {
        for (Hunter hunter : hunters) {
            from.members.remove(hunter);
            clearOrders(hunter);
            to.addMember(hunter);
        }
    }

    private boolean shouldAbsorb(HunterSquad other) {
        boolean sameId = other.id.equals(this.id);
        if (!sameId && this.members.size() + other.members.size() > Math.max(maxSize(), other.maxSize())) {
            return false;
        }

        if (this.members.size() != other.members.size()) {
            return this.members.size() > other.members.size();
        }

        return sameId || this.id.compareTo(other.id) < 0;
    }

    private void absorbSquad(HunterSquad other) {
        for (Hunter hunter : other.members) {
            addMember(hunter);
        }
        this.unreachable.absorb(other.unreachable);
        this.heardSounds.absorb(other.heardSounds);
        this.lostThreats.absorb(other.lostThreats);
        this.firing.absorb(other.firing);
        this.retreat.absorb(other.retreat);
        other.members.clear();
        other.leader = null;
        other.disbanded = true;
        other.march.reset();
        other.pairs.clear();
    }

    private void addMember(Hunter hunter) {
        if (!this.members.contains(hunter)) {
            this.members.add(hunter);
            this.unreachable.onMemberJoined();
        }
        hunter.setSquad(this);
        this.bannerCooldownUntil = Math.max(this.bannerCooldownUntil, hunter.getBannerCooldownUntil());
    }

    public void releaseForDeparture(Hunter hunter) {
        if (!this.members.contains(hunter)) return;
        if (this.members.stream().allMatch(member -> member.getDeparture().isDeparting())) return;
        detachMember(hunter);
    }

    public boolean isDeparting() {
        return this.leader != null && this.leader.getDeparture().isDeparting();
    }

    private void detachMember(Hunter hunter) {
        this.members.remove(hunter);
        clearOrders(hunter);
        new HunterSquad(UUID.randomUUID()).addMember(hunter);
    }

    private static void clearOrders(Hunter hunter) {
        hunter.getBrain().eraseMemory(ModMemoryTypes.SQUAD_TARGET.get());
        hunter.getBrain().eraseMemory(ModMemoryTypes.SQUAD_POSITION.get());
        hunter.getBrain().eraseMemory(ModMemoryTypes.SQUAD_WITHDRAW.get());
        hunter.getBrain().eraseMemory(ModMemoryTypes.SQUAD_PATROL_AREA.get());
        hunter.getBrain().eraseMemory(ModMemoryTypes.SQUAD_HURRY.get());
        hunter.getBrain().eraseMemory(ModMemoryTypes.SQUAD_MARCH.get());
    }

    private void electLeader() {
        this.leader = this.members.stream().max(LEADER_ORDER).orElse(null);
    }

    private void promoteStrongerLeader() {
        for (Hunter member : this.members) {
            if (LEADER_ORDER.compare(member, this.leader) > 0) {
                this.leader = member;
            }
        }
    }

    private void updateBanner(ServerLevel level) {
        handBannersToLeader();

        long gameTime = level.getGameTime();
        if (this.leader.hasBanner()) {
            setDroppedBanner(null);
            if (gameTime >= this.bannerCooldownUntil) this.leader.makeBannerOminous();
            return;
        }

        setDroppedBanner(isRecoverable(level, this.droppedBanner) ? this.droppedBanner : searchForDroppedBanner(level));
        if (this.droppedBanner != null) return;

        if (this.members.size() >= BANNER_MIN_SIZE && gameTime >= this.bannerCooldownUntil && !isRetreating() && level.getRandom().nextInt(BANNER_SUMMON_CHANCE) == 0) {
            this.leader.equipBanner(Hunter.createSquadBanner(level), true);
        }
    }

    private void handBannersToLeader() {
        for (Hunter member : this.members) {
            if (member == this.leader || !member.hasBanner()) continue;

            boolean ominous = member.hasOminousBanner();
            ItemStack banner = member.removeBanner();
            if (!this.leader.hasBanner()) {
                this.leader.equipBanner(banner, ominous);
            } else if (ominous) {
                this.leader.makeBannerOminous();
            }
        }
    }

    public void startBannerCooldown(long gameTime) {
        this.bannerCooldownUntil = gameTime + BANNER_COOLDOWN;
        for (Hunter member : this.members) {
            member.setBannerCooldownUntil(this.bannerCooldownUntil);
        }
    }

    public void onBannerDropped(ItemEntity banner) {
        setDroppedBanner(banner);
    }

    private void setDroppedBanner(@Nullable ItemEntity banner) {
        if (banner != this.droppedBanner) this.bannerPursuitTicks = 0;
        this.droppedBanner = banner;
    }

    public void tickBannerPursuit() {
        if (this.droppedBanner == null) return;
        this.bannerPursuitTicks++;
        if (this.bannerPursuitTicks < BANNER_RECOVERY_TIMEOUT) return;

        this.abandonedBanners.add(this.droppedBanner.getUUID());
        setDroppedBanner(null);
    }

    public @Nullable ItemEntity findDroppedBanner(ServerLevel level) {
        return isRecoverable(level, this.droppedBanner) ? this.droppedBanner : null;
    }

    private @Nullable ItemEntity searchForDroppedBanner(ServerLevel level) {
        this.abandonedBanners.removeIf(id -> level.getEntity(id) == null);
        return level.getEntitiesOfClass(ItemEntity.class, this.leader.getBoundingBox().inflate(BANNER_RECOVERY_RANGE), banner -> isRecoverable(level, banner)).stream()
                .min(Comparator.comparingDouble(this.leader::distanceToSqr))
                .orElse(null);
    }

    private boolean isRecoverable(ServerLevel level, @Nullable ItemEntity banner) {
        if (banner == null || this.leader == null) return false;
        if (banner.isRemoved() || level.getEntity(banner.getId()) != banner || !Hunter.isBanner(banner.getItem())) return false;
        if (banner.getOwner() instanceof Player || this.abandonedBanners.contains(banner.getUUID())) return false;
        return banner.distanceTo(this.leader) <= BANNER_RECOVERY_RANGE;
    }

    public long bannerCooldownUntil() {
        return this.bannerCooldownUntil;
    }

    private static int calculateLeadershipScore(Hunter hunter) {
        return hunter.getFactionLevel();
    }

    private static boolean isActiveMember(Hunter hunter, ServerLevel level) {
        return hunter.isAlive() && !hunter.isRemoved() && hunter.level() == level;
    }

    public UUID id() {
        return this.id;
    }

    public List<Hunter> members() {
        return Collections.unmodifiableList(this.members);
    }

    public @Nullable Hunter leader() {
        return this.leader;
    }

    public Vec3 heading() {
        return this.heading;
    }

    public boolean isRetreating() {
        return this.retreat.isWithdrawing();
    }

    public boolean isOnGuard(long gameTime) {
        return gameTime < this.guardUntil;
    }

    public PatrolZone getPatrolZone(ServerLevel level, PatrolArea area) {
        long gameTime = level.getGameTime();
        this.patrolZones.values().removeIf(zone -> zone.isExpired(gameTime));
        PatrolZone zone = this.patrolZones.get(area);
        if (zone == null) {
            if (this.patrolZones.size() >= MAX_CACHED_ZONES) this.patrolZones.clear();
            zone = PatrolZone.scan(level, area);
            this.patrolZones.put(area, zone);
        }
        return zone;
    }

    public boolean claimLookoutSpot(Hunter hunter, BlockPos spot) {
        this.lookoutClaims.keySet().removeIf(member -> !this.members.contains(member));
        for (Map.Entry<Hunter, BlockPos> claim : this.lookoutClaims.entrySet()) {
            if (claim.getKey() != hunter && claim.getValue().closerThan(spot, LookoutSpots.MIN_SPOT_SPACING)) return false;
        }
        this.lookoutClaims.put(hunter, spot);
        return true;
    }

    public void releaseLookoutSpot(Hunter hunter) {
        this.lookoutClaims.remove(hunter);
    }

    public boolean isApproachingVillage() {
        return this.leader != null && this.leader.getVillageCapture().isApproaching();
    }

    public @Nullable HunterPost post() {
        if (this.leader != null && this.leader.getPost() != null) return this.leader.getPost();
        for (Hunter member : this.members) {
            HunterPost post = member.getPost();
            if (post != null) return post;
        }
        return null;
    }

    public SquadStrategy strategy() {
        return this.strategy;
    }

    public void setStrategy(SquadStrategy strategy) {
        this.strategy = strategy;
    }
}
