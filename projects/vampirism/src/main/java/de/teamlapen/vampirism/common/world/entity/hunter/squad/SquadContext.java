package de.teamlapen.vampirism.common.world.entity.hunter.squad;

import de.teamlapen.vampirism.common.core.ModFactions;
import de.teamlapen.vampirism.common.world.entity.villager.VillagerMilitia;
import net.minecraft.world.entity.npc.villager.Villager;
import de.teamlapen.vampirism.common.world.entity.hunter.brain.HunterAi;
import de.teamlapen.vampirism.common.core.ModMemoryTypes;
import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import de.teamlapen.vampirism.common.world.entity.hunter.brain.HunterThreats;
import de.teamlapen.vampirism.common.world.entity.hunter.lantern.HunterLantern;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.Unit;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.pathfinder.PathfindingContext;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.*;
import java.util.function.Predicate;

public class SquadContext {

    public static final double ENGAGE_RADIUS = 24.0D;
    public static final double IMPORTANT_ENGAGE_RADIUS = 40.0D;
    private static final double INVINCIBLE_RADIUS = 48.0D;
    private static final double SHOT_DROP = 0.1D;
    private static final double[] SHOT_HEIGHT_FRACTIONS = {0.5D, 0.75D, 0.25D, 0.9D};
    private static final int SAFE_SPOT_RADIUS = 6;
    private static final double HUNTER_EYE_HEIGHT = 1.6D;
    private static final int MAX_SURFACE_HEIGHT_DIFFERENCE = 6;
    private static final int[] VERTICAL_OFFSETS = {0, 1, -1, 2, -2, 3, -3};
    private static final List<int[]> SAFE_SPOT_OFFSETS = createSafeSpotOffsets();

    private final ServerLevel level;
    private final HunterSquad squad;
    private final List<Hunter> members;
    private final List<LivingEntity> threats;
    private final List<LivingEntity> invincibleThreats = new ArrayList<>();
    private final Vec3 squadCenter;
    private final @Nullable Vec3 threatCenter;
    private final Vec3 front;
    private final Map<Hunter, SquadOrder> orders = new HashMap<>();
    private final Map<LivingEntity, Hunter> victims = new HashMap<>();
    private final Set<LivingEntity> wardAttackers = new HashSet<>();
    private final Map<LivingEntity, Double> spotterDistances = new LinkedHashMap<>();
    private final Set<LivingEntity> reportedThreats = new HashSet<>();
    private final Map<Long, Boolean> safeSpots = new HashMap<>();
    private final Set<LivingEntity> shooterThreats = new HashSet<>();
    private @Nullable PathfindingContext pathfindingContext;

    private SquadContext(ServerLevel level, HunterSquad squad) {
        this.level = level;
        this.squad = squad;
        this.members = List.copyOf(squad.members());
        this.squadCenter = averagePosition(this.members);
        this.threats = collectThreats();
        List<LivingEntity> all = new ArrayList<>(this.threats);
        all.addAll(this.invincibleThreats);
        this.threatCenter = all.isEmpty() ? null : averagePosition(all);
        this.front = computeFront();
        for (LivingEntity threat : this.threats) {
            if (threat instanceof Mob mob && mob.getTarget() instanceof Hunter victim && this.members.contains(victim)) {
                this.victims.put(threat, victim);
            }
            if (threat instanceof Mob mob && mob.getTarget() != null && VillagerMilitia.isDefending(mob.getTarget(), ModFactions.HUNTER)) {
                this.wardAttackers.add(threat);
            }
        }
    }

    public boolean isAttackingWard(LivingEntity threat) {
        return this.wardAttackers.contains(threat);
    }

    public @Nullable Hunter getVictimOf(LivingEntity threat) {
        return this.victims.get(threat);
    }

    public void markShooterThreat(LivingEntity threat) {
        this.shooterThreats.add(threat);
    }

    public boolean isThreateningShooter(LivingEntity threat) {
        return this.shooterThreats.contains(threat);
    }

