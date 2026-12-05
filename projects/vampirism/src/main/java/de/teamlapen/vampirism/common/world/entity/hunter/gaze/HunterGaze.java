package de.teamlapen.vampirism.common.world.entity.hunter.gaze;

import de.teamlapen.vampirism.common.core.ModMemoryTypes;
import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import de.teamlapen.vampirism.common.world.entity.hunter.brain.HunterMoveControl;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.HunterSquad;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.UnreachableThreats;
import it.unimi.dsi.fastutil.ints.Int2LongMap;
import it.unimi.dsi.fastutil.ints.Int2LongOpenHashMap;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.behavior.EntityTracker;
import net.minecraft.world.entity.ai.behavior.PositionTracker;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.NearestVisibleLivingEntities;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

public class HunterGaze {

    public static final int NO_ENTITY = -1;
    public static final byte FLAG_CAPTURED = 1;
    public static final byte FLAG_NONE = 2;

    private static final double SACCADE_ANGLE = 5.0D;
    private static final double SLIDE_SHARE = 0.4D;
    private static final int POINT_SYNC_INTERVAL = 5;
    private static final double POINT_SYNC_DISTANCE_SQR = 0.5D * 0.5D;
    private static final int OFFER_TICKS = 2;
    private static final int DEFAULT_TASK_TICKS = 60;
    private static final int MAX_TASK_TICKS = 200;
    private static final int EVENT_TICKS = 60;
    private static final int MAX_EVENTS = 8;
    private static final int MIN_REACTION_TICKS = 3;
    private static final int MAX_REACTION_TICKS = 6;
    private static final int MIN_RETURN_TICKS = 60;
    private static final int MAX_RETURN_TICKS = 120;
    private static final int PATH_UPDATE_INTERVAL = 5;
    private static final int SCAN_INTERVAL = 5;
    private static final int PRUNE_INTERVAL = 100;
    private static final double PROJECTILE_RANGE = 4.0D;
    private static final double MIN_PROJECTILE_SPEED_SQR = 0.2D * 0.2D;
    private static final double PROJECTILE_SOURCE_RANGE_SQR = 32.0D * 32.0D;
    private static final int PROJECTILE_MEMORY_TICKS = 100;
    private static final double THREAT_RANGE = 16.0D;
    private static final int THREAT_FORGET_TICKS = 200;
    private static final double PASSERBY_RANGE_SQR = 4.0D * 4.0D;
    private static final double MOVING_SPEED_SQR = 0.03D * 0.03D;
    private static final double WALKING_SPEED_SQR = 0.05D * 0.05D;
    private static final double PLAYER_GAZE_RANGE_SQR = 8.0D * 8.0D;
    private static final double PLAYER_GAZE_COS = Math.cos(Math.toRadians(10.0D));
    private static final double NEARBY_PLAYER_RANGE_SQR = 10.0D * 10.0D;
    private static final double NEARBY_HUNTER_RANGE_SQR = 8.0D * 8.0D;
    private static final double ANIMAL_RANGE_SQR = 12.0D * 12.0D;
    private static final double LEADER_RANGE_SQR = 16.0D * 16.0D;
    private static final int ATTACKED_TICKS = 60;
    private static final float WOUNDED_HEALTH = 0.5F;
    private static final double CLOSE_TARGET_DISTANCE = 4.0D;
    private static final float LOOK_AROUND_YAW = 45.0F;
    private static final float LOOK_AROUND_MIN_PITCH = -10.0F;
    private static final float LOOK_AROUND_MAX_PITCH = 10.0F;
    private static final double LOOK_AROUND_DISTANCE = 8.0D;
    private static final float FRONT_SPREAD = 35.0F;
    private static final double FRONT_DISTANCE = 16.0D;
    private static final float SHOULDER_ANGLE = 70.0F;
    private static final int MIN_SHOULDER_TICKS = 6;
    private static final int MAX_SHOULDER_TICKS = 12;
    private static final float BEHIND_ANGLE = 90.0F;
    private static final int TURN_REQUEST_TICKS = 20;
    private static final int COMBAT_TURN_PAUSE = 8;
    private static final double UNREACHABLE_RANGE = 32.0D;
    private static final double MAX_UNREACHABLE_SHARE = 0.6D;
    private static final int MIN_GLANCE_TICKS = 8;
    private static final int MAX_GLANCE_TICKS = 16;
    private static final int GLANCE_INTERVAL = 80;
    private static final int GLANCE_EXPIRY = 20;

