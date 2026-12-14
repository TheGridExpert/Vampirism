package de.teamlapen.vampirism.common.world.entity.hunter.gaze;

import de.teamlapen.vampirism.common.core.ModMemoryTypes;
import de.teamlapen.vampirism.common.util.Helper;
import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import de.teamlapen.vampirism.common.world.entity.hunter.brain.HunterMoveControl;
import de.teamlapen.vampirism.common.world.entity.hunter.expression.HunterExpressions;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.HunterSquad;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.march.SquadMarch;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.NearestVisibleLivingEntities;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class CreatureAttention {

    private static final long NEVER = Long.MIN_VALUE / 2;
    private static final int MAX_CREATURES = 16;
    private static final double SALIENCE_RANGE = 16.0D;
    private static final double PLAYER_RANGE = 10.0D;
    private static final float FIELD_OF_VIEW = 100.0F;
    private static final int FORGET_TICKS = 600;
    private static final float NOVELTY_PEAK = 3.0F;
    private static final int NOVELTY_TICKS = 100;
    private static final int SAME_TYPE_TICKS = 200;
    private static final float MIN_HABITUATION = 0.25F;
    private static final float HABITUATION_FACTOR = 0.7F;
    private static final float HABITUATION_RECOVERY = 0.001F;
    private static final float SQUAD_HABITUATION_FACTOR = 0.5F;
    private static final float MIN_SQUAD_HABITUATION = 0.15F;
    private static final double SHARP_CHANGE = 0.15D;
    private static final double JUMP_SPEED = 0.25D;
    private static final double RESTING_VERTICAL = 0.05D;
    private static final double FALL_DISTANCE = 2.0D;
    private static final int SHARP_TICKS = 20;
    private static final double PERSONAL_ZONE = 1.2D;
    private static final double SOCIAL_ZONE = 3.5D;
    private static final int LOOK_SIGNAL_TICKS = 6;
    private static final double LOOK_COS = Math.cos(Math.toRadians(10.0D));

    private static final double PLAYER_BASE = 2.0D;
    private static final double STRANGER_BASE = 1.5D;
    private static final double ALLY_BASE = 1.0D;
    private static final double ANIMAL_BASE = 0.6D;
    private static final double SHARP_BONUS = 1.0D;
    private static final double PERSONAL_BONUS = 2.0D;
    private static final double SOCIAL_BONUS = 1.0D;
    private static final double LOOKING_BONUS = 2.0D;
    private static final double ATTENTION_FACTOR = 3.0D;

    private static final int DECAY_INTERVAL = 20;
    private static final float MAX_SCORE = 20.0F;
    private static final float ATTENTION_SCORE = 4.0F;
    private static final float ENGAGE_SCORE = 6.0F;
    private static final float RELEASE_SCORE = 2.0F;
    private static final double FAST_APPROACH = 0.2D;
    private static final int APPROACH_MEMORY = 20;
    private static final double APPROACH_DISTANCE = 3.0D;
    private static final double APPROACH_RESET_DISTANCE = 5.0D;
    private static final double STOPPED_SPEED = 0.03D;
    private static final float FRONT_ANGLE = 60.0F;
    private static final double FRONT_DISTANCE = 3.0D;
    private static final int FRONT_TICKS = 10;
    private static final double STARE_DISTANCE = 8.0D;
    private static final int STARE_FIRST_TICKS = 10;
    private static final int STARE_STEP_TICKS = 20;
    private static final int STARE_CAP = 4;
    private static final int HELLO_WINDOW = 20;
    private static final double HELLO_DISTANCE = 8.0D;
    private static final double AIM_DISTANCE = 16.0D;
    private static final int AIM_BOW_TICKS = 10;
    private static final int WARY_TICKS = 100;
    private static final double FOLLOW_DISTANCE = 5.0D;
    private static final double MOVING_SPEED = 0.05D;
    private static final double STOPPED_LEADER_SPEED = 0.02D;
    private static final double FOLLOW_COS = 0.8D;
    private static final int FOLLOW_TICKS = 100;
    private static final double PUSH_SPEED = 0.03D;
    private static final int APPROACH_POINTS = 4;
    private static final int FRONT_POINTS = 3;
    private static final int STARE_FIRST_POINTS = 2;
    private static final int STARE_STEP_POINTS = 1;
    private static final int HELLO_POINTS = 4;
    private static final int INTERACT_POINTS = 6;
    private static final int PERSONAL_POINTS = 3;
    private static final int AIM_POINTS = 3;
    private static final int FOLLOW_POINTS = 2;
    private static final int PUSH_POINTS = 2;
    private static final int AWKWARD_TICKS = 260;
    private static final int GIVE_UP_TICKS = 400;
    private static final int MIN_OPENING_TICKS = 40;
    private static final int MAX_OPENING_TICKS = 100;
    private static final int MIN_FIRST_STARE_GLANCE = 30;
    private static final int MAX_FIRST_STARE_GLANCE = 60;
    private static final double FOOLING_DISTANCE = 8.0D;
    private static final long FOOLING_WINDOW = 60L;
    private static final int FOOLING_EVENTS = 5;
    private static final long EYE_ROLL_COOLDOWN = 600L;
    private static final long IRRITATED_TICKS = 200L;
    private static final double SIDE_EYE_DISTANCE = 6.0D;
    private static final long SIDE_EYE_CROUCH_TICKS = 30L;
    private static final int STARE_BLOCK_TICKS = 600;
    private static final int LISTEN_TICKS = 40;
    private static final double STEP_BACK_DISTANCE = 2.0D;

    private static final int MIN_NEW_GLANCE = 8;
    private static final int MAX_NEW_GLANCE = 20;
    private static final int NEW_GLANCE_EXPIRY = 60;
    private static final int MIN_ALLY_GLANCE = 8;
    private static final int MAX_ALLY_GLANCE = 16;
    private static final int MIN_OBSTACLE_GLANCE = 12;
    private static final int MAX_OBSTACLE_GLANCE = 20;
    private static final int MIN_SEE_OFF = 10;
    private static final int MAX_SEE_OFF = 20;
    private static final int SIGNAL_GLANCE_EXPIRY = 20;
    private static final double RUN_SPEED = 0.2D;
    private static final double AHEAD_DISTANCE = 8.0D;
    private static final double AHEAD_COS = 0.5D;
    private static final float SQUAD_RETURN_LOOK_CHANCE = 0.5F;
    private static final long MUTUAL_GAZE_TICKS = 200L;
    private static final int STARE_NOTICE_TICKS = 4;
    private static final int MIN_STARE_GLANCE = 8;
    private static final int MAX_STARE_GLANCE = 16;
    private static final int MIN_STARE_RECHECK = 60;
    private static final int MAX_STARE_RECHECK = 120;
    private static final int MIN_STARE_LONG = 120;
    private static final int MAX_STARE_LONG = 200;
    private static final int MIN_STARE_RETURN = 20;
    private static final int MAX_STARE_RETURN = 40;
    private static final int MIN_STARE_AVERT = 20;
    private static final int MAX_STARE_AVERT = 40;
    private static final int STARE_AVERT_EXPIRY = 80;
    private static final int STARE_AWKWARD_TICKS = 200;
    private static final long AWKWARD_COOLDOWN = 600L;
    private static final float STEP_AWAY_SPREAD = 40.0F;
    private static final double MIN_STEP_AWAY = 3.0D;
    private static final double MAX_STEP_AWAY = 6.0D;
    private static final float ROW_GLANCE_CHANCE = 1.0F / 160.0F;

    private final Hunter hunter;
    private final HunterGaze gaze;
    private final Map<LivingEntity, Creature> creatures = new HashMap<>();
    private final Map<EntityType<?>, Long> lastNewOfType = new HashMap<>();
    private @Nullable Creature partner;
    private @Nullable Vec3 stepBack;
    private long nextEyeRoll;
    private long irritatedUntil;

    CreatureAttention(Hunter hunter, HunterGaze gaze) {
        this.hunter = hunter;
        this.gaze = gaze;
    }

    void tick(long now, List<LivingEntity> hostiles, boolean fleeing) {
        boolean fighting = this.hunter.isFighting();
        HunterSquad squad = this.hunter.getSquad();
        for (Creature creature : this.creatures.values()) creature.observed = false;

        NearestVisibleLivingEntities visible = this.hunter.getBrain().getMemory(MemoryModuleType.NEAREST_VISIBLE_LIVING_ENTITIES).orElse(NearestVisibleLivingEntities.empty());
        for (LivingEntity entity : visible.findAll(entity -> isCandidate(entity, hostiles))) {
            double distance = entity.distanceTo(this.hunter);
            if (distance > SALIENCE_RANGE) continue;
            Creature creature = this.creatures.get(entity);
            if (creature == null) creature = remember(entity);
            observe(creature, distance, now, fighting, fleeing, squad);
        }
        for (Creature creature : this.creatures.values()) {
            if (!creature.observed) forgetSignals(creature, now, fighting);
        }
        this.creatures.values().removeIf(creature -> !creature.entity.isAlive() || creature.entity.isRemoved()
                || (!creature.observed && now - Math.max(creature.lastSeen, creature.lastHeard) > FORGET_TICKS));
        choosePartner();
    }

    private boolean isCandidate(LivingEntity entity, List<LivingEntity> hostiles) {
        if (entity == this.hunter || !entity.isAlive() || entity instanceof ArmorStand || hostiles.contains(entity)) return false;
        return !(entity instanceof Player player) || !player.isSpectator();
    }

    private Creature remember(LivingEntity entity) {
        if (this.creatures.size() >= MAX_CREATURES) {
            Creature oldest = null;
            for (Creature creature : this.creatures.values()) {
                if (oldest == null || creature.lastActive() < oldest.lastActive()) oldest = creature;
            }
            if (oldest != null) this.creatures.remove(oldest.entity);
        }
        Creature creature = new Creature(entity);
        this.creatures.put(entity, creature);
        return creature;
    }

    private void observe(Creature creature, double distance, long now, boolean fighting, boolean fleeing, @Nullable HunterSquad squad) {
        LivingEntity entity = creature.entity;
        boolean inView = distance < PERSONAL_ZONE || isInFieldOfView(entity);
        Vec3 position = entity.position();
        boolean continuous = creature.lastObserved == now - 1 && creature.lastPosition != null;
        Vec3 velocity = continuous ? position.subtract(creature.lastPosition) : Vec3.ZERO;
        double previousDistance = continuous ? creature.distance : distance;
        boolean member = squad != null && entity instanceof Hunter ally && squad.members().contains(ally);

        boolean seenBefore = creature.lastSeen != NEVER;
        if (inView) {
            if (!seenBefore || now - creature.lastSeen > FORGET_TICKS) onNewCreature(creature, now, fleeing && !member);
            creature.lastSeen = now;
        }

        boolean sharp = continuous && (velocity.subtract(creature.velocity).length() > SHARP_CHANGE
                || (velocity.y > JUMP_SPEED && creature.velocity.y <= RESTING_VERTICAL) || entity.fallDistance > FALL_DISTANCE);
        if (sharp) {
            if (now >= creature.sharpUntil) signal(creature);
            creature.sharpUntil = now + SHARP_TICKS;
        }

        int zone = distance < PERSONAL_ZONE ? 2 : distance < SOCIAL_ZONE ? 1 : 0;
        if (zone > creature.zone) signal(creature);
        if (entity instanceof Player player) {
            if (zone == 2 && creature.zone < 2) onPersonalZone(creature, player, now, fighting);
            if (zone == 0 && creature.zone > 0 && !fighting && (creature.engaged || creature.score >= ATTENTION_SCORE)) {
                this.gaze.queueGlance(GazeInterest.of(GazeKind.CREATURE, player), Mth.nextInt(this.hunter.getRandom(), MIN_SEE_OFF, MAX_SEE_OFF), SIGNAL_GLANCE_EXPIRY);
            }
        }
        creature.zone = zone;

        boolean looking = inView && isLookingAtMe(entity);
        if (looking) {
            creature.lookTicks++;
        } else {
            creature.lookTicks = 0;
        }
        if (creature.lookTicks == LOOK_SIGNAL_TICKS) signal(creature);
        if (entity instanceof Player player && !(entity instanceof Hunter) && !fighting) reactToStare(creature, player, now);

        if (inView && member && seenBefore) watchAlly(creature, (Hunter) entity, velocity, distance, now, squad);
        creature.squadMember = member;

        if (entity instanceof Player player && (distance <= PLAYER_RANGE || creature.score > 0.0F || now < creature.waryUntil)) {
            updateEngagement(creature, player, velocity, distance, previousDistance, now, fighting, inView);
        }

        creature.observed = true;
        creature.visible = inView;
        creature.lastObserved = now;
        creature.lastPosition = position;
        creature.velocity = velocity;
        creature.distance = distance;
    }

    private void forgetSignals(Creature creature, long now, boolean fighting) {
        creature.visible = false;
        creature.lookTicks = 0;
        creature.zone = 0;
        if (creature.entity instanceof Player) decay(creature, now, fighting);
    }

    private void onNewCreature(Creature creature, long now, boolean skipGlance) {
        EntityType<?> type = creature.entity.getType();
        float excess = NOVELTY_PEAK - 1.0F;
        Long lastOfType = this.lastNewOfType.get(type);
        if (lastOfType != null && now - lastOfType <= SAME_TYPE_TICKS) excess *= 0.5F;
        if (creature.lastHeard != NEVER && now - creature.lastHeard <= FORGET_TICKS) excess *= 0.5F;
        creature.noveltyPeak = 1.0F + excess;
        creature.noveltyStart = now;
        creature.habituation = 1.0F;
        creature.habituationTime = now;
        this.lastNewOfType.put(type, now);
        if (!skipGlance) {
            this.gaze.queueGlance(GazeInterest.of(GazeKind.CREATURE, creature.entity), Mth.nextInt(this.hunter.getRandom(), MIN_NEW_GLANCE, MAX_NEW_GLANCE), NEW_GLANCE_EXPIRY);
        }
    }

    private void watchAlly(Creature creature, Hunter ally, Vec3 velocity, double distance, long now, @Nullable HunterSquad squad) {
        RandomSource random = this.hunter.getRandom();
        if (!creature.squadMember) allyGlance(ally, random);

        boolean running = ally.isRetreating() || velocity.horizontalDistance() > RUN_SPEED;
        if (running && !creature.running) allyGlance(ally, random);
        creature.running = running;

        double speed = velocity.horizontalDistance();
        boolean moving = creature.moving ? speed > STOPPED_LEADER_SPEED : speed > MOVING_SPEED;
        Brain<Hunter> brain = this.hunter.getBrain();
        boolean inFormation = squad != null && ally == squad.leader() && squad.isOnGuard(now)
                && (brain.hasMemoryValue(ModMemoryTypes.SQUAD_POSITION.get()) || brain.hasMemoryValue(ModMemoryTypes.SQUAD_MARCH.get()));
        if (inFormation && creature.movingKnown && moving != creature.moving) allyGlance(ally, random);
        SquadMarch march = SquadMarch.of(this.hunter);
        if (march != null && march.isRowPartner(this.hunter, ally) && random.nextFloat() < ROW_GLANCE_CHANCE) allyGlance(ally, random);
        creature.moving = moving;
        creature.movingKnown = true;

        Vec3 forward = Vec3.directionFromRotation(0.0F, this.hunter.getYRot());
        Vec3 toAlly = ally.position().subtract(this.hunter.position());
        boolean ahead = distance < AHEAD_DISTANCE && toAlly.horizontalDistanceSqr() > 1.0E-4D && forward.dot(toAlly.normalize()) > AHEAD_COS;
        boolean obstacle = ahead && (ally.onClimbable() || (ally.getMoveControl() instanceof HunterMoveControl control && control.isLeapInProgress()));
        if (obstacle && !creature.obstacle) {
            this.gaze.queueGlance(GazeInterest.of(GazeKind.ALLY, ally), Mth.nextInt(random, MIN_OBSTACLE_GLANCE, MAX_OBSTACLE_GLANCE), SIGNAL_GLANCE_EXPIRY);
        }
        creature.obstacle = obstacle;

        boolean looksAtMe = ally.getGaze().lookedAt() == this.hunter;
        if (looksAtMe && !creature.allyLooking) {
            boolean mutual = this.gaze.lookedAt() == ally;
            if (mutual && now - creature.lastMutual < MUTUAL_GAZE_TICKS) {
                this.gaze.breakOffFrom(ally);
            } else if (random.nextFloat() < SQUAD_RETURN_LOOK_CHANCE) {
                this.gaze.nodWhenLookingAt(ally);
                allyGlance(ally, random);
            }
            if (mutual) creature.lastMutual = now;
        }
        creature.allyLooking = looksAtMe;
    }

    private void reactToStare(Creature creature, Player player, long now) {
        if (creature.lookTicks == 0) {
            creature.stareStage = 0;
            return;
        }
        if (creature == this.partner || isWary(player, now)) return;
        RandomSource random = this.hunter.getRandom();
        int ticks = creature.lookTicks;
        switch (creature.stareStage) {
            case 0 -> {
                if (ticks < STARE_NOTICE_TICKS) return;
                this.gaze.queueGlance(GazeInterest.of(GazeKind.CREATURE, player), Mth.nextInt(random, MIN_FIRST_STARE_GLANCE, MAX_FIRST_STARE_GLANCE), SIGNAL_GLANCE_EXPIRY);
                creature.stareNext = Mth.nextInt(random, MIN_STARE_RECHECK, MAX_STARE_RECHECK);
                creature.stareStage = 1;
            }
            case 1 -> {
                if (ticks < creature.stareNext) return;
                this.gaze.queueGlance(GazeInterest.of(GazeKind.CREATURE, player), Mth.nextInt(random, MIN_STARE_GLANCE, MAX_STARE_GLANCE), SIGNAL_GLANCE_EXPIRY);
                creature.stareNext = Mth.nextInt(random, MIN_STARE_LONG, MAX_STARE_LONG);
                creature.stareStage = 2;
            }
            case 2 -> {
                if (ticks < creature.stareNext) return;
                this.gaze.queueGlance(GazeInterest.of(GazeKind.CREATURE, player), Mth.nextInt(random, MIN_STARE_RETURN, MAX_STARE_RETURN), SIGNAL_GLANCE_EXPIRY);
                this.gaze.queueGlance(GazeInterest.at(GazeKind.LOOK_AROUND, this.gaze.avertPoint(player)).withKey(StareKey.AVERT), Mth.nextInt(random, MIN_STARE_AVERT, MAX_STARE_AVERT), STARE_AVERT_EXPIRY);
                creature.stareStage = 3;
            }
            case 3 -> {
                if (ticks < STARE_AWKWARD_TICKS || now < creature.awkwardUntil) return;
                creature.awkwardUntil = now + AWKWARD_COOLDOWN;
                creature.stareStage = 4;
                this.gaze.breakOffFrom(player);
                this.gaze.queueGlance(GazeInterest.at(GazeKind.LOOK_AROUND, this.gaze.avertPoint(player)).withKey(StareKey.AVERT), Mth.nextInt(random, MIN_STARE_RETURN, MAX_STARE_RETURN), STARE_AVERT_EXPIRY);
                this.gaze.turnShoulderTo(player);
                if (this.gaze.mind().isIdle() && !this.gaze.isWalking()) stepAwayFrom(player, random);
            }
            default -> {
            }
        }
    }

    private void stepAwayFrom(Player player, RandomSource random) {
        Brain<Hunter> brain = this.hunter.getBrain();
        if (brain.hasMemoryValue(MemoryModuleType.WALK_TARGET) || this.hunter.isAtLookoutSpot()) return;
        Vec3 away = horizontal(this.hunter.position().subtract(player.position()));
        if (away.lengthSqr() < 1.0E-4D) away = Vec3.directionFromRotation(0.0F, this.hunter.yBodyRot);
        float yaw = (float) (Mth.atan2(away.z, away.x) * Mth.RAD_TO_DEG) - 90.0F + Mth.nextFloat(random, -STEP_AWAY_SPREAD, STEP_AWAY_SPREAD);
        Vec3 target = this.hunter.position().add(Vec3.directionFromRotation(0.0F, yaw).scale(Mth.nextDouble(random, MIN_STEP_AWAY, MAX_STEP_AWAY)));
        brain.setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(BlockPos.containing(target), Hunter.WALK_SPEED, 1));
    }

    private enum StareKey {
        AVERT
    }

    private void allyGlance(Hunter ally, RandomSource random) {
        this.gaze.queueGlance(GazeInterest.of(GazeKind.ALLY, ally), Mth.nextInt(random, MIN_ALLY_GLANCE, MAX_ALLY_GLANCE), SIGNAL_GLANCE_EXPIRY);
    }

    private void updateEngagement(Creature creature, Player player, Vec3 velocity, double distance, double previousDistance, long now, boolean fighting, boolean inView) {
        decay(creature, now, fighting);
        double speed = velocity.horizontalDistance();

        if (previousDistance - distance > FAST_APPROACH) creature.lastFastClose = now;
        if (distance > APPROACH_RESET_DISTANCE) creature.approachAwarded = false;
        if (!creature.approachAwarded && distance < APPROACH_DISTANCE && speed < STOPPED_SPEED && now - creature.lastFastClose <= APPROACH_MEMORY) {
            creature.approachAwarded = true;
            award(creature, APPROACH_POINTS, now);
            if (Helper.isHunter(player) && now >= creature.waryUntil) this.gaze.nod(now);
        }

        boolean front = inView && distance < FRONT_DISTANCE && speed < STOPPED_SPEED && Math.abs(Mth.wrapDegrees(yawTo(player.position()) - this.hunter.yBodyRot)) <= FRONT_ANGLE;
        if (front) {
            creature.frontTicks++;
        } else {
            creature.frontTicks = 0;
            creature.frontAwarded = false;
        }
        if (front && !creature.frontAwarded && creature.frontTicks >= FRONT_TICKS) {
            creature.frontAwarded = true;
            award(creature, FRONT_POINTS, now);
        }

        boolean staring = inView && distance <= STARE_DISTANCE && isLookingAtMe(player);
        if (staring) {
            creature.stareTicks++;
        } else {
            creature.stareTicks = 0;
            creature.stareGain = 0;
        }
        if (staring && now >= creature.stareBlockedUntil) {
            if (creature.stareTicks == STARE_FIRST_TICKS) {
                addStare(creature, STARE_FIRST_POINTS);
            } else if (creature.stareTicks > STARE_FIRST_TICKS && (creature.stareTicks - STARE_FIRST_TICKS) % STARE_STEP_TICKS == 0) {
                addStare(creature, STARE_STEP_POINTS);
            }
        }

        boolean crouching = player.isShiftKeyDown();
        if (crouching && !creature.wasCrouching) {
            creature.previousCrouch = creature.lastCrouch;
            creature.lastCrouch = now;
        }
        creature.wasCrouching = crouching;

        boolean jumped = creature.wasGrounded && !player.onGround() && velocity.y > 0.0D;
        creature.wasGrounded = player.onGround();
        boolean swung = player.swinging && !creature.wasSwinging;
        creature.wasSwinging = player.swinging;
        if ((jumped || swung) && inView && distance <= FOOLING_DISTANCE && !fighting) fooling(creature, now);
        boolean hello = creature.previousCrouch != NEVER && creature.lastCrouch - creature.previousCrouch <= HELLO_WINDOW && now - creature.lastCrouch <= HELLO_WINDOW;
        if (inView && distance <= HELLO_DISTANCE && hello) {
            creature.previousCrouch = NEVER;
            award(creature, HELLO_POINTS, now);
            if (now >= creature.waryUntil) this.gaze.nod(now);
        }

        boolean aiming = inView && distance <= AIM_DISTANCE && isAiming(player) && isLookingAtMe(player);
        if (aiming) {
            if (!creature.aiming) award(creature, AIM_POINTS, now);
            creature.waryUntil = now + WARY_TICKS;
            this.gaze.onAimedAt(player, now);
        }
        creature.aiming = aiming;

        Vec3 own = this.hunter.getDeltaMovement();
        boolean following = distance < FOLLOW_DISTANCE && speed > MOVING_SPEED && own.horizontalDistance() > MOVING_SPEED
                && horizontal(velocity).dot(horizontal(own)) > FOLLOW_COS;
        if (following) {
            creature.followTicks++;
        } else {
            creature.followTicks = 0;
            creature.followAwarded = false;
        }
        if (following && !creature.followAwarded && creature.followTicks >= FOLLOW_TICKS) {
            creature.followAwarded = true;
            award(creature, FOLLOW_POINTS, now);
        }

        updateState(creature, player, now, fighting);
    }

    private void decay(Creature creature, long now, boolean fighting) {
        if (now < creature.nextDecay) return;
        creature.nextDecay = now + DECAY_INTERVAL;
        creature.score = Math.max(0.0F, creature.score - 1.0F);
        if (creature.engaged && (creature.score < RELEASE_SCORE || fighting)) endEngagement(creature);
    }

    private void updateState(Creature creature, Player player, long now, boolean fighting) {
        boolean wary = now < creature.waryUntil;
        if (creature.engaged && (creature.score < RELEASE_SCORE || fighting || wary)) {
            endEngagement(creature);
        } else if (!creature.engaged && creature.score >= ENGAGE_SCORE && !fighting && !wary) {
            creature.engaged = true;
            creature.engagedSince = now;
            creature.lastSignal = now;
            creature.openingTicks = Mth.nextInt(this.hunter.getRandom(), MIN_OPENING_TICKS, MAX_OPENING_TICKS);
        }
        if (!creature.engaged) return;
        long quiet = now - Math.max(creature.engagedSince, creature.lastSignal);
        if (quiet > GIVE_UP_TICKS) {
            endEngagement(creature);
            creature.score = 0.0F;
            creature.stareBlockedUntil = now + STARE_BLOCK_TICKS;
            if (creature.zone == 2) {
                Vec3 away = this.hunter.position().subtract(player.position());
                if (away.horizontalDistanceSqr() > 1.0E-4D) this.stepBack = player.position().add(horizontal(away).scale(STEP_BACK_DISTANCE));
            }
            this.gaze.turnAwayFrom(player.position());
        }
    }

    private void endEngagement(Creature creature) {
        creature.engaged = false;
        if (this.partner == creature) this.partner = null;
    }

    private void addStare(Creature creature, int points) {
        int gain = Math.min(points, STARE_CAP - creature.stareGain);
        if (gain <= 0) return;
        creature.stareGain += gain;
        creature.score = Math.min(MAX_SCORE, creature.score + gain);
    }

    private void award(Creature creature, int points, long now) {
        creature.score = Math.min(MAX_SCORE, creature.score + points);
        creature.lastSignal = now;
        signal(creature);
    }

    private static void signal(Creature creature) {
        creature.habituation = 1.0F;
        creature.habituationTime = creature.lastObserved;
    }

    private void onPersonalZone(Creature creature, Player player, long now, boolean fighting) {
        if (fighting) {
            this.gaze.queueGlance(GazeInterest.of(GazeKind.CREATURE, player), Mth.nextInt(this.hunter.getRandom(), MIN_ALLY_GLANCE, MAX_ALLY_GLANCE), SIGNAL_GLANCE_EXPIRY);
        } else {
            award(creature, PERSONAL_POINTS, now);
        }
    }

    void onInteract(Player player, long now) {
        Creature creature = this.creatures.get(player);
        if (creature == null) creature = remember(player);
        award(creature, INTERACT_POINTS, now);
        updateState(creature, player, now, this.hunter.isFighting());
    }

    void onPushed(Player player, long now) {
        Creature creature = this.creatures.get(player);
        if (creature == null || now - creature.lastObserved > 1) return;
        Vec3 toHunter = this.hunter.position().subtract(player.position());
        if (toHunter.horizontalDistanceSqr() < 1.0E-4D || creature.velocity.multiply(1.0D, 0.0D, 1.0D).dot(horizontal(toHunter)) < PUSH_SPEED) return;
        if (now - creature.lastPush < DECAY_INTERVAL) return;
        creature.lastPush = now;
        if (this.hunter.isFighting()) {
            this.gaze.queueGlance(GazeInterest.of(GazeKind.CREATURE, player), Mth.nextInt(this.hunter.getRandom(), MIN_ALLY_GLANCE, MAX_ALLY_GLANCE), SIGNAL_GLANCE_EXPIRY);
        } else {
            award(creature, PUSH_POINTS, now);
        }
    }

    void onHeard(LivingEntity entity, long now) {
        Creature creature = this.creatures.get(entity);
        if (creature == null) {
            if (entity == this.hunter || entity instanceof ArmorStand) return;
            creature = remember(entity);
        }
        creature.lastHeard = now;
    }

    void onFixation(Entity entity, long now) {
        if (!(entity instanceof LivingEntity living)) return;
        Creature creature = this.creatures.get(living);
        if (creature == null) return;
        float factor = creature.squadMember ? SQUAD_HABITUATION_FACTOR : HABITUATION_FACTOR;
        float min = creature.squadMember ? MIN_SQUAD_HABITUATION : MIN_HABITUATION;
        creature.habituation = Math.max(min, habituation(creature, now) * factor);
        creature.habituationTime = now;
    }

    float habituationOf(Entity entity, long now) {
        Creature creature = entity instanceof LivingEntity living ? this.creatures.get(living) : null;
        return creature == null ? 1.0F : habituation(creature, now);
    }

    private void choosePartner() {
        Creature best = null;
        for (Creature creature : this.creatures.values()) {
            if (!creature.engaged || !(creature.entity instanceof Player) || creature.distance > PLAYER_RANGE) continue;
            if (best == null || creature.score > best.score) best = creature;
        }
        this.partner = best;
    }

    void addSalience(List<GazeInterest> list, long now) {
        for (Creature creature : this.creatures.values()) {
            if (!creature.visible || creature.distance > SALIENCE_RANGE) continue;
            if (list.stream().anyMatch(interest -> interest.entity() == creature.entity)) continue;
            list.add(GazeInterest.of(GazeKind.CREATURE, creature.entity).withWeight(salience(creature, now)));
        }
    }

    private double salience(Creature creature, long now) {
        float habituation = habituation(creature, now);
        double value = base(creature) * novelty(creature, now) * habituation;
        if (now < creature.sharpUntil) value += SHARP_BONUS;
        double zone = creature.zone == 2 ? PERSONAL_BONUS : creature.zone == 1 ? SOCIAL_BONUS : 0.0D;
        value += creature.squadMember ? zone * habituation : zone;
        if (creature.lookTicks >= LOOK_SIGNAL_TICKS) value += LOOKING_BONUS;
        if (creature.entity instanceof Player && creature.score >= ATTENTION_SCORE) value *= ATTENTION_FACTOR;
        return value;
    }

    private double base(Creature creature) {
        LivingEntity entity = creature.entity;
        if (entity instanceof Player) return PLAYER_BASE;
        if (entity instanceof Hunter) return creature.squadMember ? ALLY_BASE : STRANGER_BASE;
        if (entity instanceof AbstractVillager) return ALLY_BASE;
        return entity instanceof Animal ? ANIMAL_BASE : ALLY_BASE;
    }

    private static float novelty(Creature creature, long now) {
        long age = now - creature.noveltyStart;
        if (age >= NOVELTY_TICKS || age < 0) return 1.0F;
        return 1.0F + (creature.noveltyPeak - 1.0F) * (1.0F - age / (float) NOVELTY_TICKS);
    }

    private static float habituation(Creature creature, long now) {
        return Math.min(1.0F, creature.habituation + HABITUATION_RECOVERY * Math.max(0L, now - creature.habituationTime));
    }

    private boolean isInFieldOfView(Entity entity) {
        return Math.abs(Mth.wrapDegrees(yawTo(entity.position()) - this.hunter.getYHeadRot())) <= FIELD_OF_VIEW;
    }

    private boolean isLookingAtMe(Entity entity) {
        if (entity instanceof Player player) {
            Vec3 toMe = this.hunter.getEyePosition().subtract(player.getEyePosition());
            double length = toMe.length();
            return length > 1.0E-4D && player.getViewVector(1.0F).dot(toMe) / length >= LOOK_COS;
        }
        return entity instanceof Hunter other && other.getGaze().lookedAt() == this.hunter;
    }

    private static boolean isAiming(Player player) {
        if (player.isUsingItem() && player.getUseItem().getItem() instanceof BowItem && player.getTicksUsingItem() >= AIM_BOW_TICKS) return true;
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack stack = player.getItemInHand(hand);
            if (stack.getItem() instanceof CrossbowItem && CrossbowItem.isCharged(stack)) return true;
        }
        return false;
    }

    private float yawTo(Vec3 point) {
        return (float) (Mth.atan2(point.z - this.hunter.getZ(), point.x - this.hunter.getX()) * Mth.RAD_TO_DEG) - 90.0F;
    }

    private static Vec3 horizontal(Vec3 vector) {
        Vec3 flat = new Vec3(vector.x, 0.0D, vector.z);
        return flat.lengthSqr() < 1.0E-8D ? Vec3.ZERO : flat.normalize();
    }

    public @Nullable Player partner() {
        return this.partner != null && this.partner.entity instanceof Player player ? player : null;
    }

    public boolean isAwkward(long now) {
        Creature creature = this.partner;
        return creature != null && now - Math.max(creature.engagedSince, creature.lastSignal) > AWKWARD_TICKS;
    }

    private void fooling(Creature creature, long now) {
        if (now - creature.foolingStart > FOOLING_WINDOW) {
            creature.foolingStart = now;
            creature.foolingCount = 0;
        }
        creature.foolingCount++;
        if (creature.foolingCount < FOOLING_EVENTS || now < this.nextEyeRoll) return;
        creature.foolingCount = 0;
        this.nextEyeRoll = now + EYE_ROLL_COOLDOWN;
        this.irritatedUntil = now + IRRITATED_TICKS;
        this.hunter.playExpression(HunterExpressions.EYE_ROLL);
    }

    public void irritate(long now) {
        this.irritatedUntil = Math.max(this.irritatedUntil, now + IRRITATED_TICKS);
    }

    public boolean isIrritated(long now) {
        return now < this.irritatedUntil;
    }

    public boolean isSideEyeing(long now) {
        for (Creature creature : this.creatures.values()) {
            if (creature == this.partner || creature.squadMember || !creature.visible || creature.distance > SIDE_EYE_DISTANCE) continue;
            if (creature.entity instanceof Player player && !Helper.isHunter(player) && player.isShiftKeyDown() && now - creature.lastCrouch >= SIDE_EYE_CROUCH_TICKS) return true;
        }
        return false;
    }

    public int openingLeft(long now) {
        Creature creature = this.partner;
        return creature == null ? 0 : (int) Math.max(0L, creature.engagedSince + creature.openingTicks - now);
    }

    public boolean wantsToListen(long now) {
        Creature creature = this.partner;
        return creature != null && creature.frontTicks > 0 && now - creature.engagedSince >= LISTEN_TICKS;
    }

    public @Nullable Vec3 takeStepBack() {
        Vec3 point = this.stepBack;
        this.stepBack = null;
        return point;
    }

    public boolean isAttention(@Nullable Entity entity) {
        Creature creature = entity instanceof LivingEntity living ? this.creatures.get(living) : null;
        return creature != null && entity instanceof Player && creature.score >= ATTENTION_SCORE;
    }

    public boolean isWary(@Nullable Entity entity, long now) {
        Creature creature = entity instanceof LivingEntity living ? this.creatures.get(living) : null;
        return creature != null && now < creature.waryUntil;
    }

    List<Player> waryPlayers(long now) {
        List<Player> list = new ArrayList<>();
        for (Creature creature : this.creatures.values()) {
            if (creature.entity instanceof Player player && now < creature.waryUntil && player.isAlive()) list.add(player);
        }
        return list;
    }

    public List<Mark> marks(long now) {
        List<Mark> list = new ArrayList<>();
        for (Creature creature : this.creatures.values()) {
            if (!creature.observed) continue;
            String text = String.format(Locale.ROOT, "S %.1f", creature.visible ? salience(creature, now) : 0.0D);
            if (creature.entity instanceof Player) text += String.format(Locale.ROOT, " | E %.0f %s", creature.score, state(creature, now));
            list.add(new Mark(creature.entity.getEyePosition().add(0.0D, 0.6D, 0.0D), text));
        }
        return list;
    }

    private String state(Creature creature, long now) {
        if (now < creature.waryUntil) return "wary";
        if (creature.engaged) return now - Math.max(creature.engagedSince, creature.lastSignal) > AWKWARD_TICKS ? "awkward" : "engaged";
        if (creature.score >= ATTENTION_SCORE) return "attention";
        return now < creature.stareBlockedUntil ? "bored" : "-";
    }

    public record Mark(Vec3 position, String text) {
    }

    private static final class Creature {

        private final LivingEntity entity;
        private long lastSeen = NEVER;
        private long lastHeard = NEVER;
        private long lastObserved = NEVER;
        private boolean observed;
        private boolean visible;
        private @Nullable Vec3 lastPosition;
        private Vec3 velocity = Vec3.ZERO;
        private double distance;
        private float habituation = 1.0F;
        private long habituationTime;
        private long noveltyStart = NEVER;
        private float noveltyPeak = 1.0F;
        private long sharpUntil = NEVER;
        private int zone;
        private int lookTicks;
        private boolean squadMember;
        private boolean running;
        private boolean moving;
        private boolean movingKnown;
        private boolean obstacle;
        private boolean allyLooking;
        private long lastMutual = NEVER;
        private int stareStage;
        private int stareNext;
        private long awkwardUntil = NEVER;
        private float score;
        private long nextDecay;
        private boolean engaged;
        private long engagedSince = NEVER;
        private int openingTicks;
        private long lastSignal = NEVER;
        private long waryUntil = NEVER;
        private boolean aiming;
        private long lastFastClose = NEVER;
        private boolean approachAwarded;
        private int frontTicks;
        private boolean frontAwarded;
        private int stareTicks;
        private int stareGain;
        private long stareBlockedUntil = NEVER;
        private boolean wasCrouching;
        private boolean wasGrounded = true;
        private boolean wasSwinging;
        private long foolingStart = NEVER;
        private int foolingCount;
        private long lastCrouch = NEVER;
        private long previousCrouch = NEVER;
        private int followTicks;
        private boolean followAwarded;
        private long lastPush = NEVER;

        private Creature(LivingEntity entity) {
            this.entity = entity;
        }

        private long lastActive() {
            return Math.max(this.lastSeen, this.lastHeard);
        }
    }
}