    public boolean isRelaxed() {
        return !hasThreats() && !this.squad.isOnGuard(this.level.getGameTime());
    }

    public static SquadContext create(ServerLevel level, HunterSquad squad) {
        return new SquadContext(level, squad);
    }

    private List<LivingEntity> collectThreats() {
        for (Hunter member : this.members) {
            Brain<Hunter> brain = member.getBrain();
            brain.getMemory(ModMemoryTypes.NEAREST_VISIBLE_HOSTILES.get()).ifPresent(seen -> seen.forEach(threat -> recordSpotting(threat, member)));
            brain.getMemory(MemoryModuleType.ATTACK_TARGET).ifPresent(threat -> recordSpotting(threat, member));
            brain.getMemory(MemoryModuleType.NEAREST_PLAYERS).ifPresent(players -> players.forEach(player -> {
                if (HunterThreats.isPursuer(member, player)) recordSpotting(player, member);
            }));
        }
        this.reportedThreats.addAll(this.spotterDistances.keySet());

        for (LivingEntity remembered : this.squad.getRememberedThreats(this.level.getGameTime())) {
            if (this.reportedThreats.contains(remembered)) continue;
            for (Hunter member : this.members) {
                recordSpotting(remembered, member);
            }
        }

        for (Hunter member : this.members) {
            for (LivingEntity nearby : member.getBrain().getMemory(MemoryModuleType.NEAREST_LIVING_ENTITIES).orElse(List.of())) {
                if (HunterThreats.isAvoided(nearby)) recordSpotting(nearby, member);
                if (nearby instanceof Villager villager && VillagerMilitia.isDefending(villager, ModFactions.HUNTER)) {
                    LivingEntity attacker = VillagerMilitia.recentAttacker(villager);
                    if (attacker != null && HunterAi.isEnemy(attacker, member)) {
                        this.wardAttackers.add(attacker);
                        recordSpotting(attacker, member);
                    }
                    LivingEntity foe = VillagerMilitia.foeOf(villager);
                    if (foe != null && HunterAi.isEnemy(foe, member)) recordSpotting(foe, member);
                }
            }
        }

        List<LivingEntity> result = new ArrayList<>();
        for (Map.Entry<LivingEntity, Double> entry : this.spotterDistances.entrySet()) {
            LivingEntity threat = entry.getKey();
            if (threat instanceof Hunter || !threat.isAlive() || threat.level() != this.level) continue;
            if (this.squad.isHeldBack(threat, this.level.getGameTime())) continue;
            if (this.members.stream().allMatch(member -> HunterThreats.isDeepBelow(member, threat))) continue;
            if (HunterLantern.isRepelled(threat) && this.members.stream().anyMatch(HunterLantern::has)) continue;
            if (isInvincible(threat)) {
                if (entry.getValue() <= INVINCIBLE_RADIUS) this.invincibleThreats.add(threat);
                continue;
            }
            if (this.squad.unreachable().contains(threat)) continue;
            if (!HunterThreats.canMelee(threat) && !HunterThreats.canShoot(threat) && !HunterThreats.shouldLure(threat)) continue;
            double engageRadius = engageRadius(threat);
            if (entry.getValue() > engageRadius && threat.position().distanceTo(this.squadCenter) > engageRadius) continue;
            if (this.members.stream().noneMatch(member -> HunterThreats.canEngage(member, threat))) {
                this.invincibleThreats.add(threat);
                continue;
            }
            result.add(threat);
        }
        return result;
    }

    public static double engageRadius(LivingEntity threat) {
        return HunterThreats.isImportant(threat) ? IMPORTANT_ENGAGE_RADIUS : ENGAGE_RADIUS;
    }

    private boolean isInvincible(LivingEntity threat) {
        return HunterThreats.isAvoided(threat) || this.squad.retreat().isInvincible(threat);
    }

    public List<LivingEntity> invincibleThreats() {
        return this.invincibleThreats;
    }