    private static final double PLAYER_GAZE_WEIGHT = 4.0D;
    private static final double ATTACKED_ALLY_WEIGHT = 3.0D;
    private static final double WOUNDED_ALLY_WEIGHT = 2.0D;
    private static final double LEADER_WEIGHT = 2.0D;
    private static final double PASSERBY_WEIGHT = 2.0D;
    private static final double NEARBY_WEIGHT = 1.0D;
    private static final double EVENT_WEIGHT = 3.0D;
    private static final double ANIMAL_WEIGHT = 1.0D;
    private static final double LOOK_AROUND_WEIGHT = 2.0D;
    private static final double FORWARD_WEIGHT = 1.0D;
    private static final double OFFERED_WEIGHT = 2.0D;
    private static final double DANGER_WEIGHT = 2.0D;

    private final Hunter hunter;
    private final GroundGaze ground;
    private final Map<OfferKey, Offer> offers = new HashMap<>();
    private final List<Event> events = new ArrayList<>();
    private final Map<Object, Long> recent = new HashMap<>();
    private final Int2LongMap knownThreats = new Int2LongOpenHashMap();
    private final List<GazeInterest> candidates = new ArrayList<>();
    private @Nullable Fixation fixation;
    private @Nullable Capture capture;
    private @Nullable Reaction reaction;
    private @Nullable Glance glance;
    private PathGaze.@Nullable View pathView;
    private GazeMode mode = GazeMode.RELAXED_STANDING;
    private long nextPathUpdate;
    private long nextScan;
    private long nextPrune;
    private @Nullable Float turnYaw;
    private long turnUntil;
    private @Nullable Entity gazeEntity;
    private GazeAnchor gazeAnchor = GazeAnchor.EYES;
    private @Nullable Vec3 gazePoint;
    private byte saccades;
    private long lastSaccade;
    private @Nullable Vec3 syncedPoint;
    private long nextPointSync;

    public HunterGaze(Hunter hunter) {
        this.hunter = hunter;
        this.ground = new GroundGaze(hunter);
    }

    public void offer(GazeInterest interest) {
        this.offers.put(new OfferKey(interest.kind(), interest.key()), new Offer(interest, gameTime() + OFFER_TICKS, false));
    }

    public void offerUrgent(GazeInterest interest) {
        this.offers.put(new OfferKey(interest.kind(), interest.key()), new Offer(interest, gameTime() + OFFER_TICKS, true));
    }

    public void notify(GazeInterest interest, boolean urgent) {
        long now = gameTime();
        this.events.removeIf(event -> now - event.time() > EVENT_TICKS || event.interest().isSameAs(interest));
        if (this.events.size() >= MAX_EVENTS) this.events.removeFirst();
        this.events.add(new Event(interest, now));
        if (!urgent || this.capture != null || this.reaction != null) return;
        if (this.fixation != null && this.fixation.interest().key().equals(interest.key())) return;
        this.reaction = new Reaction(interest, now + Mth.nextInt(this.hunter.getRandom(), MIN_REACTION_TICKS, MAX_REACTION_TICKS));
    }

    public void capture(Vec3 point, int ticks) {
        startCapture(new Capture(null, point, gameTime() + ticks));
    }

    public void capture(Entity entity, int ticks) {
        startCapture(new Capture(entity, entity.getEyePosition(), gameTime() + ticks));
    }

    private void startCapture(Capture capture) {
        this.capture = capture;
        this.fixation = null;
        this.reaction = null;
    }

    public void tick() {
        long now = gameTime();
        select(now);
        updateGazePoint(now);
        sync(now);
    }

    private void select(long now) {
        expire(now);
        absorbLookTarget();
        trackThreats(now);
        if (now >= this.nextScan) {
            this.nextScan = now + SCAN_INTERVAL;
            scanProjectiles(now);
        }
        if (now >= this.nextPathUpdate) {
            this.nextPathUpdate = now + PATH_UPDATE_INTERVAL;
            this.pathView = PathGaze.compute(this.hunter, this.ground.ahead());
        }
        boolean lookingAtFeet = this.capture == null && this.fixation != null && this.fixation.interest().kind() == GazeKind.FEET;
        this.ground.tick(now, lookingAtFeet, this.pathView, this.hunter.isFighting(), isFleeing());
        if (this.capture != null) return;

        GazeMode current = determineMode(now);
        if (current != this.mode) {
            this.mode = current;
            if (this.fixation != null && !this.fixation.urgent()) this.fixation = null;
        }
        if (this.reaction != null && now >= this.reaction.at()) {
            react(now);
            return;
        }
        Offer urgent = findUrgentOffer();
        if (urgent != null && (this.fixation == null || !this.fixation.interest().isSameAs(urgent.interest()))) {
            start(urgent.interest(), now, true);
            return;
        }
        if (this.fixation != null && (now >= this.fixation.end() || !isStillValid(this.fixation))) {
            this.fixation = null;
        }
        if (startGroundLook(now)) return;
        if (startGlance(now)) return;
        if (this.fixation == null) choose(now);
    }

