package de.teamlapen.vampirism.common.world.entity.hunter.gaze;

import de.teamlapen.vampirism.common.core.ModMemoryTypes;
import de.teamlapen.vampirism.common.util.Helper;
import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import de.teamlapen.vampirism.common.world.entity.hunter.expression.HunterExpression;
import de.teamlapen.vampirism.common.world.entity.hunter.expression.HunterExpressions;
import de.teamlapen.vampirism.common.world.entity.hunter.brain.HunterLookControl;
import de.teamlapen.vampirism.common.world.entity.hunter.brain.HunterMoveControl;
import de.teamlapen.vampirism.common.world.entity.hunter.hearing.SoundKind;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.HunterSquad;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.UnreachableThreats;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.WithdrawOrder;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.retreat.ThreatProfile;
import it.unimi.dsi.fastutil.ints.Int2LongMap;
import it.unimi.dsi.fastutil.ints.Int2LongOpenHashMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.behavior.EntityTracker;
import net.minecraft.world.entity.ai.behavior.PositionTracker;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

public class HunterGaze {

    public static final int NO_ENTITY = -1;
    public static final byte FLAG_CAPTURED = 1;
    public static final byte FLAG_NONE = 2;
    public static final byte FLAG_STARTLED = 4;
    public static final byte FLAG_AIMING = 8;

    private static final double SACCADE_ANGLE = 5.0D;
    private static final double SLIDE_SHARE = 0.4D;
    private static final int POINT_SYNC_INTERVAL = 5;
    private static final double POINT_SYNC_DISTANCE_SQR = 0.5D * 0.5D;
    private static final int PREVIEW_PERIOD = 80;
    private static final double PREVIEW_DISTANCE = 2.0D;
    private static final double PREVIEW_RADIUS = 1.3D;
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
    private static final double WALKING_SPEED_SQR = 0.05D * 0.05D;
    private static final double LEADER_RANGE_SQR = 16.0D * 16.0D;
    private static final int MAX_GLANCES = 4;
    private static final int NOD_TICKS = 8;
    private static final float NOD_ANGLE = 12.0F;
    private static final float PARTNER_TURN_ANGLE = 20.0F;
    private static final int PARTNER_TURN_INTERVAL = 20;
    private static final float TURN_AWAY_SPREAD = 45.0F;
    private static final int MIN_ATTENTION_RETURN_TICKS = 20;
    private static final int MAX_ATTENTION_RETURN_TICKS = 40;
    private static final float MIN_AVERT_YAW = 30.0F;
    private static final float MAX_AVERT_YAW = 60.0F;
    private static final float MIN_AVERT_PITCH = -5.0F;
    private static final float MAX_AVERT_PITCH = 10.0F;
    private static final double AVERT_DISTANCE = 6.0D;
    private static final float MIN_DOWN_PITCH = 35.0F;
    private static final float MAX_DOWN_PITCH = 50.0F;
    private static final float DOWN_SPREAD = 20.0F;
    private static final double DOWN_DISTANCE = 2.5D;
    private static final double HAND_HEIGHT = 0.9D;
    private static final double HAND_SIDE = 0.35D;
    private static final double HANDS_WEIGHT = 1.5D;
    private static final double WARY_WEIGHT = 2.0D;
    private static final int ATTACKED_TICKS = 60;
    private static final float WOUNDED_HEALTH = 0.5F;
    private static final double CLOSE_TARGET_DISTANCE = 4.0D;
    private static final float LOOK_AROUND_YAW = 45.0F;
    private static final float LOOK_AROUND_MIN_PITCH = -3.0F;
    private static final float LOOK_AROUND_MAX_PITCH = 8.0F;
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
    private static final int MIN_REPELLED_GLANCE_INTERVAL = 60;
    private static final int MAX_REPELLED_GLANCE_INTERVAL = 120;
    private static final double INVINCIBLE_RANGE = 48.0D;
    private static final int LAST_SEEN_TICKS = 100;
    private static final double HEARD_LIFT = 1.0D;
    private static final int MIN_THREAT_RETURN_TICKS = 12;
    private static final int MAX_THREAT_RETURN_TICKS = 24;
    private static final float VIGILANT_DURATION_FACTOR = 0.6F;
    private static final float MIN_CALM_FACTOR = 1.5F;
    private static final float MAX_CALM_FACTOR = 2.0F;
    private static final Set<GazeKind> CALM_KINDS = EnumSet.of(GazeKind.PATH, GazeKind.TRAIL, GazeKind.LOOK_AROUND, GazeKind.FRONT, GazeKind.TASK);
    private static final int MIN_FIXATION_TICKS = 3;
    private static final double CLOSE_PURSUER_DISTANCE = 8.0D;
    private static final int MIN_CLOSE_LOOK_BACK = 14;
    private static final int MAX_CLOSE_LOOK_BACK = 24;
    private static final int MIN_NEAR_LOOK_BACK = 20;
    private static final int MAX_NEAR_LOOK_BACK = 40;
    private static final int MIN_FAR_LOOK_BACK = 40;
    private static final int MAX_FAR_LOOK_BACK = 80;
    private static final int MIN_LOST_LOOK_BACK = 40;
    private static final int MAX_LOST_LOOK_BACK = 60;
    private static final long NOT_SCHEDULED = -1L;
    private static final int REAR_WATCHERS = 2;
    private static final int REAR_WATCHER_SQUAD_SIZE = 3;
    private static final float MAX_TWIST = 45.0F;
    private static final float TWIST_STEP = 5.0F;
    private static final float DIRECTLY_BEHIND = 170.0F;
    private static final double OWN_AHEAD_RANGE_SQR = 24.0D * 24.0D;
    private static final int VIGILANCE_STEPS = 20;
    private static final int SECTOR_STALE_TICKS = 200;

    private static final double ATTACKED_ALLY_WEIGHT = 3.0D;
    private static final double WOUNDED_ALLY_WEIGHT = 2.0D;
    private static final double LEADER_WEIGHT = 2.0D;
    private static final double EVENT_WEIGHT = 3.0D;
    private static final double LOOK_AROUND_WEIGHT = 2.0D;
    private static final double FORWARD_WEIGHT = 1.0D;
    private static final double OFFERED_WEIGHT = 2.0D;
    private static final double DANGER_WEIGHT = 2.0D;
    private static final double INVINCIBLE_WEIGHT = 3.0D;
    private static final double LAST_SEEN_WEIGHT = 1.5D;
    private static final int PENSIVE_AFTER = 200;
    private static final float ALARMED_VIGILANCE = 0.5F;
    private static final long FLUTTER_COOLDOWN = 200L;
    private static final int MIN_GLARE_TICKS = 50;
    private static final int MAX_GLARE_TICKS = 80;
    private static final int GLARE_PAUSE_TICKS = 25;
    private static final int AIMED_AT_HOLD_TICKS = 30;
    private static final int CAPTURE_RENEW_TICKS = 5;
    private static final double AFRAID_RATIO = 0.4D;
    private static final long WEARY_AFTER = 1800L;
    private static final long COMBAT_BREAK = 300L;
    private static final float ATTENTIVE_VIGILANCE = 0.3F;
    private static final float MIN_REST_PITCH = 2.0F;
    private static final float MAX_REST_PITCH = 6.0F;
    private static final double MIN_REST_DISTANCE = 6.0D;
    private static final double MAX_REST_DISTANCE = 10.0D;
    private static final int MIN_PENSIVE_SHIFT = 160;
    private static final int MAX_PENSIVE_SHIFT = 400;
    private static final int MIN_STANDING_SHIFT = 80;
    private static final int MAX_STANDING_SHIFT = 240;
    private static final int MIN_WALKING_SHIFT = 60;
    private static final int MAX_WALKING_SHIFT = 160;
    private static final int MIN_PENSIVE_LOOK = 20;
    private static final int MAX_PENSIVE_LOOK = 60;
    private static final int MIN_STANDING_LOOK = 20;
    private static final int MAX_STANDING_LOOK = 80;
    private static final int MIN_WALKING_LOOK = 10;
    private static final int MAX_WALKING_LOOK = 40;
    private static final double SALIENCE_THRESHOLD = 1.5D;
    private static final float AIMLESS_CHANCE = 0.3F;
    private static final int RELAXED_GLANCE_WAIT = 20;
    private static final double SHOT_SEARCH_RANGE = 3.0D;
    private static final int MIN_FOLLOW_SHOT_TICKS = 4;
    private static final int MAX_FOLLOW_SHOT_TICKS = 8;
    private static final float MIN_SHOULDER_TURN = 60.0F;
    private static final float MAX_SHOULDER_TURN = 75.0F;
    private static final double TARGETING_ME_FACTOR = 1.5D;
    private static final int MIN_AFTERMATH_LOOK = 20;
    private static final int MAX_AFTERMATH_LOOK = 40;
    private static final int MIN_AFTERMATH_GLANCE = 8;
    private static final int MAX_AFTERMATH_GLANCE = 16;
    private static final int AFTERMATH_EXPIRY = 200;
    private static final int AFTERMATH_ALLIES = 2;
    private static final double AFTERMATH_RANGE = 16.0D;
    private static final double LOSS_RANGE = 32.0D;
    private static final float LOSS_VIGILANCE = 0.4F;
    private static final int LOSS_VIGILANCE_TICKS = 600;
    private static final int ALLY_CHECK_INTERVAL = 10;
    private static final float SUN_AVOID_ANGLE = 25.0F;
    private static final float SUN_DROP = 20.0F;
    private static final float MIN_RAIN_DROP = 5.0F;
    private static final float MAX_RAIN_DROP = 10.0F;
    private static final float NIGHT_SHIFT_FACTOR = 1.3F;
    private static final int MIN_STARTLE_SNAP = 2;
    private static final int MAX_STARTLE_SNAP = 3;
    private static final int MIN_STARTLE_FREEZE = 10;
    private static final int MAX_STARTLE_FREEZE = 20;
    private static final int STARTLE_FLAG_TICKS = 4;
    private static final double STARTLE_RANGE = 3.0D;
    private static final double LOUD_STARTLE_RANGE = 6.0D;
    private static final int MIN_LEADER_GLANCE = 8;
    private static final int MAX_LEADER_GLANCE = 16;
    private static final int LEADER_GLANCE_EXPIRY = 60;
    private static final Set<GazeKind> SUN_AVOIDING = EnumSet.of(GazeKind.REST, GazeKind.LOOK_AROUND, GazeKind.SCAN, GazeKind.FRONT, GazeKind.TASK, GazeKind.LAST_SEEN);