    private void recordSpotting(LivingEntity threat, Hunter spotter) {
        this.spotterDistances.merge(threat, (double) threat.distanceTo(spotter), Math::min);
    }

    public List<LivingEntity> getReportedThreats() {
        return this.threats.stream().filter(this.reportedThreats::contains).toList();
    }

    public double getSpotterDistance(LivingEntity threat) {
        return this.spotterDistances.getOrDefault(threat, Double.MAX_VALUE);
    }

    private Vec3 computeFront() {
        Vec3 direction = this.threatCenter != null ? this.threatCenter.subtract(this.squadCenter) : this.squad.heading();
        Vec3 horizontal = new Vec3(direction.x, 0, direction.z);
        if (horizontal.lengthSqr() < 1.0E-4) {
            Vec3 look = this.squad.leader() != null ? this.squad.leader().getLookAngle() : new Vec3(1, 0, 0);
            horizontal = new Vec3(look.x, 0, look.z);
        }
        return horizontal.lengthSqr() < 1.0E-4 ? new Vec3(1, 0, 0) : horizontal.normalize();
    }

    public ServerLevel level() {
        return this.level;
    }

    public HunterSquad squad() {
        return this.squad;
    }

    public List<Hunter> members() {
        return this.members;
    }

    public List<LivingEntity> threats() {
        return this.threats;
    }

    public boolean hasThreats() {
        return !this.threats.isEmpty();
    }

    public Vec3 squadCenter() {
        return this.squadCenter;
    }

    public Vec3 threatCenter() {
        return Objects.requireNonNull(this.threatCenter, "No threats present");
    }

    public Vec3 front() {
        return this.front;
    }

    public Vec3 side() {
        return new Vec3(-this.front.z, 0, this.front.x);
    }

    public boolean isFree(Hunter hunter) {
        return !this.orders.containsKey(hunter);
    }

    public List<Hunter> freeMembers(Predicate<Hunter> filter) {
        List<Hunter> result = new ArrayList<>();
        for (Hunter member : this.members) {
            if (isFree(member) && filter.test(member)) result.add(member);
        }
        return result;
    }

    public @Nullable SquadOrder orderOf(Hunter hunter) {
        return this.orders.get(hunter);
    }

    public SquadOrder claimOrder(Hunter hunter) {
        return this.orders.computeIfAbsent(hunter, _ -> new SquadOrder());
    }

    public boolean hasOrders() {
        return !this.orders.isEmpty();
    }

    public @Nullable Vec3 findStandingSpot(double x, double z, double referenceY) {
        BlockPos spot = findStandingSpot(Mth.floor(x), Mth.floor(z), Mth.floor(referenceY));
        return spot != null ? Vec3.atBottomCenterOf(spot) : null;
    }

    public boolean isHiddenFrom(LivingEntity enemy, Vec3 feet, double range) {
        Vec3 eye = feet.add(0.0D, HUNTER_EYE_HEIGHT, 0.0D);
        if (enemy.getEyePosition().distanceTo(eye) > range) return true;
        return this.level.clip(new ClipContext(enemy.getEyePosition(), eye, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, enemy)).getType() != HitResult.Type.MISS;
    }

    public List<Hunter> rangedMembers() {
        return this.members.stream().filter(Hunter::isRangedClass).toList();
    }

    public Vec3 rangedCenter() {
        List<Hunter> ranged = rangedMembers();
        return ranged.isEmpty() ? this.squadCenter : averagePosition(ranged);
    }

    public List<Hunter> backlineMembers() {
        return this.members.stream().filter(hunter -> !hunter.isMeleeClass()).toList();
    }

    public Vec3 backlineCenter() {
        List<Hunter> backline = backlineMembers();
        return backline.isEmpty() ? this.squadCenter : averagePosition(backline);
    }

    public Vec3 frontlineCenter() {
        List<Hunter> frontline = this.members.stream().filter(hunter -> !hunter.isAlchemistClass()).toList();
        return frontline.isEmpty() ? this.squadCenter : averagePosition(frontline);
    }