    private boolean startGroundLook(long now) {
        if (this.fixation != null && (this.fixation.urgent() || this.fixation.ground())) return false;
        if (this.hunter.getMoveControl() instanceof HunterMoveControl control && control.isLeaping()) return false;
        GroundGaze.Look look = this.ground.poll();
        if (look == null) return false;
        start(look.interest(), now, look.mandatory(), look.ticks(), true);
        return true;
    }

    private boolean isFleeing() {
        return this.hunter.isEvading() || this.hunter.isRetreating();
    }

    private void updateGazePoint(long now) {
        Entity entity;
        Vec3 target;
        if (this.capture != null) {
            entity = this.capture.entity();
            target = entity != null ? GazeAnchor.of(entity).resolve(entity, 1.0F) : this.capture.point();
        } else if (this.fixation != null) {
            GazeInterest interest = this.fixation.interest();
            entity = interest.entity();
            target = interest.kind() == GazeKind.PATH && this.pathView != null ? this.pathView.ahead() : interest.pointAt(this.fixation.progress(now));
        } else {
            this.gazeEntity = null;
            this.gazePoint = null;
            return;
        }

        Vec3 current = gazePoint();
        if (current == null || (entity == null || entity != this.gazeEntity) && angleBetween(current, target) >= SACCADE_ANGLE) {
            saccade(entity, target, now);
        } else if (entity != null) {
            this.gazeEntity = entity;
            this.gazeAnchor = GazeAnchor.of(entity);
            this.gazePoint = null;
        } else {
            this.gazeEntity = null;
            this.gazePoint = this.capture != null ? target : current.add(target.subtract(current).scale(SLIDE_SHARE));
        }
    }

    private void saccade(@Nullable Entity entity, Vec3 target, long now) {
        this.gazeEntity = entity;
        if (entity != null) this.gazeAnchor = GazeAnchor.of(entity);
        this.gazePoint = entity != null ? null : target;
        this.saccades++;
        this.lastSaccade = now;
    }

    private double angleBetween(Vec3 from, Vec3 to) {
        Vec3 eye = this.hunter.getEyePosition();
        Vec3 a = from.subtract(eye);
        Vec3 b = to.subtract(eye);
        double lengths = a.length() * b.length();
        if (lengths < 1.0E-6D) return 0.0D;
        return Math.toDegrees(Math.acos(Mth.clamp(a.dot(b) / lengths, -1.0D, 1.0D)));
    }

    private void sync(long now) {
        SynchedEntityData data = this.hunter.getEntityData();
        Vec3 point = this.gazePoint;
        boolean none = this.gazeEntity == null && point == null;
        data.set(Hunter.DATA_GAZE_FLAGS, (byte) ((this.capture != null ? FLAG_CAPTURED : 0) | (none ? FLAG_NONE : 0)));
        data.set(Hunter.DATA_GAZE_ENTITY, this.gazeEntity != null ? this.gazeEntity.getId() : NO_ENTITY);
        data.set(Hunter.DATA_GAZE_ANCHOR, (byte) this.gazeAnchor.ordinal());
        data.set(Hunter.DATA_GAZE_SACCADE, this.saccades);
        if (point == null) {
            this.syncedPoint = null;
            return;
        }
        if (this.syncedPoint == null || this.lastSaccade == now || (now >= this.nextPointSync && point.distanceToSqr(this.syncedPoint) > POINT_SYNC_DISTANCE_SQR)) {
            data.set(Hunter.DATA_GAZE_POINT, new Vector3f((float) point.x, (float) point.y, (float) point.z));
            this.syncedPoint = point;
            this.nextPointSync = now + POINT_SYNC_INTERVAL;
        }
    }

    private void expire(long now) {
        this.offers.values().removeIf(offer -> offer.until() <= now || !offer.interest().isValidFor(this.hunter));
        if (this.capture != null && (now >= this.capture.until() || (this.capture.entity() != null && !this.capture.entity().isAlive()))) {
            this.capture = null;
        }
        if (now >= this.nextPrune) {
            this.nextPrune = now + PRUNE_INTERVAL;
            this.recent.values().removeIf(until -> until <= now);
            this.knownThreats.values().removeIf(seen -> now - seen > THREAT_FORGET_TICKS);
            this.events.removeIf(event -> now - event.time() > EVENT_TICKS);
        }
    }

    private void absorbLookTarget() {
        Brain<Hunter> brain = this.hunter.getBrain();
        Optional<PositionTracker> tracker = brain.getMemory(MemoryModuleType.LOOK_TARGET);
        if (tracker.isEmpty()) return;
        long ttl = brain.getTimeUntilExpiry(MemoryModuleType.LOOK_TARGET);
        brain.eraseMemory(MemoryModuleType.LOOK_TARGET);
        GazeInterest interest = tracker.get() instanceof EntityTracker entityTracker
                ? GazeInterest.of(GazeKind.TASK, entityTracker.getEntity())
                : GazeInterest.at(GazeKind.TASK, tracker.get().currentPosition());
        if (interest.entity() != null && interest.entity() == this.hunter.getTarget()) return;
        long life = ttl > 0 && ttl <= MAX_TASK_TICKS ? ttl : DEFAULT_TASK_TICKS;
        this.offers.put(new OfferKey(GazeKind.TASK, interest.key()), new Offer(interest, gameTime() + life, false));
    }