    private final Hunter hunter;
    private final GroundGaze ground;
    private final Vigilance vigilance;
    private final GazeSectors sectors = new GazeSectors();
    private final Int2ObjectMap<Sighting> sightings = new Int2ObjectOpenHashMap<>();
    private final Set<LivingEntity> visibleThreats = new HashSet<>();
    private final Set<LivingEntity> previousThreats = new HashSet<>();
    private final Set<Hunter> trackedAllies = new HashSet<>();
    private @Nullable LivingEntity lastTarget;
    private long startledAt = Long.MIN_VALUE;
    private final Set<LivingEntity> visibleInvincible = new HashSet<>();
    private @Nullable LivingEntity pursuer;
    private long nextLookBack = NOT_SCHEDULED;
    private long lastLookBack;
    private @Nullable Vec3 heardPoint;
    private float lookBackSide = 1.0F;
    private float twist;
    private final Map<OfferKey, Offer> offers = new HashMap<>();
    private final List<Event> events = new ArrayList<>();
    private final Map<Object, Long> recent = new HashMap<>();
    private final Int2LongMap knownThreats = new Int2LongOpenHashMap();
    private final List<GazeInterest> candidates = new ArrayList<>();
    private @Nullable Fixation fixation;
    private @Nullable Capture capture;
    private @Nullable Reaction reaction;
    private final List<Glance> glances = new ArrayList<>();
    private final CreatureAttention attention;
    private final HunterAlarm alarm;
    private @Nullable GazeKind lastKind;
    private long nodStart = Long.MIN_VALUE / 2;
    private @Nullable Entity nodTarget;
    private long nextPartnerTurn;
    private PathGaze.@Nullable View pathView;
    private GazeMode mode = GazeMode.RELAXED_STANDING;
    private MindState mind = MindState.CALM;
    private @Nullable ResourceKey<HunterExpression> expression;
    private @Nullable ResourceKey<HunterExpression> forcedExpression;
    private long forcedExpressionUntil;
    private @Nullable LivingEntity heldTarget;
    private long nextFlutter;
    private long combatSince;
    private long lastCombat = Long.MIN_VALUE / 2;
    private long lastNovelty;
    private long nextShift;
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
        this.vigilance = new Vigilance(hunter);
        this.attention = new CreatureAttention(hunter, this);
        this.alarm = new HunterAlarm(hunter, this);
    }

    public void offer(GazeInterest interest) {
        this.offers.put(new OfferKey(interest.kind(), interest.key()), new Offer(interest, gameTime() + OFFER_TICKS, false));
    }

    public void offerUrgent(GazeInterest interest) {
        this.offers.put(new OfferKey(interest.kind(), interest.key()), new Offer(interest, gameTime() + OFFER_TICKS, true));
    }

    public void notify(GazeInterest interest, boolean urgent) {
        long now = gameTime();
        noteNovelty();
        this.events.removeIf(event -> now - event.time() > EVENT_TICKS || event.interest().isSameAs(interest));
        if (this.events.size() >= MAX_EVENTS) this.events.removeFirst();
        this.events.add(new Event(interest, now));
        if (!urgent || this.capture != null || this.reaction != null) return;
        if (this.fixation != null && this.fixation.interest().key().equals(interest.key())) return;
        this.reaction = new Reaction(interest, now + Mth.nextInt(this.hunter.getRandom(), MIN_REACTION_TICKS, MAX_REACTION_TICKS));
    }

    public void onHurt(@Nullable Entity attacker, @Nullable Vec3 source) {
        if (attacker instanceof Player player && player.getAbilities().invulnerable && !player.isSpectator()) {
            glare(player);
            return;
        }
        if (attacker instanceof LivingEntity living && this.visibleThreats.contains(living)) return;
        Vec3 point = attacker != null ? attacker.getEyePosition() : source;
        if (point != null && point.distanceTo(this.hunter.getEyePosition()) < STARTLE_RANGE + 1.0D) startle(point);
    }

    public void glanceAtLeader(@Nullable Hunter leader) {
        if (leader == null || this.hunter.isFighting() || !this.hunter.hasLineOfSight(leader)) return;
        queueGlance(GazeInterest.of(GazeKind.ALLY, leader), Mth.nextInt(this.hunter.getRandom(), MIN_LEADER_GLANCE, MAX_LEADER_GLANCE), LEADER_GLANCE_EXPIRY);
    }

    private void glare(Player player) {
        if (this.hunter.isFighting() || this.hunter.isRetreating() || this.hunter.isEvading()) return;
        RandomSource random = this.hunter.getRandom();
        int ticks = Mth.nextInt(random, MIN_GLARE_TICKS, MAX_GLARE_TICKS);
        capture(player, ticks);
        if (this.hunter.getMoveControl() instanceof HunterMoveControl control && !control.isLeapInProgress()) control.pause(GLARE_PAUSE_TICKS);
        this.attention.irritate(gameTime());
        if (!Helper.isHunter(player)) this.hunter.standOff(player, gameTime() + ticks);
    }

    void onAimedAt(Player player, long now) {
        if (this.hunter.isFighting() || this.hunter.isRetreating() || this.hunter.isEvading()) return;
        holdCapture(player, now, AIMED_AT_HOLD_TICKS);
        if (!Helper.isHunter(player)) this.hunter.standOff(player, now + AIMED_AT_HOLD_TICKS);
    }

    public void holdCapture(Entity entity, long now, int ticks) {
        if (this.capture != null && this.capture.entity() == entity && this.capture.until() - now > CAPTURE_RENEW_TICKS) return;
        startCapture(new Capture(entity, entity.getEyePosition(), now + ticks));
    }

    private void startle(Vec3 point) {
        if (this.hunter.isFighting() || this.hunter.isRetreating() || this.hunter.isEvading()) return;
        RandomSource random = this.hunter.getRandom();
        int snap = Mth.nextInt(random, MIN_STARTLE_SNAP, MAX_STARTLE_SNAP);
        int freeze = Mth.nextInt(random, MIN_STARTLE_FREEZE, MAX_STARTLE_FREEZE);
        this.reaction = null;
        capture(point, snap + freeze);
        if (this.hunter.getMoveControl() instanceof HunterMoveControl control && !control.isLeapInProgress()) control.pause(snap + freeze);
        this.startledAt = gameTime();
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

    public void onPlayerInteract(Player player) {
        this.attention.onInteract(player, gameTime());
    }

    public void onPushedBy(Player player) {
        this.attention.onPushed(player, gameTime());
    }

    public void onHeard(SoundKind kind, boolean hostile, @Nullable Entity emitter, Vec3 estimate) {
        noteNovelty();
        if (kind.isUrgent() && estimate.distanceTo(this.hunter.position()) < LOUD_STARTLE_RANGE) startle(estimate.add(0.0D, HEARD_LIFT, 0.0D));
        if (!hostile) {
            if (emitter instanceof LivingEntity living) this.attention.onHeard(living, gameTime());
            return;
        }
        long now = gameTime();
        this.vigilance.onHostileSound(now);
        if (!(emitter instanceof LivingEntity heard) || !this.visibleThreats.contains(heard)) {
            this.alarm.raise(estimate.add(0.0D, HEARD_LIFT, 0.0D), emitter instanceof LivingEntity living ? living : null, false, now);
        }
        if (kind != SoundKind.STEPS || !(emitter instanceof LivingEntity living) || this.visibleThreats.contains(living)) return;
        Vec3 point = estimate.add(0.0D, HEARD_LIFT, 0.0D);
        this.sightings.put(living.getId(), new Sighting(living, point, now));
        if (isRunningAway() && (this.pursuer == null || this.pursuer == living) && now - this.lastLookBack >= MIN_CLOSE_LOOK_BACK) {
            this.heardPoint = point;
            this.nextLookBack = now;
        }
    }

    public void tick() {
        long now = gameTime();
        select(now);
        updateGazePoint(now);
        Vec3 point = gazePoint();
        if (point != null) this.sectors.record(yawTo(point), now);
        this.twist = computeTwist(now);
        sync(now);
    }

    private void select(long now) {
        expire(now);
        absorbLookTarget();
        trackThreats(now);
        this.alarm.tick(now);
        watchAftermath(now);
        if (now % ALLY_CHECK_INTERVAL == 0) watchAllyLosses(now);
        this.attention.tick(now, hostiles(), isFleeing());
        this.vigilance.update(now);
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
        this.mind = determineMind(now);
        if (this.mode.isConversation()) faceToPartner(now);
        if (this.fixation != null && this.fixation.interest().kind() == GazeKind.LOOK_BACK) {
            if (now < this.fixation.end() && isStillValid(this.fixation)) return;
            this.fixation = null;
        }
        if (startLookBack(now)) return;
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

    private boolean isRunningAway() {
        if (!isWalking()) return false;
        return this.hunter.isEvading() || this.hunter.getBrain().getMemory(ModMemoryTypes.SQUAD_WITHDRAW.get()).map(WithdrawOrder::run).orElse(false);
    }

    private boolean startLookBack(long now) {
        if (!isRunningAway()) {
            this.nextLookBack = NOT_SCHEDULED;
            this.heardPoint = null;
            return false;
        }
        if (this.nextLookBack == NOT_SCHEDULED) {
            this.nextLookBack = now + lookBackInterval();
            return false;
        }
        if (now < this.nextLookBack) return false;
        if (this.hunter.getMoveControl() instanceof HunterMoveControl control && control.isLeaping()) return false;

        GazeInterest interest = lookBackInterest(now);
        this.nextLookBack = now + lookBackInterval();
        this.heardPoint = null;
        this.lastLookBack = now;
        this.lookBackSide = -this.lookBackSide;
        start(interest, now, true);
        return true;
    }

    private GazeInterest lookBackInterest(long now) {
        if (this.heardPoint != null) return GazeInterest.at(GazeKind.LOOK_BACK, this.heardPoint).withKey(GazeKind.LOOK_BACK);
        LivingEntity pursuer = this.pursuer;
        if (pursuer != null && this.visibleThreats.contains(pursuer)) return GazeInterest.of(GazeKind.LOOK_BACK, pursuer);
        Sighting sighting = pursuer != null ? this.sightings.get(pursuer.getId()) : null;
        if (sighting != null && now - sighting.time() <= LAST_SEEN_TICKS) return GazeInterest.at(GazeKind.LOOK_BACK, sighting.point()).withKey(GazeKind.LOOK_BACK);
        return GazeInterest.at(GazeKind.LOOK_BACK, GazeSectors.farthestVisible(this.hunter, this.hunter.getYRot() + 180.0F)).withKey(GazeKind.LOOK_BACK);
    }

    private int lookBackInterval() {
        RandomSource random = this.hunter.getRandom();
        LivingEntity pursuer = this.pursuer;
        int ticks;
        if (pursuer == null || !this.visibleThreats.contains(pursuer)) {
            ticks = Mth.nextInt(random, MIN_LOST_LOOK_BACK, MAX_LOST_LOOK_BACK);
        } else {
            double distance = pursuer.distanceTo(this.hunter);
            if (distance < CLOSE_PURSUER_DISTANCE) {
                ticks = Mth.nextInt(random, MIN_CLOSE_LOOK_BACK, MAX_CLOSE_LOOK_BACK);
            } else if (distance < dangerRadius(pursuer)) {
                ticks = Mth.nextInt(random, MIN_NEAR_LOOK_BACK, MAX_NEAR_LOOK_BACK);
            } else {
                ticks = Mth.nextInt(random, MIN_FAR_LOOK_BACK, MAX_FAR_LOOK_BACK);
            }
        }
        return isRearWatcher() ? ticks : ticks * 2;
    }

    private boolean isRearWatcher() {
        HunterSquad squad = this.hunter.getSquad();
        LivingEntity pursuer = this.pursuer;
        if (squad == null || pursuer == null || squad.members().size() < REAR_WATCHER_SQUAD_SIZE) return true;
        double mine = this.hunter.distanceToSqr(pursuer);
        int closer = 0;
        for (Hunter member : squad.members()) {
            if (member != this.hunter && member.isAlive() && member.distanceToSqr(pursuer) < mine) closer++;
        }
        return closer < REAR_WATCHERS;
    }

    private double dangerRadius(LivingEntity threat) {
        HunterSquad squad = this.hunter.getSquad();
        return squad != null ? squad.retreat().dangerRadius(threat) : ThreatProfile.of(threat).dangerRadius();
    }

    private float computeTwist(long now) {
        Fixation fixation = this.fixation;
        if (this.capture != null || fixation == null || fixation.interest().kind() != GazeKind.LOOK_BACK || !isWalking()) return 0.0F;
        float offset = Mth.wrapDegrees(yawTo(fixation.interest().pointAt(fixation.progress(now))) - this.hunter.getYRot());
        float distance = Math.abs(offset);
        if (distance <= HunterLookControl.MAX_HEAD_YAW) return 0.0F;
        float side = distance >= DIRECTLY_BEHIND ? this.lookBackSide : Math.signum(offset);
        return side * Math.min(MAX_TWIST, distance - HunterLookControl.MAX_HEAD_YAW);
    }

    public boolean slowsForLookBack() {
        if (this.fixation == null || this.fixation.interest().kind() != GazeKind.LOOK_BACK || this.capture != null) return false;
        HunterSquad squad = this.hunter.getSquad();
        LivingEntity pursuer = this.pursuer;
        return squad == null || pursuer == null || !squad.retreat().isFastPursuer(pursuer, this.hunter);
    }

    private boolean isPursuer(@Nullable Entity entity) {
        return entity != null && entity == this.pursuer;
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

    public void preview(long now) {
        float angle = (now % PREVIEW_PERIOD) * Mth.TWO_PI / PREVIEW_PERIOD;
        float yaw = this.hunter.getYHeadRot() * Mth.DEG_TO_RAD;
        Vec3 forward = new Vec3(-Mth.sin(yaw), 0.0D, Mth.cos(yaw));
        Vec3 side = new Vec3(Mth.cos(yaw), 0.0D, Mth.sin(yaw));
        this.capture = null;
        this.gazeEntity = null;
        this.gazePoint = this.hunter.getEyePosition()
                .add(forward.scale(PREVIEW_DISTANCE))
                .add(side.scale(Mth.cos(angle) * PREVIEW_RADIUS))
                .add(0.0D, Mth.sin(angle) * PREVIEW_RADIUS, 0.0D);
        sync(now);
    }

    private void sync(long now) {
        SynchedEntityData data = this.hunter.getEntityData();
        Vec3 point = this.gazePoint;
        boolean none = this.gazeEntity == null && point == null;
        data.set(Hunter.DATA_GAZE_FLAGS, (byte) ((this.capture != null ? FLAG_CAPTURED : 0) | (none ? FLAG_NONE : 0) | (now - this.startledAt < STARTLE_FLAG_TICKS ? FLAG_STARTLED : 0) | (this.hunter.isAiming() ? FLAG_AIMING : 0)));
        data.set(Hunter.DATA_GAZE_ENTITY, this.gazeEntity != null ? this.gazeEntity.getId() : NO_ENTITY);
        data.set(Hunter.DATA_GAZE_ANCHOR, (byte) this.gazeAnchor.ordinal());
        data.set(Hunter.DATA_GAZE_SACCADE, this.saccades);
        data.set(Hunter.DATA_GAZE_VIGILANCE, (byte) Math.round(this.vigilance.value() * VIGILANCE_STEPS));
        data.set(Hunter.DATA_GAZE_TWIST, (byte) (Math.round(this.twist / TWIST_STEP) * TWIST_STEP));
        data.set(Hunter.DATA_GAZE_MIND, (byte) this.mind.ordinal());
        watchTarget(now);
        trackCombat(now);
        this.expression = chooseExpression(now);
        data.set(Hunter.DATA_EXPRESSION, this.expression == null ? "" : this.expression.identifier().toString());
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
        this.previousThreats.clear();
        this.previousThreats.addAll(this.visibleThreats);
        this.visibleThreats.clear();
        for (LivingEntity hostile : hostiles()) {
            if (hostile.isAlive() && hostile.distanceTo(this.hunter) <= THREAT_RANGE) see(hostile, now);
        }
        HunterSquad squad = this.hunter.getSquad();
        if (now % SCAN_INTERVAL == 0) {
            this.visibleInvincible.clear();
            if (squad != null) {
                for (LivingEntity threat : squad.retreat().invincibleThreats()) {
                    if (threat.isAlive() && threat.distanceTo(this.hunter) <= INVINCIBLE_RANGE && this.hunter.getSensing().hasLineOfSight(threat)) this.visibleInvincible.add(threat);
                }
            }
        }
        for (LivingEntity threat : this.visibleInvincible) {
            if (threat.isAlive() && !this.visibleThreats.contains(threat)) see(threat, now);
        }
        this.sightings.values().removeIf(sighting -> now - sighting.time() > LAST_SEEN_TICKS || !sighting.entity().isAlive());
        for (LivingEntity lost : this.previousThreats) {
            if (this.visibleThreats.contains(lost) || !lost.isAlive()) continue;
            Sighting sighting = this.sightings.get(lost.getId());
            if (sighting != null) this.alarm.raise(sighting.point(), lost, false, now);
        }
        updatePursuer(squad);
    }

    private void see(LivingEntity threat, long now) {
        this.visibleThreats.add(threat);
        this.sightings.put(threat.getId(), new Sighting(threat, GazeAnchor.of(threat).resolve(threat, 1.0F), now));
        int id = threat.getId();
        boolean known = this.knownThreats.containsKey(id) && now - this.knownThreats.get(id) <= THREAT_FORGET_TICKS;
        this.knownThreats.put(id, now);
        if (!known && unreachableEntry(threat) == null) notify(GazeInterest.of(GazeKind.THREAT, threat), true);
        if (!known) this.alarm.raise(GazeAnchor.of(threat).resolve(threat, 1.0F), threat, true, now);
    }

    private void updatePursuer(@Nullable HunterSquad squad) {
        LivingEntity danger = this.hunter.getBrain().getMemory(ModMemoryTypes.DANGER.get()).orElse(null);
        LivingEntity attacker = this.hunter.getLastHurtByMob();
        LivingEntity best = null;
        double bestDistance = Double.MAX_VALUE;
        for (LivingEntity threat : this.visibleThreats) {
            boolean chasing = threat == danger || threat == attacker || (threat instanceof Mob mob && mob.getTarget() == this.hunter)
                    || (squad != null && squad.retreat().invincibleThreats().contains(threat) && threat.distanceTo(this.hunter) < squad.retreat().dangerRadius(threat));
            if (!chasing) continue;
            double distance = threat.distanceToSqr(this.hunter);
            if (distance < bestDistance) {
                bestDistance = distance;
                best = threat;
            }
        }
        if (best == null && danger != null && danger.isAlive()) best = danger;
        if (best != null) {
            this.pursuer = best;
        } else if (this.pursuer != null && (!this.pursuer.isAlive() || !this.sightings.containsKey(this.pursuer.getId()))) {
            this.pursuer = null;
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
        if (this.hunter.isEvading() || this.hunter.isRetreating()) return isWalking() ? GazeMode.RETREAT : GazeMode.RETREAT_STANDING;
        if (this.hunter.isFighting()) {
            if (!this.hunter.isMeleeClass()) {
                boolean charging = this.hunter.isUsingItem() && this.hunter.getUseItem().getItem() instanceof CrossbowItem;
                return charging ? GazeMode.RANGED_CHARGING : GazeMode.RANGED;
            }
            LivingEntity target = this.hunter.getTarget();
            return target != null && this.hunter.distanceTo(target) < CLOSE_TARGET_DISTANCE ? GazeMode.WARRIOR_CLOSE : GazeMode.WARRIOR;
        }
        if (!this.attention.waryPlayers(now).isEmpty()) return GazeMode.WARY;
        if (hasOffer(GazeKind.TASK)) return GazeMode.TASK;
        if (this.attention.partner() != null) {
            if (this.attention.openingLeft(now) > 0) return GazeMode.CONVERSATION_OPENING;
            return this.attention.isAwkward(now) ? GazeMode.CONVERSATION_AWKWARD : GazeMode.CONVERSATION;
        }
        HunterSquad squad = this.hunter.getSquad();
        if (squad != null && squad.isOnGuard(now) && (squad.leader() == this.hunter || this.hunter.getBrain().hasMemoryValue(ModMemoryTypes.SQUAD_POSITION.get())
                || this.hunter.getBrain().hasMemoryValue(ModMemoryTypes.SQUAD_MARCH.get()))) {
            return GazeMode.GUARD;
        }
        return isWalking() ? GazeMode.RELAXED_WALKING : GazeMode.RELAXED_STANDING;
    }

    private MindState determineMind(long now) {
        float alert = this.vigilance.value();
        switch (this.mode) {
            case WARRIOR, WARRIOR_CLOSE, RANGED, RANGED_CHARGING, RETREAT, RETREAT_STANDING -> {
                return MindState.COMBAT;
            }
            case WARY -> {
                return MindState.ALARMED;
            }
            case CONVERSATION_OPENING, CONVERSATION, CONVERSATION_AWKWARD -> {
                return MindState.TALKING;
            }
            default -> {
            }
        }
        if (alert >= ALARMED_VIGILANCE || isAlarmed(now)) return MindState.ALARMED;
        if (this.mode == GazeMode.TASK) return this.hunter.isAtLookoutSpot() ? MindState.ATTENTIVE : MindState.BUSY;
        if (this.mode == GazeMode.GUARD || alert >= ATTENTIVE_VIGILANCE) return MindState.ATTENTIVE;
        if (this.mode == GazeMode.RELAXED_STANDING && now - this.lastNovelty >= PENSIVE_AFTER) return MindState.PENSIVE;
        return MindState.CALM;
    }

    public void forceExpression(@Nullable ResourceKey<HunterExpression> expression, long until) {
        this.forcedExpression = expression;
        this.forcedExpressionUntil = until;
    }

    public @Nullable ResourceKey<HunterExpression> expression() {
        return this.expression;
    }

    private @Nullable ResourceKey<HunterExpression> chooseExpression(long now) {
        if (this.forcedExpression != null && now < this.forcedExpressionUntil) return this.forcedExpression;
        switch (this.mode) {
            case CONVERSATION_OPENING -> {
                return HunterExpressions.ATTENTIVE;
            }
            case CONVERSATION_AWKWARD -> {
                return HunterExpressions.UNEASY;
            }
            case WARY -> {
                return this.attention.waryPlayers(now).stream().allMatch(Helper::isHunter) ? HunterExpressions.UNEASY : HunterExpressions.SUSPICIOUS;
            }
            default -> {
            }
        }
        if (this.mind == MindState.COMBAT) return combatExpression(now);
        if (this.attention.isIrritated(now)) return HunterExpressions.IRRITATED;
        if (this.attention.isSideEyeing(now)) return HunterExpressions.SIDE_EYE;
        HunterSquad squad = this.hunter.getSquad();
        if (this.mind == MindState.ALARMED || squad != null && squad.noiseCheck().isActive()) return HunterExpressions.SUSPICIOUS;
        if (this.mode.isConversation()) return null;
        if (squad != null && isWatchedByLeader(squad)) return HunterExpressions.BASHFUL;
        if ((this.mode.isRelaxed() || this.mode == GazeMode.GUARD) && this.hunter.level().isDarkOutside()) return HunterExpressions.TIRED;
        if (this.mind == MindState.PENSIVE) return HunterExpressions.PENSIVE;
        return null;
    }

    private ResourceKey<HunterExpression> combatExpression(long now) {
        if (this.hunter.getTarget() instanceof Player player && Helper.isHunter(player)) return HunterExpressions.FOCUSED;
        HunterSquad squad = this.hunter.getSquad();
        double ratio = squad != null ? squad.retreat().ratio() : Double.POSITIVE_INFINITY;
        if (ratio < AFRAID_RATIO) return HunterExpressions.AFRAID;
        return now - this.combatSince >= WEARY_AFTER ? HunterExpressions.WEARY : HunterExpressions.FOCUSED;
    }

    private void trackCombat(long now) {
        if (this.mind != MindState.COMBAT) return;
        if (now - this.lastCombat > COMBAT_BREAK) this.combatSince = now;
        this.lastCombat = now;
    }

    private boolean isWatchedByLeader(HunterSquad squad) {
        Hunter leader = squad.leader();
        return leader != null && leader != this.hunter && this.mode.isRelaxed() && lookedAt() == leader && leader.getGaze().lookedAt() == this.hunter;
    }

    private void watchTarget(long now) {
        LivingEntity target = this.hunter.getTarget();
        LivingEntity lost = this.heldTarget;
        this.heldTarget = target;
        if (target != null || lost == null || !lost.isAlive() || lost.isRemoved() || now < this.nextFlutter) return;
        this.nextFlutter = now + FLUTTER_COOLDOWN;
        this.hunter.playExpression(HunterExpressions.FLUTTER);
    }

    private boolean isAlarmed(long now) {
        return this.alarm.isActive(now);
    }

    public HunterAlarm alarm() {
        return this.alarm;
    }

    private void watchAftermath(long now) {
        LivingEntity target = this.hunter.getTarget();
        if (target != null) {
            this.lastTarget = target;
            return;
        }
        LivingEntity fallen = this.lastTarget;
        this.lastTarget = null;
        if (fallen == null || !fallen.isDeadOrDying() || fallen.level() != this.hunter.level()) return;
        RandomSource random = this.hunter.getRandom();
        queueGlance(GazeInterest.at(GazeKind.LAST_SEEN, fallen.position().add(0.0D, 0.3D, 0.0D)).withKey(new AftermathKey(fallen.getId())), Mth.nextInt(random, MIN_AFTERMATH_LOOK, MAX_AFTERMATH_LOOK), AFTERMATH_EXPIRY);
        GazeInterest scan = this.sectors.pick(this.hunter, now, null, false, null, watchYaw(), null);
        if (scan != null) queueGlance(scan, Mth.nextInt(random, MIN_AFTERMATH_GLANCE, MAX_AFTERMATH_GLANCE), AFTERMATH_EXPIRY);
        HunterSquad squad = this.hunter.getSquad();
        if (squad == null) return;
        int glanced = 0;
        for (Hunter member : squad.members()) {
            if (glanced >= AFTERMATH_ALLIES) break;
            if (member == this.hunter || !member.isAlive() || member.distanceTo(this.hunter) > AFTERMATH_RANGE) continue;
            queueGlance(GazeInterest.of(GazeKind.ALLY, member), Mth.nextInt(random, MIN_AFTERMATH_GLANCE, MAX_AFTERMATH_GLANCE), AFTERMATH_EXPIRY);
            glanced++;
        }
    }

    private void watchAllyLosses(long now) {
        for (Hunter ally : this.trackedAllies) {
            if (!ally.isDeadOrDying() || ally.level() != this.hunter.level() || ally.distanceTo(this.hunter) > LOSS_RANGE) continue;
            this.glances.clear();
            queueGlance(GazeInterest.at(GazeKind.LAST_SEEN, ally.position().add(0.0D, 0.3D, 0.0D)).withKey(new AftermathKey(ally.getId())), Mth.nextInt(this.hunter.getRandom(), MIN_AFTERMATH_LOOK, MAX_AFTERMATH_LOOK), AFTERMATH_EXPIRY);
            this.vigilance.raise(LOSS_VIGILANCE, now + LOSS_VIGILANCE_TICKS);
        }
        this.trackedAllies.clear();
        HunterSquad squad = this.hunter.getSquad();
        if (squad == null) return;
        for (Hunter member : squad.members()) {
            if (member != this.hunter && member.isAlive()) this.trackedAllies.add(member);
        }
    }

    private Vec3 avoidSun(Vec3 point) {
        Level level = this.hunter.level();
        if (!level.isBrightOutside() || level.isRaining() || level.dimensionType().hasFixedTime()) return point;
        double phase = Math.floorMod(level.getDefaultClockTime(), 24000L) / 24000.0D * Math.PI * 2.0D;
        Vec3 sun = new Vec3(Math.cos(phase), Math.sin(phase), 0.0D);
        if (sun.y <= 0.0D) return point;
        Vec3 eye = this.hunter.getEyePosition();
        Vec3 offset = point.subtract(eye);
        double distance = offset.length();
        if (distance < 1.0E-3D) return point;
        double angle = Math.toDegrees(Math.acos(Mth.clamp(offset.scale(1.0D / distance).dot(sun), -1.0D, 1.0D)));
        if (angle >= SUN_AVOID_ANGLE) return point;
        float yaw = yawOf(offset);
        float pitch = (float) -Math.toDegrees(Math.asin(Mth.clamp(offset.y / distance, -1.0D, 1.0D)));
        return eye.add(Vec3.directionFromRotation(pitch + SUN_DROP, yaw).scale(distance));
    }

    private void noteNovelty() {
        this.lastNovelty = gameTime();
    }

    public MindState mind() {
        return this.mind;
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
            case PARTNER -> interest.entity() == this.attention.partner();
            case AVERT -> this.attention.partner() != null;
            default -> true;
        };
    }

    private void choose(long now) {
        if (isLazy() && unreachableInterests().isEmpty()) {
            chooseLazily(now);
            return;
        }
        this.candidates.clear();
        List<Group> groups = new ArrayList<>();
        double total = 0.0D;
        for (GazeMode.Category category : GazeMode.Category.values()) {
            double weight = this.mode.weight(category);
            if (weight <= 0.0D) continue;
            if (category == GazeMode.Category.FEET && !this.ground.allowsFlatFeet(now, isFleeing())) continue;
            if (category == GazeMode.Category.SCAN) weight *= 1.0D + this.vigilance.value();
            if (category == GazeMode.Category.PARTNER && this.lastKind == GazeKind.PARTNER && this.mode != GazeMode.CONVERSATION_OPENING) continue;
            List<GazeInterest> options = gather(category, now);
            options.removeIf(option -> option.kind().isSecondary() && !isPursuer(option.entity()) && isRecent(option.key(), now));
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

    private boolean isLazy() {
        return this.mind.isIdle() && (this.mode == GazeMode.RELAXED_STANDING || this.mode == GazeMode.RELAXED_WALKING);
    }

    private void chooseLazily(long now) {
        RandomSource random = this.hunter.getRandom();
        boolean walking = this.mode == GazeMode.RELAXED_WALKING;
        this.candidates.clear();
        if (now >= this.nextShift) {
            List<GazeInterest> reasons = new ArrayList<>(socialInterests(now));
            reasons.removeIf(option -> option.kind() == GazeKind.CREATURE && option.weight() <= SALIENCE_THRESHOLD);
            addEvents(reasons, now);
            reasons.removeIf(option -> option.kind().isSecondary() && isRecent(option.key(), now));
            this.candidates.addAll(reasons);
            GazeInterest side = null;
            if (!reasons.isEmpty()) {
                side = pick(reasons, random);
            } else if (random.nextFloat() < AIMLESS_CHANCE) {
                List<GazeInterest> aimless = new ArrayList<>();
                addLookAround(aimless);
                side = aimless.getFirst();
            }
            int look = sideLookTicks(walking, random);
            this.nextShift = now + look + shiftInterval(walking, random);
            if (side != null) {
                start(side, now, false, look, false);
                return;
            }
        }
        GazeInterest rest = walking ? restWhileWalking() : null;
        if (rest == null) rest = restInterest(random);
        this.candidates.add(rest);
        long until = Math.max(now + MIN_FIXATION_TICKS, this.nextShift);
        this.fixation = new Fixation(rest, now, until, false, false);
        this.lastKind = rest.kind();
    }

    private @Nullable GazeInterest restWhileWalking() {
        List<GazeInterest> path = pathInterests();
        return path.isEmpty() ? null : path.getFirst();
    }

    private GazeInterest restInterest(RandomSource random) {
        float pitch = Mth.nextFloat(random, MIN_REST_PITCH, MAX_REST_PITCH);
        if (this.hunter.level().isRainingAt(this.hunter.blockPosition().above(2))) pitch += Mth.nextFloat(random, MIN_RAIN_DROP, MAX_RAIN_DROP);
        double distance = Mth.nextDouble(random, MIN_REST_DISTANCE, MAX_REST_DISTANCE);
        Vec3 point = this.hunter.getEyePosition().add(Vec3.directionFromRotation(pitch, this.hunter.yBodyRot).scale(distance));
        return GazeInterest.at(GazeKind.REST, point).withKey(GazeKind.REST);
    }

    private int sideLookTicks(boolean walking, RandomSource random) {
        if (walking) return Mth.nextInt(random, MIN_WALKING_LOOK, MAX_WALKING_LOOK);
        return this.mind == MindState.PENSIVE ? Mth.nextInt(random, MIN_PENSIVE_LOOK, MAX_PENSIVE_LOOK) : Mth.nextInt(random, MIN_STANDING_LOOK, MAX_STANDING_LOOK);
    }

    private int shiftInterval(boolean walking, RandomSource random) {
        if (walking) return Mth.nextInt(random, MIN_WALKING_SHIFT, MAX_WALKING_SHIFT);
        int interval = this.mind == MindState.PENSIVE ? Mth.nextInt(random, MIN_PENSIVE_SHIFT, MAX_PENSIVE_SHIFT) : Mth.nextInt(random, MIN_STANDING_SHIFT, MAX_STANDING_SHIFT);
        return this.hunter.level().isDarkOutside() ? Math.round(interval * NIGHT_SHIFT_FACTOR) : interval;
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
        int ticks = Mth.nextInt(this.hunter.getRandom(), kind.minTicks(), kind.maxTicks());
        if (kind == GazeKind.PARTNER && this.mode == GazeMode.CONVERSATION_OPENING) ticks = Math.max(ticks, this.attention.openingLeft(now));
        start(interest, now, urgent, ticks, false);
    }

    private void start(GazeInterest interest, long now, boolean urgent, int ticks, boolean ground) {
        if (interest.entity() == null && interest.sweepEnd() == null && SUN_AVOIDING.contains(interest.kind())) {
            Vec3 shaded = avoidSun(interest.point());
            if (shaded != interest.point()) interest = new GazeInterest(interest.kind(), null, shaded, null, interest.key(), interest.weight());
        }
        GazeKind kind = interest.kind();
        RandomSource random = this.hunter.getRandom();
        float alert = this.vigilance.value();
        int duration = ticks;
        if (kind != GazeKind.TARGET && kind != GazeKind.LOOK_BACK) {
            duration = Math.max(MIN_FIXATION_TICKS, Math.round(duration * Mth.lerp(alert, 1.0F, VIGILANT_DURATION_FACTOR)));
        }
        if (!urgent && this.mode.isRelaxed() && !isLazy() && CALM_KINDS.contains(kind)) {
            duration = Math.round(duration * Mth.nextFloat(random, MIN_CALM_FACTOR, MAX_CALM_FACTOR));
        }
        if (kind != GazeKind.LOOK_BACK && isWalking() && Math.abs(Mth.wrapDegrees(yawTo(interest.pointAt(0.0D)) - this.hunter.yBodyRot)) > SHOULDER_ANGLE) {
            duration = Math.min(duration, Mth.nextInt(random, MIN_SHOULDER_TICKS, MAX_SHOULDER_TICKS));
        }
        this.fixation = new Fixation(interest, now, now + duration, urgent, ground);
        this.lastKind = kind;
        Entity entity = interest.entity();
        if (entity != null && entity == this.nodTarget) {
            nod(now);
            this.nodTarget = null;
        }
        if (entity != null) this.attention.onFixation(entity, now);
        if (kind.isSecondary() && !isPursuer(entity)) {
            int min = MIN_RETURN_TICKS;
            int max = MAX_RETURN_TICKS;
            if (this.attention.isWary(entity, now)) {
                min = MIN_THREAT_RETURN_TICKS;
                max = MAX_THREAT_RETURN_TICKS;
            } else if (kind.isThreat()) {
                min = Math.round(Mth.lerp(alert, MIN_RETURN_TICKS, MIN_THREAT_RETURN_TICKS));
                max = Math.round(Mth.lerp(alert, MAX_RETURN_TICKS, MAX_THREAT_RETURN_TICKS));
            } else if (this.attention.isAttention(entity)) {
                min = MIN_ATTENTION_RETURN_TICKS;
                max = MAX_ATTENTION_RETURN_TICKS;
            }
            this.recent.put(interest.key(), now + duration + Mth.nextInt(random, min, max));
        }
    }

    private List<GazeInterest> gather(GazeMode.Category category, long now) {
        return switch (category) {
            case PATH -> pathInterests();
            case FEET -> feetInterests();
            case TARGET -> targetInterests();
            case THREATS -> threatInterests(now);
            case SCAN -> scanInterests(now);
            case SOCIAL -> socialInterests(now);
            case OTHER -> otherInterests(now);
            case TASK -> offered(GazeKind.TASK, 1.0D);
            case PARTNER -> partnerInterests();
            case AVERT -> avertInterests();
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
        long now = gameTime();
        if (enemy.distanceTo(this.hunter) > UNREACHABLE_RANGE || isRecent(new GlanceKey(enemy.getId()), now)) return;
        this.recent.put(new GlanceKey(enemy.getId()), now + GLANCE_INTERVAL);
        queueGlance(GazeInterest.of(GazeKind.UNREACHABLE, enemy), Mth.nextInt(this.hunter.getRandom(), MIN_GLANCE_TICKS, MAX_GLANCE_TICKS), GLANCE_EXPIRY);
    }

    public void glanceAtRepelled(LivingEntity creature) {
        long now = gameTime();
        if (isRecent(new GlanceKey(creature.getId()), now)) return;
        this.recent.put(new GlanceKey(creature.getId()), now + Mth.nextInt(this.hunter.getRandom(), MIN_REPELLED_GLANCE_INTERVAL, MAX_REPELLED_GLANCE_INTERVAL));
        queueGlance(GazeInterest.of(GazeKind.THREAT, creature), Mth.nextInt(this.hunter.getRandom(), MIN_GLANCE_TICKS, MAX_GLANCE_TICKS), GLANCE_EXPIRY);
    }

    void queueGlance(GazeInterest interest, int ticks, int expiry) {
        noteNovelty();
        this.glances.removeIf(glance -> glance.interest().entity() == interest.entity() && glance.interest().kind() == interest.kind());
        if (this.glances.size() >= MAX_GLANCES) this.glances.removeFirst();
        this.glances.add(new Glance(interest, gameTime() + expiry, ticks));
    }

    private boolean startGlance(long now) {
        this.glances.removeIf(glance -> now > glance.expires() || !glance.interest().isValidFor(this.hunter));
        if (this.glances.isEmpty() || this.mode == GazeMode.WARRIOR_CLOSE) return false;
        if (this.fixation != null && (this.fixation.urgent() || this.fixation.ground())) return false;
        if (this.mind.isIdle() && this.fixation != null && now - this.fixation.start() < RELAXED_GLANCE_WAIT) return false;
        Glance glance = this.glances.removeFirst();
        if (this.mind == MindState.PENSIVE && isMinorCreature(glance.interest())) return false;
        Entity entity = glance.interest().entity();
        if (this.fixation != null && entity != null && this.fixation.interest().entity() == entity) return false;
        start(glance.interest(), now, false, glance.ticks(), false);
        return true;
    }

    private static boolean isMinorCreature(GazeInterest interest) {
        Entity entity = interest.entity();
        return interest.kind() == GazeKind.CREATURE && entity != null && !(entity instanceof Player) && !(entity instanceof Hunter);
    }

    public void faceTowards(Vec3 point) {
        if (!isWalking()) requestTurn(yawTo(point), gameTime());
    }

    private List<GazeInterest> threatInterests(long now) {
        GazeKind kind = this.mode == GazeMode.RETREAT ? GazeKind.OVER_SHOULDER : GazeKind.THREAT;
        LivingEntity target = this.hunter.getTarget();
        HunterSquad squad = this.hunter.getSquad();
        List<LivingEntity> invincible = squad != null ? squad.retreat().invincibleThreats() : List.of();
        List<GazeInterest> list = new ArrayList<>();
        for (LivingEntity threat : this.visibleThreats) {
            if (threat == target || !threat.isAlive() || unreachableEntry(threat) != null) continue;
            if (invincible.contains(threat)) {
                list.add(GazeInterest.of(kind, threat).withWeight(INVINCIBLE_WEIGHT));
                continue;
            }
            double distance = threat.distanceTo(this.hunter);
            double weight = 1.0D + Math.max(0.0D, THREAT_RANGE - distance) / THREAT_RANGE;
            if (threat instanceof Mob mob && mob.getTarget() == this.hunter) weight *= TARGETING_ME_FACTOR;
            list.add(GazeInterest.of(kind, threat).withWeight(weight));
        }
        this.hunter.getBrain().getMemory(ModMemoryTypes.DANGER.get()).ifPresent(danger -> {
            if (danger != target && danger.isAlive() && list.stream().noneMatch(interest -> interest.entity() == danger)) {
                list.add(GazeInterest.of(kind, danger).withWeight(DANGER_WEIGHT));
            }
        });
        for (Player player : this.attention.waryPlayers(now)) {
            if (player != target && list.stream().noneMatch(interest -> interest.entity() == player)) list.add(GazeInterest.of(kind, player).withWeight(WARY_WEIGHT));
        }
        for (GazeInterest offered : offered(GazeKind.THREAT, OFFERED_WEIGHT)) {
            if (offered.entity() != target) list.add(new GazeInterest(kind, offered.entity(), offered.point(), offered.sweepEnd(), offered.key(), offered.weight()));
        }
        for (Sighting sighting : this.sightings.values()) {
            LivingEntity threat = sighting.entity();
            if (this.visibleThreats.contains(threat) || threat == target || now - sighting.time() > LAST_SEEN_TICKS || unreachableEntry(threat) != null) continue;
            list.add(GazeInterest.at(GazeKind.LAST_SEEN, sighting.point()).withKey(new LastSeenKey(threat.getId())).withWeight(LAST_SEEN_WEIGHT));
        }
        return list;
    }

    private List<GazeInterest> scanInterests(long now) {
        List<GazeInterest> list = new ArrayList<>();
        HunterSquad squad = this.hunter.getSquad();
        Float moveYaw = isWalking() ? this.hunter.getYRot() : null;
        boolean alert = squad != null && (this.hunter.isFighting() || squad.isOnGuard(now));
        Float frontYaw = alert ? yawOf(squadFront(now)) : null;
        boolean focused = this.hunter.isFighting() && !this.mode.isRetreat();
        GazeInterest interest = this.sectors.pick(this.hunter, now, moveYaw, isFleeing(), frontYaw, watchYaw(), focused ? this.hunter.yBodyRot + 180.0F : null);
        if (interest != null) list.add(interest);
        return list;
    }

    private List<GazeInterest> retreatAllies() {
        List<GazeInterest> list = new ArrayList<>();
        HunterSquad squad = this.hunter.getSquad();
        Vec3 forward = isWalking() ? Vec3.directionFromRotation(0.0F, this.hunter.getYRot()) : null;
        Hunter nearest = null;
        double nearestDistance = OWN_AHEAD_RANGE_SQR;
        if (squad != null) {
            for (Hunter member : squad.members()) {
                if (member == this.hunter || !member.isAlive()) continue;
                Vec3 offset = member.position().subtract(this.hunter.position());
                if (forward != null && offset.dot(forward) <= 0.0D) continue;
                double distance = offset.lengthSqr();
                if (distance < nearestDistance) {
                    nearestDistance = distance;
                    nearest = member;
                }
            }
        }
        if (nearest != null) {
            list.add(GazeInterest.of(GazeKind.ALLY, nearest));
        } else {
            this.hunter.getBrain().getMemory(ModMemoryTypes.SQUAD_WITHDRAW.get()).ifPresent(order ->
                    list.add(GazeInterest.at(GazeKind.ALLY, order.target().add(0.0D, this.hunter.getEyeHeight(), 0.0D)).withKey(GazeKind.ALLY)));
        }
        return list;
    }

    private List<GazeInterest> socialInterests(long now) {
        if (this.mode.isRetreat()) return retreatAllies();
        List<GazeInterest> list = new ArrayList<>();
        boolean relaxed = this.mode.isRelaxed();
        HunterSquad squad = this.hunter.getSquad();
        Hunter leader = squad != null ? squad.leader() : null;
        boolean followsLeader = leader != null && leader != this.hunter && leader.isAlive() && leader.distanceToSqr(this.hunter) < LEADER_RANGE_SQR;
        if ((relaxed || this.mode == GazeMode.GUARD) && followsLeader) list.add(GazeInterest.of(GazeKind.ALLY, leader).withWeight(LEADER_WEIGHT * this.attention.habituationOf(leader, now)));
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

        this.attention.addSalience(list, now);
        list.addAll(offered(GazeKind.ALLY, OFFERED_WEIGHT));
        list.addAll(offered(GazeKind.PASSERBY, OFFERED_WEIGHT));
        return list;
    }

    private List<GazeInterest> otherInterests(long now) {
        List<GazeInterest> list = new ArrayList<>();
        switch (this.mode) {
            case GUARD -> list.add(frontInterest(now));
            case RELAXED_WALKING, WARY -> addEvents(list, now);
            case RELAXED_STANDING, TASK, CONVERSATION, CONVERSATION_AWKWARD -> {
                addLookAround(list);
                addEvents(list, now);
            }
            default -> {
            }
        }
        return list;
    }

    private List<GazeInterest> partnerInterests() {
        List<GazeInterest> list = new ArrayList<>();
        Player partner = this.attention.partner();
        if (partner != null) list.add(GazeInterest.of(GazeKind.PARTNER, partner));
        return list;
    }

    private List<GazeInterest> avertInterests() {
        List<GazeInterest> list = new ArrayList<>();
        Player partner = this.attention.partner();
        if (partner == null) return list;
        RandomSource random = this.hunter.getRandom();
        Vec3 eye = this.hunter.getEyePosition();
        float toPartner = yawTo(partner.position());
        float side = random.nextBoolean() ? 1.0F : -1.0F;
        float sideYaw = toPartner + side * Mth.nextFloat(random, MIN_AVERT_YAW, MAX_AVERT_YAW);
        float sidePitch = Mth.nextFloat(random, MIN_AVERT_PITCH, MAX_AVERT_PITCH);
        list.add(GazeInterest.at(GazeKind.AVERT, eye.add(Vec3.directionFromRotation(sidePitch, sideYaw).scale(AVERT_DISTANCE))).withKey(AvertKey.SIDE));
        float downYaw = toPartner + Mth.nextFloat(random, -DOWN_SPREAD, DOWN_SPREAD);
        float downPitch = Mth.nextFloat(random, MIN_DOWN_PITCH, MAX_DOWN_PITCH);
        list.add(GazeInterest.at(GazeKind.AVERT, eye.add(Vec3.directionFromRotation(downPitch, downYaw).scale(DOWN_DISTANCE))).withKey(AvertKey.DOWN));
        PathGaze.View view = this.pathView;
        if (view != null) list.add(GazeInterest.at(GazeKind.AVERT, view.ahead()).withKey(AvertKey.PATH));
        Vec3 hands = handsPoint(partner);
        if (hands != null) list.add(GazeInterest.at(GazeKind.AVERT, hands).withKey(AvertKey.HANDS).withWeight(HANDS_WEIGHT));
        return list;
    }

    private static @Nullable Vec3 handsPoint(Player player) {
        boolean main = !player.getMainHandItem().isEmpty();
        boolean off = !player.getOffhandItem().isEmpty();
        if (!main && !off) return null;
        Vec3 right = Vec3.directionFromRotation(0.0F, player.yBodyRot + 90.0F);
        double side = main && off ? 0.0D : main == (player.getMainArm() == HumanoidArm.RIGHT) ? HAND_SIDE : -HAND_SIDE;
        return player.position().add(0.0D, HAND_HEIGHT, 0.0D).add(right.scale(side));
    }

    private void faceToPartner(long now) {
        Player partner = this.attention.partner();
        if (partner == null || isWalking() || now < this.nextPartnerTurn) return;
        float yaw = yawTo(partner.position());
        if (Math.abs(Mth.wrapDegrees(yaw - this.hunter.yBodyRot)) <= PARTNER_TURN_ANGLE) return;
        this.nextPartnerTurn = now + PARTNER_TURN_INTERVAL;
        requestTurn(yaw, now);
    }

    void turnAwayFrom(Vec3 point) {
        long now = gameTime();
        if (this.fixation != null && this.fixation.interest().kind() == GazeKind.PARTNER) this.fixation = null;
        if (isWalking()) return;
        float away = yawTo(point) + 180.0F + Mth.nextFloat(this.hunter.getRandom(), -TURN_AWAY_SPREAD, TURN_AWAY_SPREAD);
        requestTurn(away, now);
    }

    public void followShot() {
        AABB around = this.hunter.getBoundingBox().inflate(SHOT_SEARCH_RANGE);
        List<Projectile> shots = this.hunter.level().getEntitiesOfClass(Projectile.class, around, projectile -> projectile.getOwner() == this.hunter && projectile.tickCount == 0);
        if (shots.isEmpty()) return;
        capture(shots.getFirst(), Mth.nextInt(this.hunter.getRandom(), MIN_FOLLOW_SHOT_TICKS, MAX_FOLLOW_SHOT_TICKS));
    }

    void turnShoulderTo(Entity watcher) {
        if (isWalking()) return;
        float side = this.hunter.getRandom().nextBoolean() ? 1.0F : -1.0F;
        requestTurn(yawTo(watcher.position()) + side * Mth.nextFloat(this.hunter.getRandom(), MIN_SHOULDER_TURN, MAX_SHOULDER_TURN), gameTime());
    }

    void breakOffFrom(Entity entity) {
        long now = gameTime();
        if (this.fixation != null && !this.fixation.urgent() && this.fixation.interest().entity() == entity) this.fixation = null;
        this.glances.removeIf(glance -> glance.interest().entity() == entity);
        this.recent.put(entity.getUUID(), now + Mth.nextInt(this.hunter.getRandom(), MIN_RETURN_TICKS, MAX_RETURN_TICKS));
    }

    void nodWhenLookingAt(Entity entity) {
        this.nodTarget = entity;
    }

    Vec3 avertPoint(Entity from) {
        RandomSource random = this.hunter.getRandom();
        float side = random.nextBoolean() ? 1.0F : -1.0F;
        float yaw = yawTo(from.position()) + side * Mth.nextFloat(random, MIN_AVERT_YAW, MAX_AVERT_YAW);
        float pitch = Mth.nextFloat(random, MIN_DOWN_PITCH, MAX_DOWN_PITCH) * 0.5F;
        return this.hunter.getEyePosition().add(Vec3.directionFromRotation(pitch, yaw).scale(DOWN_DISTANCE * 2.0D));
    }

    void nod(long now) {
        if (now - this.nodStart >= NOD_TICKS) this.nodStart = now;
    }

    public float nodOffset() {
        long age = gameTime() - this.nodStart;
        if (age < 0 || age >= NOD_TICKS) return 0.0F;
        return NOD_ANGLE * Mth.sin(Mth.PI * age / NOD_TICKS);
    }

    public boolean isHeadOnly() {
        Fixation fixation = this.fixation;
        return this.capture == null && fixation != null && fixation.interest().kind() == GazeKind.CREATURE && this.attention.isAttention(fixation.interest().entity());
    }

    public boolean slowsForConversation() {
        if (!this.mode.isConversation() || this.capture != null) return false;
        HunterSquad squad = this.hunter.getSquad();
        if (squad != null && squad.isOnGuard(gameTime())) return false;
        Brain<Hunter> brain = this.hunter.getBrain();
        return !brain.hasMemoryValue(ModMemoryTypes.SQUAD_POSITION.get()) && !brain.hasMemoryValue(ModMemoryTypes.SQUAD_WITHDRAW.get()) && !brain.hasMemoryValue(ModMemoryTypes.SQUAD_MARCH.get());
    }

    public @Nullable Entity lookedAt() {
        return this.gazeEntity;
    }

    public CreatureAttention attention() {
        return this.attention;
    }

    private void addEvents(List<GazeInterest> list, long now) {
        for (Event event : this.events) {
            if (now - event.time() <= EVENT_TICKS && event.interest().isValidFor(this.hunter)) list.add(event.interest().withWeight(EVENT_WEIGHT));
        }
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

    private static boolean wasRecentlyAttacked(LivingEntity ally) {
        return ally.getLastHurtByMob() != null && ally.tickCount - ally.getLastHurtByMobTimestamp() < ATTACKED_TICKS;
    }

    private float yawTo(Vec3 point) {
        return (float) (Mth.atan2(point.z - this.hunter.getZ(), point.x - this.hunter.getX()) * Mth.RAD_TO_DEG) - 90.0F;
    }

    private static float yawOf(Vec3 direction) {
        return (float) (Mth.atan2(direction.z, direction.x) * Mth.RAD_TO_DEG) - 90.0F;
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

    public float vigilance() {
        return this.vigilance.value();
    }

    public float twist() {
        return this.twist;
    }

    public long ticksUntilLookBack() {
        return this.nextLookBack == NOT_SCHEDULED ? -1L : Math.max(0L, this.nextLookBack - gameTime());
    }

    public @Nullable LivingEntity pursuer() {
        return this.pursuer;
    }

    public @Nullable Float watchYaw() {
        HunterSquad squad = this.hunter.getSquad();
        return squad != null ? squad.watch().yawFor(this.hunter) : null;
    }

    public List<Float> sectorStaleness() {
        long now = gameTime();
        List<Float> list = new ArrayList<>(GazeSectors.COUNT);
        for (int i = 0; i < GazeSectors.COUNT; i++) list.add(this.sectors.staleness(i, now, SECTOR_STALE_TICKS));
        return list;
    }

    private record Sighting(LivingEntity entity, Vec3 point, long time) {
    }

    private record LastSeenKey(int entityId) {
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

    private record AftermathKey(int entityId) {
    }

    private enum AvertKey {
        SIDE, DOWN, PATH, HANDS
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