    public Vec3 findSafeGround(Vec3 pos, double referenceY) {
        pos = keepClearOfInvincible(pos);
        int x = Mth.floor(pos.x);
        int z = Mth.floor(pos.z);
        int baseY = Mth.floor(referenceY);

        for (int[] offset : SAFE_SPOT_OFFSETS) {
            BlockPos spot = findStandingSpot(x + offset[0], z + offset[1], baseY);
            if (spot != null) return Vec3.atBottomCenterOf(spot);
        }

        int surface = this.level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        double y = Math.abs(surface - referenceY) < MAX_SURFACE_HEIGHT_DIFFERENCE ? surface : referenceY;
        return new Vec3(x + 0.5, y, z + 0.5);
    }

    private Vec3 keepClearOfInvincible(Vec3 pos) {
        for (LivingEntity threat : this.invincibleThreats) {
            if (!threat.isAlive()) continue;
            double radius = this.squad.retreat().dangerRadius(threat);
            Vec3 away = new Vec3(pos.x - threat.getX(), 0.0D, pos.z - threat.getZ());
            double distance = away.length();
            if (distance >= radius) continue;
            Vec3 direction = distance < 1.0E-4 ? this.front.reverse() : away.scale(1.0D / distance);
            pos = new Vec3(threat.getX() + direction.x * radius, pos.y, threat.getZ() + direction.z * radius);
        }
        return pos;
    }

    private @Nullable BlockPos findStandingSpot(int x, int z, int baseY) {
        int surface = this.level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        if (Math.abs(surface - baseY) < MAX_SURFACE_HEIGHT_DIFFERENCE && isSafeStandingSpot(new BlockPos(x, surface, z))) {
            return new BlockPos(x, surface, z);
        }
        for (int dy : VERTICAL_OFFSETS) {
            BlockPos candidate = new BlockPos(x, baseY + dy, z);
            if (isSafeStandingSpot(candidate)) return candidate;
        }
        return null;
    }

    private boolean isSafeStandingSpot(BlockPos pos) {
        return this.safeSpots.computeIfAbsent(pos.asLong(), _ -> evaluateStandingSpot(pos));
    }

    private boolean evaluateStandingSpot(BlockPos pos) {
        BlockPos head = pos.above();
        BlockState headState = this.level.getBlockState(head);
        if (!headState.getCollisionShape(this.level, head).isEmpty() || !headState.getFluidState().isEmpty()) return false;

        return WalkNodeEvaluator.getPathTypeStatic(pathfindingContext(), pos.mutable()) == PathType.WALKABLE;
    }

    public PathfindingContext pathfindingContext() {
        if (this.pathfindingContext == null) {
            this.pathfindingContext = new PathfindingContext(this.level, this.members.getFirst());
        }
        return this.pathfindingContext;
    }

    private static List<int[]> createSafeSpotOffsets() {
        List<int[]> offsets = new ArrayList<>();
        for (int dx = -SAFE_SPOT_RADIUS; dx <= SAFE_SPOT_RADIUS; dx++) {
            for (int dz = -SAFE_SPOT_RADIUS; dz <= SAFE_SPOT_RADIUS; dz++) {
                if (dx * dx + dz * dz <= SAFE_SPOT_RADIUS * SAFE_SPOT_RADIUS) offsets.add(new int[]{dx, dz});
            }
        }
        offsets.sort(Comparator.comparingInt(offset -> offset[0] * offset[0] + offset[1] * offset[1]));
        return List.copyOf(offsets);
    }

    public boolean hasClearShot(Hunter shooter, Vec3 from, LivingEntity target) {
        Vec3 muzzle = from.add(0, shooter.getEyeHeight() - SHOT_DROP, 0);
        for (double fraction : SHOT_HEIGHT_FRACTIONS) {
            Vec3 aim = target.position().add(0, target.getBbHeight() * fraction, 0);
            if (this.level.clip(new ClipContext(muzzle, aim, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, shooter)).getType() == HitResult.Type.MISS) return true;
        }
        return false;
    }