    private void trackThreats(long now) {
        for (LivingEntity hostile : hostiles()) {
            if (!hostile.isAlive() || hostile.distanceTo(this.hunter) > THREAT_RANGE) continue;
            int id = hostile.getId();
            boolean known = this.knownThreats.containsKey(id) && now - this.knownThreats.get(id) <= THREAT_FORGET_TICKS;
            this.knownThreats.put(id, now);
            if (!known && unreachableEntry(hostile) == null) notify(GazeInterest.of(GazeKind.THREAT, hostile), true);
        }
    }

    private void scanProjectiles(long now) {
        AABB area = this.hunter.getBoundingBox().inflate(PROJECTILE_RANGE);
        for (Projectile projectile : this.hunter.level().getEntitiesOfClass(Projectile.class, area, this::isIncoming)) {
            if (isRecent(projectile.getUUID(), now)) continue;
            this.recent.put(projectile.getUUID(), now + PROJECTILE_MEMORY_TICKS);
            Entity owner = projectile.getOwner();
            boolean ownerNearby = owner != null && owner.isAlive() && owner.distanceToSqr(this.hunter) < PROJECTILE_SOURCE_RANGE_SQR;
            notify(ownerNearby ? GazeInterest.of(GazeKind.EVENT, owner) : GazeInterest.at(GazeKind.EVENT, projectile.position()), true);
        }
    }

    private boolean isIncoming(Projectile projectile) {
        if (projectile.getDeltaMovement().lengthSqr() < MIN_PROJECTILE_SPEED_SQR) return false;
        Entity owner = projectile.getOwner();
        return owner != this.hunter && !(owner instanceof Hunter);
    }

    private GazeMode determineMode(long now) {
        if (this.hunter.isEvading() || this.hunter.isRetreating()) return GazeMode.RETREAT;
        if (this.hunter.isFighting()) {
            if (!this.hunter.isMeleeClass()) return GazeMode.RANGED;
            LivingEntity target = this.hunter.getTarget();
            return target != null && this.hunter.distanceTo(target) < CLOSE_TARGET_DISTANCE ? GazeMode.WARRIOR_CLOSE : GazeMode.WARRIOR;
        }
        if (hasOffer(GazeKind.TASK)) return GazeMode.TASK;
        HunterSquad squad = this.hunter.getSquad();
        if (squad != null && squad.isOnGuard(now) && (squad.leader() == this.hunter || this.hunter.getBrain().hasMemoryValue(ModMemoryTypes.SQUAD_POSITION.get()))) {
            return GazeMode.GUARD;
        }
        return isWalking() ? GazeMode.RELAXED_WALKING : GazeMode.RELAXED_STANDING;
    }

    private void react(long now) {
        Reaction reaction = this.reaction;
        this.reaction = null;
        if (reaction == null || !reaction.interest().isValidFor(this.hunter)) return;
        start(reaction.interest(), now, true);
        float yaw = yawTo(reaction.interest().pointAt(0.0D));
        if (Math.abs(Mth.wrapDegrees(yaw - this.hunter.yBodyRot)) <= BEHIND_ANGLE) return;
        if (!isWalking()) {
            requestTurn(yaw, now);
        } else if (this.hunter.isFighting() && this.hunter.getMoveControl() instanceof HunterMoveControl control && !control.isLeapInProgress()) {
            control.pause(COMBAT_TURN_PAUSE);
            requestTurn(yaw, now);
        }
    }

    private void requestTurn(float yaw, long now) {
        this.turnYaw = yaw;
        this.turnUntil = now + TURN_REQUEST_TICKS;
    }

    private @Nullable Offer findUrgentOffer() {
        for (Offer offer : this.offers.values()) {
            if (offer.urgent()) return offer;
        }
        return null;
    }

    private boolean isStillValid(Fixation fixation) {
        GazeInterest interest = fixation.interest();
        if (!interest.isValidFor(this.hunter)) return false;
        PathGaze.View view = this.pathView;
        return switch (interest.kind()) {
            case TARGET -> interest.entity() == this.hunter.getTarget();
            case PATH -> view != null && view.key() == null;
            case KEY_POINT -> view != null && view.key() != null && interest.key().equals(view.key().key());
            case FEET -> view != null;
            case TASK -> fixation.urgent() || hasOffer(GazeKind.TASK);
            case UNREACHABLE -> unreachableEntry(interest.entity()) != null;
            default -> true;
        };
    }

    private void choose(long now) {
        this.candidates.clear();
        List<Group> groups = new ArrayList<>();
        double total = 0.0D;
        for (GazeMode.Category category : GazeMode.Category.values()) {
            double weight = this.mode.weight(category);
            if (weight <= 0.0D) continue;
            if (category == GazeMode.Category.FEET && !this.ground.allowsFlatFeet(now, isFleeing())) continue;
            List<GazeInterest> options = gather(category, now);
            options.removeIf(option -> option.kind().isSecondary() && isRecent(option.key(), now));
            if (options.isEmpty()) continue;
            this.candidates.addAll(options);
            groups.add(new Group(options, weight));
            total += weight;
        }
        List<GazeInterest> unreachable = unreachableInterests();
        if (!unreachable.isEmpty()) {
            double share = Math.min(MAX_UNREACHABLE_SHARE, unreachable.stream().mapToDouble(GazeInterest::weight).sum());
            double weight = groups.isEmpty() ? 1.0D : total * share / (1.0D - share);
            this.candidates.addAll(unreachable);
            groups.add(new Group(unreachable, weight));
            total += weight;
        }
        RandomSource random = this.hunter.getRandom();
        if (groups.isEmpty()) {
            List<GazeInterest> fallback = new ArrayList<>();
            addLookAround(fallback);
            start(pick(fallback, random), now, false);
            return;
        }
        double roll = random.nextDouble() * total;
        Group picked = groups.getLast();
        for (Group group : groups) {
            roll -= group.weight();
            if (roll <= 0.0D) {
                picked = group;
                break;
            }
        }
        GazeInterest chosen = pick(picked.options(), random);
        start(chosen, now, false);
        if (chosen.kind() == GazeKind.FEET) this.ground.flatFeetStarted(now);
    }

    private static GazeInterest pick(List<GazeInterest> options, RandomSource random) {
        double total = 0.0D;
        for (GazeInterest option : options) total += option.weight();
        double roll = random.nextDouble() * total;
        for (GazeInterest option : options) {
            roll -= option.weight();
            if (roll <= 0.0D) return option;
        }
        return options.getLast();
    }

    private void start(GazeInterest interest, long now, boolean urgent) {
        GazeKind kind = interest.kind();
        start(interest, now, urgent, Mth.nextInt(this.hunter.getRandom(), kind.minTicks(), kind.maxTicks()), false);
    }

    private void start(GazeInterest interest, long now, boolean urgent, int ticks, boolean ground) {
        GazeKind kind = interest.kind();
        RandomSource random = this.hunter.getRandom();
        int duration = ticks;
        if (isWalking() && Math.abs(Mth.wrapDegrees(yawTo(interest.pointAt(0.0D)) - this.hunter.yBodyRot)) > SHOULDER_ANGLE) {
            duration = Math.min(duration, Mth.nextInt(random, MIN_SHOULDER_TICKS, MAX_SHOULDER_TICKS));
        }
        this.fixation = new Fixation(interest, now, now + duration, urgent, ground);
        if (kind.isSecondary()) {
            this.recent.put(interest.key(), now + duration + Mth.nextInt(random, MIN_RETURN_TICKS, MAX_RETURN_TICKS));
        }
    }

    private List<GazeInterest> gather(GazeMode.Category category, long now) {
        return switch (category) {
            case PATH -> pathInterests();
            case FEET -> feetInterests();
            case TARGET -> targetInterests();
            case THREATS -> threatInterests();
            case SOCIAL -> socialInterests();
            case OTHER -> otherInterests(now);
            case TASK -> offered(GazeKind.TASK, 1.0D);
        };
    }

    private List<GazeInterest> pathInterests() {
        PathGaze.View view = this.pathView;
        List<GazeInterest> list = new ArrayList<>();
        if (view == null) return list;
        list.add(view.key() != null ? view.key().interest() : GazeInterest.at(GazeKind.PATH, view.ahead()).withKey(GazeKind.PATH));
        return list;
    }

    private List<GazeInterest> feetInterests() {
        PathGaze.View view = this.pathView;
        List<GazeInterest> list = new ArrayList<>();
        if (view != null && view.feet() != null && isWalking()) list.add(GazeInterest.at(GazeKind.FEET, view.feet()));
        return list;
    }

    private List<GazeInterest> targetInterests() {
        List<GazeInterest> list = new ArrayList<>();
        LivingEntity target = this.hunter.getTarget();
        if (target != null && target.isAlive()) list.add(GazeInterest.of(GazeKind.TARGET, target));
        return list;
    }