    public @Nullable LivingEntity findNearestThreat(Vec3 pos, Predicate<LivingEntity> filter) {
        LivingEntity best = null;
        double bestDistance = Double.MAX_VALUE;
        for (LivingEntity threat : this.threats) {
            if (!filter.test(threat)) continue;
            double distance = threat.position().distanceToSqr(pos);
            if (distance < bestDistance) {
                bestDistance = distance;
                best = threat;
            }
        }
        return best;
    }

    private static boolean isAnsweringHelp(Hunter member) {
        return member.isRelaxed() && member.getDescent().getHelpRequest() != null;
    }

    public void applyOrders(int ttl) {
        for (Hunter member : this.members) {
            Brain<Hunter> brain = member.getBrain();
            SquadOrder order = this.orders.get(member);

            if (order != null && order.getTarget() != null) {
                brain.setMemoryWithExpiry(ModMemoryTypes.SQUAD_TARGET.get(), order.getTarget(), ttl);
            } else {
                brain.eraseMemory(ModMemoryTypes.SQUAD_TARGET.get());
            }

            if (order != null && order.getPosition() != null && !isAnsweringHelp(member)) {
                brain.setMemoryWithExpiry(ModMemoryTypes.SQUAD_POSITION.get(), order.getPosition(), ttl);
            } else {
                brain.eraseMemory(ModMemoryTypes.SQUAD_POSITION.get());
            }

            if (order != null && order.getPosition() != null && order.isHurry()) {
                brain.setMemoryWithExpiry(ModMemoryTypes.SQUAD_HURRY.get(), Unit.INSTANCE, ttl);
            } else {
                brain.eraseMemory(ModMemoryTypes.SQUAD_HURRY.get());
            }

            if (order != null && order.getPatrolArea() != null) {
                brain.setMemoryWithExpiry(ModMemoryTypes.SQUAD_PATROL_AREA.get(), order.getPatrolArea(), ttl);
            } else {
                brain.eraseMemory(ModMemoryTypes.SQUAD_PATROL_AREA.get());
            }

            if (order != null && order.getMarch() != null) {
                brain.setMemoryWithExpiry(ModMemoryTypes.SQUAD_MARCH.get(), order.getMarch(), ttl);
            } else {
                brain.eraseMemory(ModMemoryTypes.SQUAD_MARCH.get());
            }

            if (order != null && order.getFacing() != null) member.getGaze().faceTowards(order.getFacing());
            if (order != null && order.isWeaponsReady()) member.keepWeaponsReady();

            WithdrawOrder withdraw = order != null ? order.getWithdraw() : null;
            if (withdraw != null) {
                if (!brain.hasMemoryValue(ModMemoryTypes.SQUAD_WITHDRAW.get())) {
                    brain.eraseMemory(MemoryModuleType.WALK_TARGET);
                    brain.eraseMemory(MemoryModuleType.CANT_REACH_WALK_TARGET_SINCE);
                    brain.eraseMemory(ModMemoryTypes.REPOSITIONING_COOLDOWN.get());
                }
                brain.eraseMemory(MemoryModuleType.ATTACK_TARGET);
                brain.setMemoryWithExpiry(ModMemoryTypes.SQUAD_WITHDRAW.get(), withdraw, ttl);
            } else {
                brain.eraseMemory(ModMemoryTypes.SQUAD_WITHDRAW.get());
            }
        }
    }

    private static Vec3 averagePosition(Collection<? extends LivingEntity> entities) {
        double x = 0, y = 0, z = 0;
        for (LivingEntity entity : entities) {
            x += entity.getX();
            y += entity.getY();
            z += entity.getZ();
        }
        int count = Math.max(1, entities.size());
        return new Vec3(x / count, y / count, z / count);
    }
}