    private List<GazeInterest> unreachableInterests() {
        List<GazeInterest> list = new ArrayList<>();
        HunterSquad squad = this.hunter.getSquad();
        if (squad == null || squad.unreachable().isEmpty() || this.mode == GazeMode.WARRIOR_CLOSE) return list;
        LivingEntity target = this.hunter.getTarget();
        boolean walking = isWalking();
        for (UnreachableThreats.Entry entry : squad.unreachable().active()) {
            LivingEntity enemy = entry.enemy();
            if (enemy == target || !enemy.isAlive() || enemy.distanceTo(this.hunter) > UNREACHABLE_RANGE) continue;
            double share = squad.unreachable().gazeShare(this.hunter, entry, walking);
            if (share > 0.0D) list.add(GazeInterest.of(GazeKind.UNREACHABLE, enemy).withWeight(share));
        }
        return list;
    }

    private UnreachableThreats.@Nullable Entry unreachableEntry(@Nullable Entity entity) {
        HunterSquad squad = this.hunter.getSquad();
        return squad != null && entity instanceof LivingEntity living ? squad.unreachable().get(living) : null;
    }

    public void glance(LivingEntity enemy) {
        if (enemy.distanceTo(this.hunter) > UNREACHABLE_RANGE || isRecent(new GlanceKey(enemy.getId()), gameTime())) return;
        this.glance = new Glance(GazeInterest.of(GazeKind.UNREACHABLE, enemy), gameTime() + GLANCE_EXPIRY, Mth.nextInt(this.hunter.getRandom(), MIN_GLANCE_TICKS, MAX_GLANCE_TICKS));
    }

    private boolean startGlance(long now) {
        Glance glance = this.glance;
        if (glance == null) return false;
        Entity enemy = glance.interest().entity();
        if (enemy == null || now > glance.expires() || !glance.interest().isValidFor(this.hunter)) {
            this.glance = null;
            return false;
        }
        if (this.mode == GazeMode.WARRIOR_CLOSE) return false;
        if (this.fixation != null && (this.fixation.urgent() || this.fixation.ground())) return false;
        this.glance = null;
        this.recent.put(new GlanceKey(enemy.getId()), now + GLANCE_INTERVAL);
        start(glance.interest(), now, false, glance.ticks(), false);
        return true;
    }

    public void faceTowards(Vec3 point) {
        if (!isWalking()) requestTurn(yawTo(point), gameTime());
    }

    private List<GazeInterest> threatInterests() {
        GazeKind kind = this.mode == GazeMode.RETREAT ? GazeKind.OVER_SHOULDER : GazeKind.THREAT;
        LivingEntity target = this.hunter.getTarget();
        List<GazeInterest> list = new ArrayList<>();
        for (LivingEntity hostile : hostiles()) {
            if (hostile == target || !hostile.isAlive() || unreachableEntry(hostile) != null) continue;
            double distance = hostile.distanceTo(this.hunter);
            if (distance > THREAT_RANGE) continue;
            list.add(GazeInterest.of(kind, hostile).withWeight(1.0D + (THREAT_RANGE - distance) / THREAT_RANGE));
        }
        this.hunter.getBrain().getMemory(ModMemoryTypes.DANGER.get()).ifPresent(danger -> {
            if (danger != target && danger.isAlive() && list.stream().noneMatch(interest -> interest.entity() == danger)) {
                list.add(GazeInterest.of(kind, danger).withWeight(DANGER_WEIGHT));
            }
        });
        for (GazeInterest offered : offered(GazeKind.THREAT, OFFERED_WEIGHT)) {
            if (offered.entity() != target) list.add(new GazeInterest(kind, offered.entity(), offered.point(), offered.sweepEnd(), offered.key(), offered.weight()));
        }
        return list;
    }

    private List<GazeInterest> socialInterests() {
        List<GazeInterest> list = new ArrayList<>();
        boolean relaxed = this.mode == GazeMode.RELAXED_WALKING || this.mode == GazeMode.RELAXED_STANDING || this.mode == GazeMode.TASK;
        HunterSquad squad = this.hunter.getSquad();
        Hunter leader = squad != null ? squad.leader() : null;
        boolean followsLeader = leader != null && leader != this.hunter && leader.isAlive() && leader.distanceToSqr(this.hunter) < LEADER_RANGE_SQR;
        if ((relaxed || this.mode == GazeMode.GUARD) && followsLeader) list.add(GazeInterest.of(GazeKind.ALLY, leader).withWeight(LEADER_WEIGHT));
        if (this.mode == GazeMode.GUARD) return list;

        for (LivingEntity ally : this.hunter.getBrain().getMemory(ModMemoryTypes.NEAREST_VISIBLE_HUNTERS.get()).orElse(List.of())) {
            if (ally == this.hunter || ally == leader || !ally.isAlive()) continue;
            if (wasRecentlyAttacked(ally)) {
                list.add(GazeInterest.of(GazeKind.ALLY, ally).withWeight(ATTACKED_ALLY_WEIGHT));
            } else if (ally.getHealth() < ally.getMaxHealth() * WOUNDED_HEALTH) {
                list.add(GazeInterest.of(GazeKind.ALLY, ally).withWeight(WOUNDED_ALLY_WEIGHT));
            }
        }
        if (!relaxed) return list;

        boolean standing = this.mode != GazeMode.RELAXED_WALKING;
        visibleEntities().find(entity -> entity != this.hunter && (entity instanceof Player || entity instanceof Hunter)).forEach(entity -> {
            if (entity instanceof Player player && player.isSpectator()) return;
            if (list.stream().anyMatch(interest -> interest.entity() == entity)) return;
            double distanceSqr = entity.distanceToSqr(this.hunter);
            if (entity instanceof Player player && distanceSqr < PLAYER_GAZE_RANGE_SQR && isLookingAtMe(player)) {
                list.add(GazeInterest.of(GazeKind.PLAYER_GAZE, player).withWeight(PLAYER_GAZE_WEIGHT));
            } else if (distanceSqr < PASSERBY_RANGE_SQR && isMoving(entity)) {
                list.add(GazeInterest.of(GazeKind.PASSERBY, entity).withWeight(PASSERBY_WEIGHT));
            } else if (standing && distanceSqr < (entity instanceof Player ? NEARBY_PLAYER_RANGE_SQR : NEARBY_HUNTER_RANGE_SQR)) {
                list.add(GazeInterest.of(GazeKind.PASSERBY, entity).withWeight(NEARBY_WEIGHT));
            }
        });
        list.addAll(offered(GazeKind.ALLY, OFFERED_WEIGHT));
        list.addAll(offered(GazeKind.PASSERBY, OFFERED_WEIGHT));
        return list;
    }

    private List<GazeInterest> otherInterests(long now) {
        List<GazeInterest> list = new ArrayList<>();
        switch (this.mode) {
            case GUARD -> list.add(frontInterest(now));
            case RELAXED_WALKING -> {
                addEvents(list, now);
                addAnimals(list);
            }
            case RELAXED_STANDING, TASK -> {
                addLookAround(list);
                addEvents(list, now);
                addAnimals(list);
            }
            default -> {
            }
        }
        return list;
    }

    private void addEvents(List<GazeInterest> list, long now) {
        for (Event event : this.events) {
            if (now - event.time() <= EVENT_TICKS && event.interest().isValidFor(this.hunter)) list.add(event.interest().withWeight(EVENT_WEIGHT));
        }
    }

    private void addAnimals(List<GazeInterest> list) {
        visibleEntities().find(entity -> !(entity instanceof Enemy) && !(entity instanceof Player) && !(entity instanceof Hunter) && entity.distanceToSqr(this.hunter) < ANIMAL_RANGE_SQR)
                .forEach(entity -> list.add(GazeInterest.of(GazeKind.ANIMAL, entity).withWeight(ANIMAL_WEIGHT)));
    }

    private void addLookAround(List<GazeInterest> list) {
        RandomSource random = this.hunter.getRandom();
        float body = this.hunter.yBodyRot;
        float yaw = body + Mth.nextFloat(random, -LOOK_AROUND_YAW, LOOK_AROUND_YAW);
        float pitch = Mth.nextFloat(random, LOOK_AROUND_MIN_PITCH, LOOK_AROUND_MAX_PITCH);
        Vec3 eye = this.hunter.getEyePosition();
        list.add(GazeInterest.at(GazeKind.LOOK_AROUND, eye.add(Vec3.directionFromRotation(pitch, yaw).scale(LOOK_AROUND_DISTANCE))).withKey(GazeKind.LOOK_AROUND).withWeight(LOOK_AROUND_WEIGHT));
        list.add(GazeInterest.at(GazeKind.LOOK_AROUND, eye.add(Vec3.directionFromRotation(0.0F, body).scale(LOOK_AROUND_DISTANCE))).withKey(GazeKind.LOOK_AROUND).withWeight(FORWARD_WEIGHT));
    }

    private GazeInterest frontInterest(long now) {
        Vec3 front = squadFront(now);
        float yaw = (float) (Mth.atan2(front.z, front.x) * Mth.RAD_TO_DEG) - 90.0F + Mth.nextFloat(this.hunter.getRandom(), -FRONT_SPREAD, FRONT_SPREAD);
        Vec3 point = this.hunter.getEyePosition().add(Vec3.directionFromRotation(0.0F, yaw).scale(FRONT_DISTANCE));
        return GazeInterest.at(GazeKind.FRONT, point).withKey(GazeKind.FRONT);
    }

    private Vec3 squadFront(long now) {
        HunterSquad squad = this.hunter.getSquad();
        if (squad == null) return Vec3.directionFromRotation(0.0F, this.hunter.yBodyRot);
        Set<LivingEntity> threats = squad.getRememberedThreats(now);
        if (!threats.isEmpty()) {
            Vec3 center = Vec3.ZERO;
            for (LivingEntity threat : threats) center = center.add(threat.position());
            Vec3 direction = center.scale(1.0D / threats.size()).subtract(this.hunter.position());
            if (direction.horizontalDistanceSqr() > 1.0E-4D) return direction;
        }
        return squad.heading();
    }

    private List<GazeInterest> offered(GazeKind kind, double weight) {
        List<GazeInterest> list = new ArrayList<>();
        for (Offer offer : this.offers.values()) {
            if (offer.interest().kind() == kind) list.add(offer.interest().withWeight(weight));
        }
        return list;
    }

    private boolean hasOffer(GazeKind kind) {
        for (Offer offer : this.offers.values()) {
            if (offer.interest().kind() == kind) return true;
        }
        return false;
    }

    private boolean isRecent(Object key, long now) {
        Long until = this.recent.get(key);
        return until != null && until > now;
    }

    private List<LivingEntity> hostiles() {
        return this.hunter.getBrain().getMemory(ModMemoryTypes.NEAREST_VISIBLE_HOSTILES.get()).orElse(List.of());
    }

    private NearestVisibleLivingEntities visibleEntities() {
        return this.hunter.getBrain().getMemory(MemoryModuleType.NEAREST_VISIBLE_LIVING_ENTITIES).orElse(NearestVisibleLivingEntities.empty());
    }

    private static boolean wasRecentlyAttacked(LivingEntity ally) {
        return ally.getLastHurtByMob() != null && ally.tickCount - ally.getLastHurtByMobTimestamp() < ATTACKED_TICKS;
    }

    private boolean isLookingAtMe(Player player) {
        Vec3 toMe = this.hunter.getEyePosition().subtract(player.getEyePosition());
        double length = toMe.length();
        return length > 1.0E-4D && player.getViewVector(1.0F).dot(toMe) / length >= PLAYER_GAZE_COS;
    }

    private static boolean isMoving(Entity entity) {
        double dx = entity.getX() - entity.xo;
        double dz = entity.getZ() - entity.zo;
        return entity.getDeltaMovement().horizontalDistanceSqr() > MOVING_SPEED_SQR || dx * dx + dz * dz > MOVING_SPEED_SQR;
    }

    private float yawTo(Vec3 point) {
        return (float) (Mth.atan2(point.z - this.hunter.getZ(), point.x - this.hunter.getX()) * Mth.RAD_TO_DEG) - 90.0F;
    }

    private long gameTime() {
        return this.hunter.level().getGameTime();
    }

    public boolean isWalking() {
        return this.hunter.getDeltaMovement().horizontalDistanceSqr() > WALKING_SPEED_SQR || (this.hunter.getMoveControl().hasWanted() && !this.hunter.getNavigation().isDone());
    }

    public @Nullable Vec3 gazePoint() {
        if (this.gazeEntity != null) return this.gazeAnchor.resolve(this.gazeEntity, 1.0F);
        return this.gazePoint;
    }

    public boolean isCaptured() {
        return this.capture != null;
    }

    public byte saccades() {
        return this.saccades;
    }

    public long gazeAge() {
        return gameTime() - this.lastSaccade;
    }

    public @Nullable Float turnRequest() {
        return this.turnYaw != null && gameTime() < this.turnUntil ? this.turnYaw : null;
    }

    public void clearTurnRequest() {
        this.turnYaw = null;
    }

    public GazeMode mode() {
        return this.mode;
    }

    public @Nullable GazeKind currentKind() {
        if (this.capture != null) return GazeKind.AIM;
        return this.fixation != null ? this.fixation.interest().kind() : null;
    }

    public long remainingTicks() {
        if (this.capture != null) return Math.max(0L, this.capture.until() - gameTime());
        return this.fixation != null ? Math.max(0L, this.fixation.end() - gameTime()) : 0L;
    }

    public boolean hasPendingReaction() {
        return this.reaction != null;
    }

    public GroundGaze ground() {
        return this.ground;
    }

    public float feetHeadLimit() {
        return this.ground.headDownLimit();
    }

    public List<GazeInterest> candidates() {
        return this.candidates;
    }

    public PathGaze.@Nullable View pathView() {
        return this.pathView;
    }

    private record OfferKey(GazeKind kind, Object key) {
    }

    private record Offer(GazeInterest interest, long until, boolean urgent) {
    }

    private record Event(GazeInterest interest, long time) {
    }

    private record Capture(@Nullable Entity entity, Vec3 point, long until) {
    }

    private record Reaction(GazeInterest interest, long at) {
    }

    private record Glance(GazeInterest interest, long expires, int ticks) {
    }

    private record GlanceKey(int entityId) {
    }

    private record Group(List<GazeInterest> options, double weight) {
    }

    private record Fixation(GazeInterest interest, long start, long end, boolean urgent, boolean ground) {

        private double progress(long now) {
            long duration = this.end - this.start;
            return duration <= 0L ? 1.0D : Mth.clamp((now - this.start) / (double) duration, 0.0D, 1.0D);
        }
    }
}
