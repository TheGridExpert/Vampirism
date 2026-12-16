package de.teamlapen.vampirism.common.world.entity.hunter;

import de.teamlapen.vampirism.common.core.ModAttachments;
import de.teamlapen.vampirism.common.core.ModDataComponents;
import net.minecraft.world.item.ItemStackTemplate;
import de.teamlapen.vampirism.common.world.items.crossbow.TechCrossbowItem;
import de.teamlapen.faction.api.factions.IFaction;
import de.teamlapen.faction.api.factions.village.VillageBanner;
import de.teamlapen.faction.api.world.ICaptureAttributes;
import de.teamlapen.faction.api.world.entities.ICaptureStrengthProvider;
import de.teamlapen.faction.api.world.entities.IVillageCaptureEntity;
import de.teamlapen.faction.common.core.FactionDataComponents;
import de.teamlapen.faction.common.world.effects.FactionBadOmenMobEffect;
import de.teamlapen.vampirism.REFERENCE;
import de.teamlapen.vampirism.api.VampirismFactions;
import de.teamlapen.vampirism.api.world.entity.hunter.IHunterMob;
import de.teamlapen.vampirism.api.world.entity.hunter.IHunterVariant;
import de.teamlapen.vampirism.common.advancements.critereon.VampireActionCriterionTrigger;
import de.teamlapen.vampirism.common.core.ModActivities;
import de.teamlapen.vampirism.common.core.ModAdvancements;
import de.teamlapen.vampirism.common.core.ModEffects;
import de.teamlapen.vampirism.common.util.Helper;
import de.teamlapen.vampirism.common.core.ModAttributes;
import de.teamlapen.vampirism.common.core.ModDebugSubscriptions;
import de.teamlapen.vampirism.common.core.ModFactions;
import de.teamlapen.vampirism.common.tags.ModStructureTags;
import de.teamlapen.vampirism.common.world.entity.hunter.village.HunterDeparture;
import de.teamlapen.vampirism.common.world.entity.hunter.village.HunterVillageCapture;
import de.teamlapen.vampirism.common.core.ModEntities;
import de.teamlapen.vampirism.common.core.ModHunterVariants;
import de.teamlapen.vampirism.common.core.ModItems;
import de.teamlapen.vampirism.common.core.ModMemoryTypes;
import de.teamlapen.vampirism.common.world.entity.ai.navigation.HunterNodeEvaluator;
import de.teamlapen.vampirism.common.world.entity.ai.navigation.HunterPathFinder;
import de.teamlapen.vampirism.common.world.entity.ai.navigation.HunterPathNavigation;
import de.teamlapen.vampirism.common.world.entity.hunter.brain.HostilePlayers;
import de.teamlapen.vampirism.common.world.entity.hunter.brain.HunterAi;
import de.teamlapen.vampirism.common.world.entity.hunter.brain.HunterBodyControl;
import de.teamlapen.vampirism.common.world.entity.hunter.brain.HunterJumpControl;
import de.teamlapen.vampirism.common.world.entity.hunter.brain.HunterLookControl;
import de.teamlapen.vampirism.common.world.entity.hunter.brain.HunterMoveControl;
import de.teamlapen.vampirism.common.world.entity.hunter.brain.HunterThreats;
import de.teamlapen.vampirism.common.world.entity.hunter.crucifix.HunterCrucifix;
import de.teamlapen.vampirism.common.world.entity.hunter.descent.HunterDescent;
import de.teamlapen.vampirism.common.world.entity.hunter.expression.HunterExpression;
import de.teamlapen.vampirism.common.world.entity.hunter.expression.HunterExpressionTracks;
import de.teamlapen.vampirism.common.world.entity.hunter.expression.HunterExpressions;
import de.teamlapen.vampirism.common.world.entity.hunter.hazard.HunterHazards;
import de.teamlapen.vampirism.common.world.entity.hunter.sidearm.HunterSidearm;
import de.teamlapen.vampirism.common.world.entity.hunter.lantern.HunterLantern;
import de.teamlapen.vampirism.common.world.entity.hunter.gaze.GazeInterest;
import de.teamlapen.vampirism.common.world.entity.hunter.gaze.GazeKind;
import de.teamlapen.vampirism.common.world.entity.hunter.gaze.HunterEyes;
import de.teamlapen.vampirism.common.world.entity.hunter.gaze.HunterGaze;
import de.teamlapen.vampirism.common.world.entity.hunter.hearing.HunterHearing;
import de.teamlapen.vampirism.common.world.entity.hunter.routine.BrewingStations;
import de.teamlapen.vampirism.common.world.items.CrucifixItem;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.HunterGroupData;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.HunterSquad;
import de.teamlapen.vampirism.common.world.entity.hunter.trace.HunterTrace;
import de.teamlapen.vampirism.common.world.entity.hunter.trace.TraceHistory;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.HunterSquadDebugInfo;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.PatrolArea;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.PatrolZone;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.Holder;
import net.minecraft.core.NonNullList;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.util.Unit;
import net.minecraft.util.profiling.Profiler;
import net.minecraft.util.debug.DebugValueSource;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.Difficulty;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.BodyRotationControl;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.CrossbowAttackMob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.schedule.Activity;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.gameevent.DynamicGameEventListener;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.common.NeoForgeMod;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;
import org.joml.Vector3fc;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiConsumer;

//TODO: Review despawn rules when new advanced hunters and new camps are added
//TODO: Add an interaction for curing players from sanguinare
//TODO: Add an option for making hunters into minions via a dialogue
//TODO: Add player leveling
@SuppressWarnings("deprecation")
public class Hunter extends PathfinderMob implements CrossbowAttackMob, IVillageCaptureEntity, ICaptureStrengthProvider, IHunterMob {

    private static final EntityDataAccessor<String> DATA_CLASS_TYPE_ID = SynchedEntityData.defineId(Hunter.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Holder<IHunterVariant>> DATA_VARIANT_ID = SynchedEntityData.defineId(Hunter.class, ModEntities.HUNTER_VARIANT.get());
    private static final EntityDataAccessor<Integer> DATA_FACTION_LEVEL_ID = SynchedEntityData.defineId(Hunter.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> DATA_IS_CHARGING_CROSSBOW = SynchedEntityData.defineId(Hunter.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Holder<Item>> DATA_QUARREL_TYPE_ID = SynchedEntityData.defineId(Hunter.class, ModEntities.ITEM_HOLDER.get());
    private static final EntityDataAccessor<ItemStack> DATA_BANNER = SynchedEntityData.defineId(Hunter.class, EntityDataSerializers.ITEM_STACK);
    private static final EntityDataAccessor<Float> DATA_SWIM_PITCH = SynchedEntityData.defineId(Hunter.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Boolean> DATA_SURFACE_SWIMMING = SynchedEntityData.defineId(Hunter.class, EntityDataSerializers.BOOLEAN);
    public static final EntityDataAccessor<Integer> DATA_GAZE_ENTITY = SynchedEntityData.defineId(Hunter.class, EntityDataSerializers.INT);
    public static final EntityDataAccessor<Byte> DATA_GAZE_ANCHOR = SynchedEntityData.defineId(Hunter.class, EntityDataSerializers.BYTE);
    public static final EntityDataAccessor<Vector3fc> DATA_GAZE_POINT = SynchedEntityData.defineId(Hunter.class, EntityDataSerializers.VECTOR3);
    public static final EntityDataAccessor<Byte> DATA_GAZE_SACCADE = SynchedEntityData.defineId(Hunter.class, EntityDataSerializers.BYTE);
    public static final EntityDataAccessor<Byte> DATA_GAZE_FLAGS = SynchedEntityData.defineId(Hunter.class, EntityDataSerializers.BYTE);
    public static final EntityDataAccessor<Byte> DATA_GAZE_VIGILANCE = SynchedEntityData.defineId(Hunter.class, EntityDataSerializers.BYTE);
    public static final EntityDataAccessor<Byte> DATA_GAZE_TWIST = SynchedEntityData.defineId(Hunter.class, EntityDataSerializers.BYTE);
    public static final EntityDataAccessor<Byte> DATA_GAZE_MIND = SynchedEntityData.defineId(Hunter.class, EntityDataSerializers.BYTE);
    public static final EntityDataAccessor<String> DATA_EXPRESSION = SynchedEntityData.defineId(Hunter.class, EntityDataSerializers.STRING);
    public static final EntityDataAccessor<String> DATA_EXPRESSION_REACTION = SynchedEntityData.defineId(Hunter.class, EntityDataSerializers.STRING);
    public static final EntityDataAccessor<Byte> DATA_CROSSBOW_SHOTS = SynchedEntityData.defineId(Hunter.class, EntityDataSerializers.BYTE);

    public static final HunterClassType DEFAULT_CLASS_TYPE = HunterClassType.MELEE;
    public static final Holder<IHunterVariant> DEFAULT_VARIANT = ModHunterVariants.HUNTER_5_SLIM;
    public static final int DEFAULT_FACTION_LEVEL = 1;
    public static final boolean DEFAULT_IS_CHARGING_CROSSBOW = false;
    public static final Holder<Item> DEFAULT_QUARREL_TYPE = ModItems.QUARREL_NORMAL;

    public static final String TAG_CLASS_TYPE = "HunterClassType";
    public static final String TAG_VARIANT = "Variant";
    public static final String TAG_FACTION_LEVEL = "FactionLevel";
    public static final String TAG_SHEATHED_WEAPONS = "SheathedWeapons";
    public static final String TAG_QUARREL_TYPE = "QuarrelType";
    public static final String TAG_SQUAD_ID = "SquadId";
    public static final String TAG_POST_RADIUS = "PostRadius";
    public static final String TAG_BANNER = "Banner";
    public static final String TAG_OMINOUS_BANNER = "OminousBanner";
    public static final String TAG_BANNER_COOLDOWN = "BannerCooldownUntil";
    public static final String TAG_FISHING_INTEREST = "FishingInterest";
    public static final String TAG_JUMP_CAUTION = "JumpCaution";
    public static final String TAG_POTIONS = "Potions";
    public static final String TAG_BREW_PROGRESS = "BrewProgress";
    public static final String TAG_SIDEARM_DRAWN = "SidearmDrawn";
    public static final String TAG_DEPART_AT = "DepartAt";
    public static final String TAG_DEPARTURE_EXIT = "DepartureExit";
    public static final String TAG_HOSTILE_PLAYERS = "HostilePlayers";

    public static final int MIN_LEVEL = 1;
    public static final int MAX_LEVEL = REFERENCE.HIGHEST_HUNTER_LEVEL;
    public static final int MAX_LORD_LEVEL = REFERENCE.HIGHEST_HUNTER_LORD;
    private static final int MAX_TOTAL_LEVEL = MAX_LEVEL + MAX_LORD_LEVEL;
    public static final int BASE_SQUAD_SIZE = 5;
    private static final int VETERAN_LEVEL = 12;
    private static final int MIN_EXPERIENCE = 6;
    private static final int MAX_EXPERIENCE = 9;
    private static final int OUTPOST_GROUP_SIZE = 3;
    private static final float TOKEN_GROWTH = 1.1F;
    private static final float TOKEN_SPREAD = 0.25F;
    private static final float LORD_TOKEN_PEAK = 1.3F;
    public static final float ARROW_VELOCITY = 2.0F;

    public static final float WALK_SPEED = 1.0F;
    public static final float RUN_SPEED = 2.0F;
    private static final double PLAYER_SPRINT_FACTOR = 1.3D;
    private static final double GROUND_DRAG = 1.0D - 0.6D * 0.91D;

    private static final int REACH_CHECK_TTL = 40;
    private static final int PRESSING_REACH_CHECK_TTL = 10;
    public static final int REACH_RANGE = 2;
    private static final int MAX_REACH_CHECKS = 16;
    private static final int WEAPON_READY_TICKS = 100;
    private static final int SIDEARM_HOLD_TICKS = 20;
    private static final int SWAP_TICKS = 20;
    private static final int SWAP_JITTER = 4;
    private static final int RESUME_TICKS = 6;
    private static final double BACKWARD_WALK_MIN_STEP = 0.01D;
    private static final double BACKWARD_WALK_COS = 0.5D;
    private static final double FORWARD_WALK_COS = 0.2D;
    private static final int AIMING_MEMORY_TICKS = 1;
    private static final int FACING_MEMORY_TICKS = 10;
    private static final double DETAIL_DISTANCE = 48.0D;
    private static final int DETAIL_CHECK_INTERVAL = 20;
    private static final int REDUCED_BRAIN_INTERVAL = 4;
    private static final int PREVIEW_REACTION_INTERVAL = 60;
    private static final int STANDOFF_CAPTURE_TICKS = 20;
    private static final int STANDOFF_PAUSE_TICKS = 2;
    private static final int RECENT_HURT_TICKS = 100;
    private static final int FIELD_MIN_HOSTILES = 3;

    private static final float AIM_FOCUS_PER_SHOT = 0.1F;
    private static final int MAX_AIM_FOCUS_SHOTS = 4;

    private static final int CAMP_POST_RADIUS = 48;
    private static final int CAMPFIRE_SEARCH_RADIUS = 10;
    private static final int CAMPFIRE_SEARCH_HEIGHT = 4;
    private static final int OUTPOST_POST_RADIUS = 48;
    private static final int RELAXED_MAX_FALL_DISTANCE = 1;
    private static final int RETREAT_MAX_FALL_DISTANCE = 3;
    private static final double LOOKOUT_HOLD_DISTANCE_SQR = 1.5D * 1.5D;
    private static final double ENGAGE_MARGIN = 4.0D;
    private static final float POST_PATH_LENGTH_FACTOR = 2.0F;
    private static final float DEFAULT_PATH_LENGTH = 48.0F;

    private static final double BANNER_PICKUP_REACH = 1.0D;
    public static final int OFFHAND_SLOT = 1;
    public static final int CRUCIFIX_SLOT = 2;
    public static final int LANTERN_SLOT = 3;
    public static final int SIDEARM_SLOT = 4;

    private static final float BASE_CAPTURE_STRENGTH = 0.95F;
    private static final float CAPTURE_STRENGTH_PER_LEVEL = 0.075F;
    private static final float LORD_CAPTURE_STRENGTH = 2.95F;
    private static final float CAPTURE_STRENGTH_PER_LORD_LEVEL = 0.09F;
    private static final float ALCHEMIST_CAPTURE_FACTOR = 0.8F;

    public static final int MAX_POTIONS = 12;
    private static final int FIELD_BREW_TICKS = 800;
    private static final int STATION_BREW_TICKS = 300;

    private static final double PADDLE_SPEED_SQR = 0.03D * 0.03D;
    private static final int PADDLE_GRACE_TICKS = 20;
    private static final int SWIM_POSE_GRACE_TICKS = 10;
    private static final float SWIM_PITCH_SMOOTHING = 0.25F;
    private static final float MAX_SWIM_PITCH = 80.0F;
    private static final double MIN_SWIM_PITCH_RUN = 0.3D;
    private static final float SWIM_STROKE_BOOST = 2.0F;
    private static final EntityDimensions DIVING_DIMENSIONS = EntityDimensions.scalable(0.6F, 0.6F).withEyeHeight(0.4F);
    private static final EntityDimensions CROUCHING_DIMENSIONS = EntityDimensions.scalable(0.6F, 1.5F).withEyeHeight(1.27F);
    private static final float MIN_JUMP_CAUTION = 0.7F;
    private static final float JUMP_CAUTION_RANGE = 0.6F;
    private static final float NOVICE_JUMP_CAUTION = 1.1F;
    private static final float VETERAN_JUMP_CAUTION_DROP = 0.3F;
    private static final double PLAYER_SWIM_INPUT = 0.98D;
    private static final float SPRINT_SWIM_SLOWDOWN = 0.9F;
    private static final int AIR_PER_BLOCK = 4;
    private static final int AIR_MARGIN = 20;
    private static final int MAX_BREATH_SEARCH = 32;
    private static final int CEILING_DEPTH_PENALTY = 8;

    private final NonNullList<ItemStack> sheathedWeapons = NonNullList.withSize(5, ItemStack.EMPTY);
    private boolean ominousBanner;
    private long bannerCooldownUntil;
    private boolean offhandAttackNext;
    private boolean allowingDrops;
    private final Map<Integer, ReachCheck> reachChecks = new HashMap<>();
    private int postRadius;
    private boolean needsPostCheck;
    private boolean needsLegacySetup;
    private int focusTargetId = -1;
    private int focusShots;
    private @Nullable Vec3 shotPlan;
    private long shotPlanTime;
    private @Nullable HunterSquad squad;
    private @Nullable UUID squadId;
    private float fishingInterest;
    private float jumpCaution;
    private final HunterCrouch crouch = new HunterCrouch();
    private final HunterGaze gaze = new HunterGaze(this);
    private final HunterHearing hearing = new HunterHearing(this);
    private final HunterEyes eyes = new HunterEyes(this);
    private final HunterCrossbowPose crossbowPose = new HunterCrossbowPose(this);
    private final HunterExpressionTracks expressions = new HunterExpressionTracks(this);
    private int expressionReactions;
    private @Nullable LivingEntity pendingAnger;
    private long pendingAngerAt;
    private @Nullable Player standoff;
    private @Nullable ItemStack visibleHat;
    private @Nullable ItemStack fixedHat;
    private @Nullable HunterHat fixedHatKind;
    private long standoffUntil;
    private final HunterCrucifix crucifix = new HunterCrucifix(this);
    private final HunterLantern lantern = new HunterLantern(this);
    private final HunterHazards hazards = new HunterHazards(this);
    private final HostilePlayers hostility = new HostilePlayers();
    private final HunterSidearm sidearm = new HunterSidearm(this);
    private final HunterDescent descent = new HunterDescent(this);
    private final TraceHistory traceHistory = new TraceHistory();
    private final HunterVillageCapture villageCapture = new HunterVillageCapture(this);
    private final HunterDeparture departure = new HunterDeparture(this);
    private boolean watched = true;
    private boolean reducedAi;
    private boolean sidearmDrawn;
    private int sidearmUsedAt;
    private WeaponSwap weaponSwap = WeaponSwap.NONE;
    private int swapAt;
    private int weaponReadyAt;
    private float walkPhase;
    private float walkPhaseOld;
    private boolean walkingBackwards;
    private long aimedAt = Long.MIN_VALUE / 2;
    private @Nullable Entity facingEntity;
    private long facingAt = Long.MIN_VALUE / 2;
    private String shotStatus = "none";
    private boolean facePreview;
    private @Nullable ResourceKey<HunterExpression> previewReaction;
    private int potions = MAX_POTIONS;
    private float brewProgress;
    private int lastPaddleTick = -PADDLE_GRACE_TICKS - 1;
    private int lastSwimTick = -SWIM_POSE_GRACE_TICKS - 1;
    private float swimPitch;
    private float swimPitchO;
    private boolean catchingBreath;

    public Hunter(EntityType<? extends PathfinderMob> entityType, Level level) {
        super(entityType, level);
        this.fishingInterest = this.random.nextFloat();
        this.jumpCaution = MIN_JUMP_CAUTION + JUMP_CAUTION_RANGE * this.random.nextFloat();
        this.getNavigation().setCanOpenDoors(true);
        this.getNavigation().setCanFloat(true);
        this.getNavigation().setRequiredPathLength(DEFAULT_PATH_LENGTH);
        this.setPathfindingMalus(PathType.WATER, HunterNodeEvaluator.WATER_MALUS);
        this.setPathfindingMalus(PathType.WATER_BORDER, 0.0F);
        this.moveControl = new HunterMoveControl(this);
        this.jumpControl = new HunterJumpControl(this);
        this.lookControl = new HunterLookControl(this);
    }

    @Override
    protected BodyRotationControl createBodyControl() {
        return new HunterBodyControl(this);
    }

    @Override
    public int getMaxHeadYRot() {
        return HunterLookControl.MAX_HEAD_YAW;
    }

    public HunterGaze getGaze() {
        return this.gaze;
    }

    public HunterHearing getHearing() {
        return this.hearing;
    }

    @Override
    public void updateDynamicGameEventListener(BiConsumer<DynamicGameEventListener<?>, ServerLevel> action) {
        if (this.level() instanceof ServerLevel serverLevel) {
            action.accept(this.hearing.listener(), serverLevel);
        }
    }

    public HunterEyes getEyes() {
        return this.eyes;
    }

    public HunterCrossbowPose getCrossbowPose() {
        return this.crossbowPose;
    }

    public HunterExpressionTracks getExpressions() {
        return this.expressions;
    }

    public void standOff(Player player, long until) {
        if (!isRangedClass() || isInvisible()) return;
        if (this.standoff != player) this.standoffUntil = 0L;
        this.standoff = player;
        this.standoffUntil = Math.max(this.standoffUntil, until);
    }

    public boolean isStandingOff() {
        return this.standoff != null;
    }

    private void tickStandoff(ServerLevel level) {
        Player player = this.standoff;
        if (player == null) return;
        long now = level.getGameTime();
        if (now >= this.standoffUntil || !player.isAlive() || player.isRemoved() || player.isSpectator() || isInvisible() || getTarget() != null || isRetreating() || isEvading()) {
            this.standoff = null;
            return;
        }
        Brain<Hunter> brain = getBrain();
        if (!brain.hasMemoryValue(ModMemoryTypes.WEAPONS_UNSHEATHED.get())) {
            unsheatheWeapons();
            brain.setMemory(ModMemoryTypes.WEAPONS_UNSHEATHED.get(), Unit.INSTANCE);
        }
        brain.eraseMemory(ModMemoryTypes.WEAPON_SHEATH_COOLDOWN.get());
        this.gaze.holdCapture(player, now, STANDOFF_CAPTURE_TICKS);
        if (getMoveControl() instanceof HunterMoveControl control && !control.isLeapInProgress()) control.pause(STANDOFF_PAUSE_TICKS);
    }

    public void queueAnger(LivingEntity target, long at) {
        if (this.pendingAnger != null && this.pendingAngerAt <= at) return;
        this.pendingAnger = target;
        this.pendingAngerAt = at;
        HunterTrace trace = HunterTrace.of(this);
        if (trace != null) trace.note("ANGER", "joins the fight against " + target.getName().getString() + " in " + (at - level().getGameTime()) + "t");
    }

    public void playExpression(ResourceKey<HunterExpression> expression) {
        this.expressionReactions++;
        this.entityData.set(DATA_EXPRESSION_REACTION, expression.identifier().toString() + HunterExpressionTracks.REACTION_SEPARATOR + this.expressionReactions);
        HunterTrace trace = HunterTrace.of(this);
        if (trace != null) trace.note("FACE", "plays " + expression.identifier().getPath());
    }

    public HunterCrucifix getCrucifix() {
        return this.crucifix;
    }

    public HunterSidearm getSidearm() {
        return this.sidearm;
    }

    public void markAiming() {
        this.aimedAt = level().getGameTime();
    }

    public boolean isAiming() {
        if (level().isClientSide()) return (this.entityData.get(DATA_GAZE_FLAGS) & HunterGaze.FLAG_AIMING) != 0;
        return level().getGameTime() - this.aimedAt <= AIMING_MEMORY_TICKS;
    }

    public void faceWhileMoving(Entity entity) {
        this.facingEntity = entity;
        this.facingAt = level().getGameTime();
    }

    public @Nullable Vec3 getCombatFacing() {
        Entity entity = this.facingEntity;
        if (entity == null || !entity.isAlive() || entity.level() != level() || level().getGameTime() - this.facingAt > FACING_MEMORY_TICKS) return null;
        return entity.position();
    }

    public void setShotStatus(String status) {
        this.shotStatus = status;
    }

    public String getShotStatus() {
        return this.shotStatus;
    }

    public HunterLantern getLantern() {
        return this.lantern;
    }

    public HostilePlayers getHostility() {
        return this.hostility;
    }

    public HunterHazards getHazards() {
        return this.hazards;
    }

    public void pushTowardsClosestSpace() {
        moveTowardsClosestSpace(getX(), (getBoundingBox().minY + getBoundingBox().maxY) / 2.0D, getZ());
    }

    public static <T extends Hunter> boolean checkHunterSpawnRules(EntityType<T> entityType, LevelAccessor level, EntitySpawnReason spawnReason, BlockPos pos, RandomSource random) {
        return level.getDifficulty() != Difficulty.PEACEFUL && Mob.checkMobSpawnRules(entityType, level, spawnReason, pos, random);
    }

    public static AttributeSupplier.Builder getAttributeBuilder() {
        return LivingEntity.createLivingAttributes()
                .add(Attributes.FOLLOW_RANGE, 32.0)
                .add(Attributes.MOVEMENT_SPEED, 0.1F)
                .add(ModAttributes.SPRINT_SPEED, 1.0D)
                .add(NeoForgeMod.SWIM_SPEED, 2.5F)
                .add(Attributes.ATTACK_DAMAGE, 3.0)
                .add(Attributes.MAX_HEALTH, 20.0)
                .add(ModAttributes.ACCURACY, 1.0D);
    }

    @Override
    @SuppressWarnings("unchecked")
    public Brain<Hunter> getBrain() {
        return (Brain<Hunter>) super.getBrain();
    }

    @Override
    protected Brain<Hunter> makeBrain(Brain.Packed packedBrain) {
        return HunterAi.brainProvider().makeBrain(this, packedBrain);
    }

    @Override
    public @Nullable LivingEntity getTarget() {
        return this.getTargetFromBrain();
    }

    @Override
    public void aiStep() {
        this.updateSwingTime();
        this.swimPitchO = this.swimPitch;
        this.swimPitch = this.entityData.get(DATA_SWIM_PITCH);
        if (this.level().isClientSide()) {
            this.crossbowPose.tick();
            this.expressions.tick();
            this.eyes.tick();
            this.crucifix.clientTick();
        } else if (this.facePreview) {
            this.gaze.preview(this.level().getGameTime());
            if (this.previewReaction != null && this.tickCount % PREVIEW_REACTION_INTERVAL == 0) playExpression(this.previewReaction);
        }
        super.aiStep();
    }

    @Override
    protected void customServerAiStep(ServerLevel level) {
        if (this.needsLegacySetup) {
            this.needsLegacySetup = false;
            setupLegacyHunter(level);
        }
        if (this.needsPostCheck) {
            resolveOutpostPost(level);
        }
        tickStandoff(level);
        if (this.pendingAnger != null && level.getGameTime() >= this.pendingAngerAt) {
            LivingEntity target = this.pendingAnger;
            this.pendingAnger = null;
            HunterAi.joinFight(level, this, target);
        }

        updateDetail(level);
        boolean thinks = !this.reducedAi || (this.tickCount + this.getId()) % REDUCED_BRAIN_INTERVAL == 0;

        ProfilerFiller profilerFiller = Profiler.get();
        profilerFiller.push("hunterSquad");
        HunterSquad.tickMember(level, this);
        profilerFiller.popPush("hunterSidearm");
        if (thinks) this.sidearm.tick(level);
        profilerFiller.popPush("hunterBrain");
        if (thinks) this.getBrain().tick(level, this);
        profilerFiller.popPush("hunterHearing");
        this.hearing.tick(level);
        profilerFiller.popPush("hunterCrucifix");
        this.crucifix.tick(level);
        profilerFiller.popPush("hunterLantern");
        this.lantern.tick(level);
        profilerFiller.popPush("hunterHazards");
        this.hazards.tick(level);
        this.hostility.tick(level.getGameTime());
        profilerFiller.popPush("hunterDescent");
        this.descent.tick(level);
        profilerFiller.pop();
        this.departure.tick(level);
        if (isRemoved()) return;
        if (this.sidearmDrawn && this.tickCount - this.sidearmUsedAt > SIDEARM_HOLD_TICKS) holsterSidearm(getBrain().hasMemoryValue(ModMemoryTypes.WEAPONS_UNSHEATHED.get()));
        tickWeaponSwap();
        if (thinks) HunterAi.updateActivity(this);

        if (isAlchemistClass()) tickBrewing();
        handleNaturalRegeneration(level);
        updateCrouch();
        updateSwimmingPose();

        super.customServerAiStep(level);
        this.traceHistory.tick(this);
        HunterTrace.tick(this);
    }

    public boolean isReducedAi() {
        return this.reducedAi;
    }

    private void updateDetail(ServerLevel level) {
        if ((this.tickCount + this.getId()) % DETAIL_CHECK_INTERVAL == 0) {
            this.watched = level.getNearestPlayer(this, DETAIL_DISTANCE) != null || HunterTrace.of(this) != null;
        }
        this.reducedAi = !this.watched && isIdleForDetail();
    }

    private boolean isIdleForDetail() {
        Brain<Hunter> brain = this.getBrain();
        if (brain.hasMemoryValue(MemoryModuleType.ATTACK_TARGET) || brain.hasMemoryValue(ModMemoryTypes.SQUAD_WITHDRAW.get()) || brain.hasMemoryValue(ModMemoryTypes.DANGER.get())) return false;
        if (brain.getMemory(ModMemoryTypes.NEAREST_VISIBLE_HOSTILES.get()).map(hostiles -> !hostiles.isEmpty()).orElse(false)) return false;
        if (this.villageCapture.isActive() || this.isInWater() || !this.onGround()) return false;
        return this.getLastHurtByMob() == null || this.tickCount - this.getLastHurtByMobTimestamp() > RECENT_HURT_TICKS;
    }

    public TraceHistory getTraceHistory() {
        return this.traceHistory;
    }

    @Override
    public void remove(RemovalReason reason) {
        if (!level().isClientSide()) HunterTrace.onRemoved(this, reason);
        super.remove(reason);
    }

    private void updateSwimmingPose() {
        updateBreath();
        if (isInWater() && !isShallowWater() && isPaddling()) {
            this.lastSwimTick = this.tickCount;
        }
        boolean swimming = !onGround() && this.tickCount - this.lastSwimTick <= SWIM_POSE_GRACE_TICKS;
        boolean diving = swimming && isUnderWater() && isWaterAboveEyes();
        this.entityData.set(DATA_SURFACE_SWIMMING, swimming && !diving);
        if (diving && getPose() == Pose.STANDING) {
            setPose(Pose.SWIMMING);
        } else if (!diving && getPose() == Pose.SWIMMING && canStandUp()) {
            setPose(Pose.STANDING);
        }

        float wanted = !swimming ? 0.0F : this.catchingBreath && isUnderWater() ? -MAX_SWIM_PITCH : getWantedSwimPitch();
        float pitch = this.entityData.get(DATA_SWIM_PITCH);
        this.entityData.set(DATA_SWIM_PITCH, pitch + (wanted - pitch) * SWIM_PITCH_SMOOTHING);
    }

    private void updateBreath() {
        if (this.catchingBreath) {
            if (getAirSupply() >= getMaxAirSupply() || (onGround() && !isInWater())) this.catchingBreath = false;
        } else if (isEyeInFluid(FluidTags.WATER) && getAirSupply() < getAirToSurface()) {
            this.catchingBreath = true;
        }
    }

    private int getAirToSurface() {
        BlockPos.MutableBlockPos cursor = BlockPos.containing(getX(), getEyeY(), getZ()).mutable();
        int depth = 0;
        while (depth < MAX_BREATH_SEARCH && level().getFluidState(cursor).is(FluidTags.WATER)) {
            cursor.move(Direction.UP);
            depth++;
        }
        if (!level().getBlockState(cursor).getCollisionShape(level(), cursor).isEmpty()) {
            depth += CEILING_DEPTH_PENALTY;
        }
        return depth * AIR_PER_BLOCK + AIR_MARGIN;
    }

    private boolean isWaterAboveEyes() {
        return level().getFluidState(BlockPos.containing(getX(), getEyeY() + 1.0D, getZ())).is(FluidTags.WATER);
    }

    private boolean canStandUp() {
        return level().noCollision(this, getDimensions(Pose.STANDING).makeBoundingBox(position()).deflate(1.0E-7D));
    }

    public boolean isCatchingBreath() {
        return this.catchingBreath;
    }

    @Override
    public void travel(Vec3 input) {
        double swimSpeed = getAttributeValue(NeoForgeMod.SWIM_SPEED);
        if (isSwimmingFreely() && input.z > 0.0D && swimSpeed > 0.0D) {
            super.travel(new Vec3(input.x, input.y, PLAYER_SWIM_INPUT / swimSpeed));
        } else {
            super.travel(input);
        }
    }

    @Override
    protected float getWaterSlowDown() {
        if (isSwimmingFreely() && this.moveControl instanceof HunterMoveControl control && control.isRunning()) return SPRINT_SWIM_SLOWDOWN;
        return super.getWaterSlowDown();
    }

    private boolean isSwimmingFreely() {
        return isInWater() && !onGround() && !isShallowWater();
    }

    @Override
    public boolean isVisuallySwimming() {
        return super.isVisuallySwimming() || this.entityData.get(DATA_SURFACE_SWIMMING);
    }

    @Override
    protected EntityDimensions getDefaultDimensions(Pose pose) {
        return switch (pose) {
            case SWIMMING -> DIVING_DIMENSIONS.scale(getAgeScale());
            case CROUCHING -> CROUCHING_DIMENSIONS.scale(getAgeScale());
            default -> super.getDefaultDimensions(pose);
        };
    }

    private float getWantedSwimPitch() {
        Path path = getNavigation().getPath();
        if (path != null && !path.isDone()) {
            Node next = path.getNextNode();
            Node previous = path.getPreviousNode();
            double fromY = previous != null ? previous.y : getY();
            double dx = next.x + 0.5D - getX();
            double dz = next.z + 0.5D - getZ();
            return toSwimPitch(next.y - fromY, Math.sqrt(dx * dx + dz * dz));
        }
        Vec3 movement = getDeltaMovement();
        if (movement.lengthSqr() < PADDLE_SPEED_SQR) return 0.0F;
        return toSwimPitch(movement.y, movement.horizontalDistance());
    }

    private static float toSwimPitch(double rise, double flat) {
        float pitch = (float) -(Mth.atan2(rise, Math.max(flat, MIN_SWIM_PITCH_RUN)) * Mth.RAD_TO_DEG);
        return Mth.clamp(pitch, -MAX_SWIM_PITCH, MAX_SWIM_PITCH);
    }

    public float getSwimPitch(float partialTick) {
        return Mth.lerp(partialTick, this.swimPitchO, this.swimPitch);
    }

    @Override
    public void calculateEntityAnimation(boolean includeHeight) {
        super.calculateEntityAnimation(includeHeight || isVisuallySwimming());
    }

    @Override
    protected void updateWalkAnimation(float distance) {
        boolean swimming = isVisuallySwimming();
        super.updateWalkAnimation(swimming ? distance * SWIM_STROKE_BOOST : distance);
        this.walkingBackwards = !swimming && isWalkingBackwards();
        this.walkPhaseOld = this.walkPhase;
        float step = this.walkAnimation.speed();
        this.walkPhase += this.walkingBackwards ? -step : step;
    }

    public float getWalkPhase(float partialTick) {
        return Mth.lerp(partialTick, this.walkPhaseOld, this.walkPhase);
    }

    private boolean isWalkingBackwards() {
        double dx = getX() - this.xo;
        double dz = getZ() - this.zo;
        double length = Math.sqrt(dx * dx + dz * dz);
        if (length < BACKWARD_WALK_MIN_STEP) return this.walkingBackwards;
        float body = this.yBodyRot * Mth.DEG_TO_RAD;
        double forward = -Mth.sin(body) * dx + Mth.cos(body) * dz;
        return forward < -(this.walkingBackwards ? FORWARD_WALK_COS : BACKWARD_WALK_COS) * length;
    }

    private boolean isPaddling() {
        if (!getNavigation().isDone() || getDeltaMovement().horizontalDistanceSqr() > PADDLE_SPEED_SQR) {
            this.lastPaddleTick = this.tickCount;
        }
        return this.tickCount - this.lastPaddleTick <= PADDLE_GRACE_TICKS;
    }

    @Override
    public void registerDebugValues(ServerLevel level, DebugValueSource.Registration registration) {
        super.registerDebugValues(level, registration);
        registration.register(ModDebugSubscriptions.HUNTER_SQUADS.get(), () -> HunterSquadDebugInfo.of(this));
        registration.register(ModDebugSubscriptions.HUNTER_LOOKOUTS.get(), () -> HunterLookoutDebugInfo.of(this));
        registration.register(ModDebugSubscriptions.HUNTER_INFO.get(), () -> HunterDebugInfo.of(this));
        registration.register(ModDebugSubscriptions.HUNTER_PATHS.get(), () -> HunterPathDebugInfo.of(this));
        registration.register(ModDebugSubscriptions.HUNTER_GAZE.get(), () -> HunterGazeDebugInfo.of(this));
        registration.register(ModDebugSubscriptions.HUNTER_HEARING.get(), () -> HunterHearingDebugInfo.of(this));
    }

    public double calculateVelocityFactor(double gait) {
        if (gait <= WALK_SPEED) return gait;
        double run = PLAYER_SPRINT_FACTOR * getAttributeValue(ModAttributes.SPRINT_SPEED);
        return Mth.lerp(Math.min(gait - WALK_SPEED, 1.0D), 1.0D, run);
    }

    // Mob ground velocity scales with the square of its speed, since setSpeed also sets the forward input
    public double calculateSpeedModifier(double gait) {
        double speed = getAttributeValue(Attributes.MOVEMENT_SPEED);
        return speed <= 0 ? 0 : Math.sqrt(calculateVelocityFactor(gait) / speed);
    }

    public double calculateRunVelocity() {
        return INPUT_FRICTION * getAttributeValue(Attributes.MOVEMENT_SPEED) * calculateVelocityFactor(RUN_SPEED) / GROUND_DRAG;
    }

    public double calculateWalkVelocity() {
        return INPUT_FRICTION * getAttributeValue(Attributes.MOVEMENT_SPEED) / GROUND_DRAG;
    }

    public double calculateGaitFor(double velocity) {
        double walk = calculateWalkVelocity();
        if (walk <= 0) return 0;
        double factor = velocity / walk;
        if (factor <= WALK_SPEED) return Math.max(0.0D, factor);
        double run = calculateVelocityFactor(RUN_SPEED);
        if (run <= WALK_SPEED) return RUN_SPEED;
        return Math.min(RUN_SPEED, WALK_SPEED + (factor - WALK_SPEED) / (run - WALK_SPEED));
    }

    @Override
    protected PathNavigation createNavigation(Level level) {
        return new HunterPathNavigation(this, level);
    }

    @Override
    public boolean removeWhenFarAway(double distanceToClosestPlayer) {
        return false;
    }

    @Override
    public boolean isPushable() {
        return super.isPushable() && !isAtLookoutSpot() && !(this.moveControl instanceof HunterMoveControl control && control.isLeapInProgress());
    }

    @Override
    protected void doPush(Entity entity) {
        super.doPush(entity);
        if (entity instanceof Player player && !level().isClientSide()) this.gaze.onPushedBy(player);
    }

    public boolean isAtLookoutSpot() {
        return getBrain().getMemory(ModMemoryTypes.LOOKOUT_SPOT.get())
                .filter(spot -> spot.distToCenterSqr(getX(), getY(), getZ()) < LOOKOUT_HOLD_DISTANCE_SQR)
                .isPresent();
    }

    @Override
    public int getMaxFallDistance() {
        if (hasEffect(MobEffects.SLOW_FALLING)) return getDropFallDistance();
        if (isWithdrawing()) return RETREAT_MAX_FALL_DISTANCE;
        if (this.allowingDrops) return getDropFallDistance();
        return getTarget() == null ? RELAXED_MAX_FALL_DISTANCE : getComfortableFallDistance(0.0F);
    }

    public int getDropFallDistance() {
        return this.descent.dropFallDistance();
    }

    public boolean isAvoidingDrops() {
        return getMaxFallDistance() == RELAXED_MAX_FALL_DISTANCE;
    }

    public boolean isAllowingDrops() {
        return this.allowingDrops;
    }

    public void setAllowingDrops(boolean allowingDrops) {
        this.allowingDrops = allowingDrops;
    }

    public HunterDescent getDescent() {
        return this.descent;
    }

    public boolean canReach(LivingEntity target) {
        long now = level().getGameTime();
        ReachCheck check = this.reachChecks.get(target.getId());
        int ttl = check != null && !check.reachable() && HunterThreats.isPressing(this, target) ? PRESSING_REACH_CHECK_TTL : REACH_CHECK_TTL;
        if (check != null && now - check.time() < ttl) return check.reachable();

        if (this.reachChecks.size() >= MAX_REACH_CHECKS) {
            this.reachChecks.values().removeIf(old -> now - old.time() >= REACH_CHECK_TTL);
        }
        if (!(this.getNavigation() instanceof HunterPathNavigation pathNavigation)) return false;
        BlockPos standing = HunterPathNavigation.standingBlock(target);
        int hostiles = this.getBrain().getMemory(ModMemoryTypes.NEAREST_VISIBLE_HOSTILES.get()).map(List::size).orElse(0);
        HunterPathNavigation.Probe probe = hostiles >= FIELD_MIN_HOSTILES ? pathNavigation.probeField(standing, REACH_RANGE) : pathNavigation.probeShared(standing, REACH_RANGE, 1.0F);
        this.reachChecks.put(target.getId(), new ReachCheck(now, probe.reached()));
        HunterSquad squad = getSquad();
        if (squad != null && probe.isKnown()) squad.unreachable().report(this, target, probe);
        return probe.reached();
    }

    public void forgetReach(LivingEntity target) {
        this.reachChecks.remove(target.getId());
    }

    public void reportUnreachable(LivingEntity target) {
        HunterSquad squad = getSquad();
        if (squad == null || !(this.getNavigation() instanceof HunterPathNavigation pathNavigation)) return;
        HunterPathNavigation.Probe probe = pathNavigation.probe(HunterPathNavigation.standingBlock(target), REACH_RANGE, 1.0F);
        if (probe.reached()) probe = new HunterPathNavigation.Probe(probe.path(), HunterPathFinder.Outcome.CLOSED);
        this.reachChecks.put(target.getId(), new ReachCheck(level().getGameTime(), false));
        squad.unreachable().report(this, target, probe);
    }

    public void keepWeaponsReady() {
        if (isInvisible()) return;
        Brain<Hunter> brain = getBrain();
        if (!brain.hasMemoryValue(ModMemoryTypes.WEAPONS_UNSHEATHED.get())) {
            unsheatheWeapons();
            brain.setMemory(ModMemoryTypes.WEAPONS_UNSHEATHED.get(), Unit.INSTANCE);
        }
        brain.setMemory(ModMemoryTypes.WEAPON_SHEATH_COOLDOWN.get(), level().getGameTime() + WEAPON_READY_TICKS);
    }

    private record ReachCheck(long time, boolean reachable) {
    }

    public boolean isShallowWater() {
        return isShallowWater(level(), blockPosition());
    }

    public static boolean isShallowWater(Level level, BlockPos pos) {
        BlockPos.MutableBlockPos cursor = pos.above().mutable();
        while (level.isEmptyBlock(cursor) && level.isInsideBuildHeight(cursor.getY())) {
            cursor.move(Direction.DOWN);
        }

        if (!level.getBlockState(cursor).getFluidState().is(FluidTags.WATER)) {
            return false;
        }

        BlockPos below = cursor.below();
        if (!level.getBlockState(below).isSolid()) {
            return false;
        }

        BlockPos aboveWater = cursor.above();
        return level.isEmptyBlock(aboveWater);
    }


    public void setHunterClass(HunterClassType hunterClass) {
        this.entityData.set(DATA_CLASS_TYPE_ID, hunterClass.getSerializedName());
    }

    public HunterClassType getHunterClass() {
        return HunterClassType.get(this.entityData.get(DATA_CLASS_TYPE_ID));
    }

    public void setVariant(Holder<IHunterVariant> variant) {
        this.entityData.set(DATA_VARIANT_ID, variant);
        applyVariantArm();
    }

    private void applyVariantArm() {
        getVariant().value().mainArm().ifPresent(arm -> setLeftHanded(arm == HumanoidArm.LEFT));
    }

    public void startFacePreview() {
        this.facePreview = true;
        setNoAi(true);
    }

    public void previewExpression(ResourceKey<HunterExpression> expression) {
        if (HunterExpressions.isReaction(expression)) {
            this.previewReaction = expression;
        } else {
            this.previewReaction = null;
            this.gaze.forceExpression(expression, Long.MAX_VALUE);
        }
    }

    public Holder<IHunterVariant> getVariant() {
        return this.entityData.get(DATA_VARIANT_ID);
    }

    public void setFactionLevel(int level) {
        this.entityData.set(DATA_FACTION_LEVEL_ID, level);
    }

    public int getFactionLevel() {
        return this.entityData.get(DATA_FACTION_LEVEL_ID);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_CLASS_TYPE_ID, DEFAULT_CLASS_TYPE.getSerializedName());
        builder.define(DATA_VARIANT_ID, DEFAULT_VARIANT);
        builder.define(DATA_FACTION_LEVEL_ID, DEFAULT_FACTION_LEVEL);
        builder.define(DATA_IS_CHARGING_CROSSBOW, DEFAULT_IS_CHARGING_CROSSBOW);
        builder.define(DATA_QUARREL_TYPE_ID, DEFAULT_QUARREL_TYPE);
        builder.define(DATA_BANNER, ItemStack.EMPTY);
        builder.define(DATA_SWIM_PITCH, 0.0F);
        builder.define(DATA_SURFACE_SWIMMING, false);
        builder.define(DATA_GAZE_ENTITY, HunterGaze.NO_ENTITY);
        builder.define(DATA_GAZE_ANCHOR, (byte) 0);
        builder.define(DATA_GAZE_POINT, new Vector3f());
        builder.define(DATA_GAZE_SACCADE, (byte) 0);
        builder.define(DATA_GAZE_FLAGS, HunterGaze.FLAG_NONE);
        builder.define(DATA_GAZE_VIGILANCE, (byte) 0);
        builder.define(DATA_GAZE_TWIST, (byte) 0);
        builder.define(DATA_GAZE_MIND, (byte) 0);
        builder.define(DATA_EXPRESSION, "");
        builder.define(DATA_EXPRESSION_REACTION, "");
        builder.define(DATA_CROSSBOW_SHOTS, (byte) 0);
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput output) {
        super.addAdditionalSaveData(output);
        output.putString(TAG_CLASS_TYPE, getHunterClass().getSerializedName());
        output.store(TAG_VARIANT, HunterVariant.CODEC, getVariant());
        output.putInt(TAG_FACTION_LEVEL, getFactionLevel());
        output.store(TAG_SHEATHED_WEAPONS, ItemStack.OPTIONAL_CODEC.listOf(), this.sheathedWeapons);
        output.store(TAG_QUARREL_TYPE, Item.CODEC, this.entityData.get(DATA_QUARREL_TYPE_ID));
        output.storeNullable(TAG_SQUAD_ID, UUIDUtil.CODEC, this.squadId);
        output.putInt(TAG_POST_RADIUS, this.postRadius);
        output.store(TAG_BANNER, ItemStack.OPTIONAL_CODEC, getBanner());
        output.putBoolean(TAG_OMINOUS_BANNER, this.ominousBanner);
        output.putLong(TAG_BANNER_COOLDOWN, this.bannerCooldownUntil);
        output.putFloat(TAG_FISHING_INTEREST, this.fishingInterest);
        output.putFloat(TAG_JUMP_CAUTION, this.jumpCaution);
        output.putInt(TAG_POTIONS, this.potions);
        output.putFloat(TAG_BREW_PROGRESS, this.brewProgress);
        output.putBoolean(TAG_SIDEARM_DRAWN, this.sidearmDrawn);
        output.putLong(TAG_DEPART_AT, this.departure.departAt());
        output.storeNullable(TAG_DEPARTURE_EXIT, BlockPos.CODEC, this.departure.exit());
        output.store(TAG_HOSTILE_PLAYERS, HostilePlayers.CODEC, this.hostility.save());
    }

    @Override
    protected void readAdditionalSaveData(ValueInput input) {
        super.readAdditionalSaveData(input);
        this.reevaluateHunterClass();

        this.needsLegacySetup = input.getString(TAG_CLASS_TYPE).isEmpty();
        input.getString(TAG_CLASS_TYPE).map(HunterClassType::get).ifPresent(this::setHunterClass);
        input.read(TAG_VARIANT, HunterVariant.CODEC).ifPresent(this::setVariant);
        input.getInt(TAG_FACTION_LEVEL).ifPresent(this::setFactionLevel);

        Collections.fill(this.sheathedWeapons, ItemStack.EMPTY);
        input.read(TAG_SHEATHED_WEAPONS, ItemStack.OPTIONAL_CODEC.listOf()).ifPresent(weapons -> {
            for (int i = 0; i < Math.min(weapons.size(), this.sheathedWeapons.size()); i++) {
                this.sheathedWeapons.set(i, weapons.get(i));
            }
            if (weapons.size() <= LANTERN_SLOT) this.sheathedWeapons.set(LANTERN_SLOT, new ItemStack(ModItems.VAMPIRE_SOUL_LANTERN.get()));
            if (weapons.size() <= SIDEARM_SLOT && !isMeleeClass()) this.sheathedWeapons.set(SIDEARM_SLOT, new ItemStack(Items.IRON_SWORD));
        });
        if (isCrucifix(this.sheathedWeapons.get(1)) && this.sheathedWeapons.get(CRUCIFIX_SLOT).isEmpty()) {
            this.sheathedWeapons.set(CRUCIFIX_SLOT, this.sheathedWeapons.get(1));
            this.sheathedWeapons.set(1, ItemStack.EMPTY);
        }
        this.sidearmDrawn = input.getBooleanOr(TAG_SIDEARM_DRAWN, false);
        holsterSidearm(false);

        input.read(TAG_QUARREL_TYPE, Item.CODEC).ifPresent(quarrel -> this.entityData.set(DATA_QUARREL_TYPE_ID, quarrel));
        this.squadId = input.read(TAG_SQUAD_ID, UUIDUtil.CODEC).orElse(null);
        this.postRadius = input.getIntOr(TAG_POST_RADIUS, 0);
        updatePostPathLength();
        this.entityData.set(DATA_BANNER, input.read(TAG_BANNER, ItemStack.OPTIONAL_CODEC).orElse(ItemStack.EMPTY));
        this.ominousBanner = input.getBooleanOr(TAG_OMINOUS_BANNER, false);
        this.bannerCooldownUntil = input.getLongOr(TAG_BANNER_COOLDOWN, 0L);
        this.fishingInterest = input.getFloatOr(TAG_FISHING_INTEREST, this.fishingInterest);
        this.jumpCaution = input.getFloatOr(TAG_JUMP_CAUTION, this.jumpCaution);
        this.potions = Mth.clamp(input.getIntOr(TAG_POTIONS, MAX_POTIONS), 0, MAX_POTIONS);
        this.brewProgress = input.getFloatOr(TAG_BREW_PROGRESS, 0.0F);
        this.departure.load(input.getLongOr(TAG_DEPART_AT, -1L), input.read(TAG_DEPARTURE_EXIT, BlockPos.CODEC).orElse(null));
        this.hostility.load(input.read(TAG_HOSTILE_PLAYERS, HostilePlayers.CODEC).orElse(Map.of()));
        stowMainHandCrucifix();
        lowerCrucifix();
    }

    @Override
    @SuppressWarnings("deprecation")
    public @Nullable SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty, EntitySpawnReason spawnReason, @Nullable SpawnGroupData spawnGroupData) {
        return finalizeSpawn(level, difficulty, spawnReason, spawnGroupData, HunterSpawnOverrides.NONE);
    }

    @SuppressWarnings("deprecation")
    public @Nullable SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty, EntitySpawnReason spawnReason, @Nullable SpawnGroupData spawnGroupData, HunterSpawnOverrides overrides) {
        this.needsLegacySetup = false;
        RandomSource random = level.getRandom();
        HunterGroupData group = HunterGroupData.resolve(spawnGroupData);
        boolean newGroup = group != spawnGroupData;

        setHunterClass(overrides.hunterClass().orElseGet(() -> chooseClass(group, random)));
        this.squadId = group.squadId();
        setVariant(HunterVariant.getRandomVariant(DEFAULT_VARIANT, random));
        overrides.factionLevel().ifPresentOrElse(this::setFactionLevel, () -> setFactionLevel(HunterLevels.roll(random, HunterLevels.skew(level.getDifficulty()), HunterLevels.lordsFor(spawnReason), this instanceof AdvancedHunter)));
        this.jumpCaution *= calculateJumpCautionFactor();

        randomizeAttributes(difficulty, random);
        HunterEquipmentAssigner.assignRandomEquipment(this, level, random);
        HunterEquipmentAssigner.applyOverrides(this, overrides);

        HunterAi.initMemories(this);
        this.needsPostCheck = true;

        super.finalizeSpawn(level, difficulty, spawnReason, group);
        applyVariantArm();
        if (newGroup && canSpawnAdvanced(spawnReason) && random.nextFloat() < HunterLevels.squadLordChance(HunterLevels.skew(level.getDifficulty()), HunterLevels.lordsFor(spawnReason), OUTPOST_GROUP_SIZE) && group.claimAdvanced()) {
            AdvancedHunter.spawnInGroup(level, difficulty, spawnReason, group, blockPosition());
        }
        return group;
    }

    private void setupLegacyHunter(ServerLevel level) {
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            setItemSlot(slot, ItemStack.EMPTY);
        }
        removeEffect(MobEffects.RESISTANCE);
        finalizeSpawn(level, level.getCurrentDifficultyAt(blockPosition()), EntitySpawnReason.CONVERSION, null);
        setHealth(getMaxHealth());
    }

    public @Nullable HunterSquad getSquad() {
        return this.squad;
    }

    public @Nullable UUID getSquadId() {
        return this.squadId;
    }

    public void setSquad(HunterSquad squad) {
        this.squad = squad;
        this.squadId = squad.id();
    }

    public void makeCampHunter(BlockPos tentPos) {
        BlockPos campfire = BlockPos.findClosestMatch(tentPos, CAMPFIRE_SEARCH_RADIUS, CAMPFIRE_SEARCH_HEIGHT, pos -> level().getBlockState(pos).is(BlockTags.CAMPFIRES)).orElse(tentPos);
        assignPost(campfire, CAMP_POST_RADIUS);
    }

    public void assignPost(BlockPos center, int radius) {
        this.getBrain().setMemory(MemoryModuleType.HOME, GlobalPos.of(this.level().dimension(), center));
        this.postRadius = radius;
        this.needsPostCheck = false;
        updatePostPathLength();
    }

    private void updatePostPathLength() {
        HunterPost villagePost = this.villageCapture.post();
        int radius = Math.max(this.postRadius, villagePost != null ? villagePost.radius() : 0);
        getNavigation().setRequiredPathLength(radius > 0 ? radius * POST_PATH_LENGTH_FACTOR : DEFAULT_PATH_LENGTH);
    }

    public @Nullable HunterPost getPost() {
        HunterPost villagePost = this.villageCapture.post();
        if (villagePost != null) return villagePost;
        if (this.postRadius <= 0) return null;
        return this.getBrain().getMemory(MemoryModuleType.HOME).map(home -> new HunterPost(home.pos(), this.postRadius)).orElse(null);
    }

    public int getPatrolRadius(int fallback) {
        return this.postRadius > 0 ? this.postRadius : fallback;
    }

    public @Nullable PatrolZone getPatrolZone() {
        PatrolArea area = getPatrolArea();
        if (area == null || this.squad == null || !(level() instanceof ServerLevel serverLevel)) return null;
        return this.squad.getPatrolZone(serverLevel, area);
    }

    public @Nullable PatrolArea getPatrolArea() {
        Brain<Hunter> brain = getBrain();
        Optional<PatrolArea> ordered = brain.getMemory(ModMemoryTypes.SQUAD_PATROL_AREA.get());
        if (ordered.isPresent()) return ordered.get();
        HunterPost villagePost = this.villageCapture.post();
        if (villagePost != null) return new PatrolArea(villagePost.center(), villagePost.radius());
        return brain.getMemory(MemoryModuleType.HOME).map(home -> new PatrolArea(home.pos(), getPatrolRadius(HunterAi.PATROL_RADIUS))).orElse(null);
    }

    public HunterVillageCapture getVillageCapture() {
        return this.villageCapture;
    }

    public HunterDeparture getDeparture() {
        return this.departure;
    }

    @Override
    public Holder<? extends IFaction<?>> getFaction() {
        return VampirismFactions.HUNTER;
    }

    @Override
    public LivingEntity asEntity() {
        return this;
    }

    @Override
    public void attackVillage(ICaptureAttributes totem) {
        this.villageCapture.attack(totem);
        updatePostPathLength();
    }

    @Override
    public void defendVillage(ICaptureAttributes totem) {
        this.villageCapture.defend(totem);
        updatePostPathLength();
    }

    @Override
    public @Nullable ICaptureAttributes getCaptureInfo() {
        return this.villageCapture.attributes();
    }

    @Override
    public @Nullable AABB getTargetVillageArea() {
        return this.villageCapture.area();
    }

    @Override
    public boolean isAttackingVillage() {
        return this.villageCapture.isAttacking();
    }

    @Override
    public boolean isDefendingVillage() {
        return this.villageCapture.isDefending();
    }

    @Override
    public void stopVillageAttackDefense() {
        this.villageCapture.stop();
        updatePostPathLength();
    }

    @Override
    public float getCaptureStrength() {
        int level = getFactionLevel();
        float strength = level > MAX_LEVEL
                ? LORD_CAPTURE_STRENGTH + CAPTURE_STRENGTH_PER_LORD_LEVEL * (level - MAX_LEVEL)
                : BASE_CAPTURE_STRENGTH + CAPTURE_STRENGTH_PER_LEVEL * level;
        return isAlchemistClass() ? strength * ALCHEMIST_CAPTURE_FACTOR : strength;
    }

    public boolean isWithinEngageRange(Vec3 pos) {
        PatrolArea area = getPatrolArea();
        double centerX = area != null ? area.center().getX() + 0.5D : getX();
        double centerZ = area != null ? area.center().getZ() + 0.5D : getZ();
        double range = (area != null ? area.radius() : HunterAi.PATROL_RADIUS) + ENGAGE_MARGIN;
        double dx = pos.x - centerX;
        double dz = pos.z - centerZ;
        return dx * dx + dz * dz <= range * range;
    }

    private void resolveOutpostPost(ServerLevel level) {
        this.needsPostCheck = false;
        StructureStart outpost = level.structureManager().getStructureWithPieceAt(blockPosition(), ModStructureTags.HUNTER_OUTPOST);
        if (!outpost.isValid()) return;

        BlockPos center = outpost.getBoundingBox().getCenter();
        assignPost(new BlockPos(center.getX(), getBlockY(), center.getZ()), OUTPOST_POST_RADIUS);
    }

    protected HunterClassType chooseClass(HunterGroupData group, RandomSource random) {
        return group.nextClass(random);
    }

    public boolean isDualWielding() {
        return false;
    }

    public int getMaxSquadSize() {
        return getFactionLevel() >= VETERAN_LEVEL ? BASE_SQUAD_SIZE + 1 : BASE_SQUAD_SIZE;
    }

    public InteractionHand nextAttackHand() {
        if (!isDualWielding() || getOffhandItem().isEmpty() || isCrucifix(getOffhandItem()) || HunterLantern.isLantern(getOffhandItem())) return InteractionHand.MAIN_HAND;
        InteractionHand hand = this.offhandAttackNext ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        this.offhandAttackNext = !this.offhandAttackNext;
        return hand;
    }

    public static EntityType<? extends Hunter> campType(Level level) {
        float lordChance = HunterLevels.lordChance(HunterLevels.skew(level.getDifficulty()), HunterLevels.CAMP_LORDS);
        return level.getRandom().nextFloat() < lordChance ? ModEntities.ADVANCED_HUNTER.get() : ModEntities.HUNTER.get();
    }

    private static boolean canSpawnAdvanced(EntitySpawnReason spawnReason) {
        return spawnReason == EntitySpawnReason.NATURAL || spawnReason == EntitySpawnReason.STRUCTURE;
    }

    private void randomizeAttributes(DifficultyInstance difficulty, RandomSource random) {
        int factionLevel = getFactionLevel();
        float levelFactor = (factionLevel - 1.0f) / MAX_LEVEL;

        float followRangeFactor = gaussianFactor(random, 1.0f + levelFactor * 0.4f, 0.2f);
        float sprintFactor = gaussianFactor(random, 1.03f + levelFactor * 0.3f, 0.05f);
        float damageFactor = gaussianFactor(random, 1.0f + levelFactor * 0.85f, 0.2f);
        float healthFactor = gaussianFactor(random, 1.0f + levelFactor * 0.75f, 0.2f);

        if (!isMeleeClass()) {
            followRangeFactor *= gaussianFactor(random, 1.15f, 0.1f);
        }

        multiplyAttributeIfPresent(Attributes.FOLLOW_RANGE, followRangeFactor, 0);
        multiplyAttributeIfPresent(ModAttributes.SPRINT_SPEED, sprintFactor);
        multiplyAttributeIfPresent(Attributes.ATTACK_DAMAGE, damageFactor);
        multiplyAttributeIfPresent(Attributes.MAX_HEALTH, healthFactor, 0);

        float accuracy = calculateBaseAccuracy(difficulty, factionLevel, random);
        multiplyAttributeIfPresent(ModAttributes.ACCURACY, gaussianFactor(random, accuracy, 0.05f));

        this.setHealth(this.getMaxHealth());
    }

    private float gaussianFactor(RandomSource random, float mean, float deviation) {
        float gaussian = (random.nextFloat() + random.nextFloat() + random.nextFloat()) / 3.0f;
        gaussian = (gaussian - 0.5f) * 2.0f;
        return Math.max(0.1f, mean + gaussian * deviation);
    }

    private float calculateBaseAccuracy(DifficultyInstance difficulty, int factionLevel, RandomSource random) {
        float difficultyFactor = switch (difficulty.getDifficulty()) {
            case PEACEFUL -> 0.75f;
            case EASY -> 0.9f;
            case NORMAL -> 1.0f;
            case HARD -> 1.3f;
        };

        float levelFactor = 0.6f + (float) Math.pow(factionLevel / (float) MAX_LEVEL, 0.8f) * 1.4f;
        float variance = 0.9f + random.nextFloat() * 0.2f;

        return levelFactor * difficultyFactor * variance;
    }

    private void multiplyAttributeIfPresent(Holder<Attribute> attribute, double multiplier) {
        multiplyAttributeIfPresent(attribute, multiplier, 2);
    }

    private void multiplyAttributeIfPresent(Holder<Attribute> attribute, double multiplier, int decimalPlaces) {
        AttributeInstance instance = getAttribute(attribute);
        if (instance != null) {
            double scale = Math.pow(10, decimalPlaces);
            double newValue = Math.round(instance.getBaseValue() * multiplier * scale) / scale;
            instance.setBaseValue(newValue);
        }
    }

    public int calculateTokens(RandomSource random, int min, int max) {
        return calculateTokens(random, min, max, 1.0F);
    }

    public int calculateTokens(RandomSource random, int min, int max, float scale) {
        int level = getFactionLevel();
        float base = min + (max - min) * (float) Math.pow(Math.min(level, MAX_LEVEL) / (float) MAX_TOTAL_LEVEL, TOKEN_GROWTH);
        int lordLevel = level - MAX_LEVEL;
        if (lordLevel > 0) {
            base += (max * LORD_TOKEN_PEAK - base) * Math.min(lordLevel, MAX_LORD_LEVEL) / MAX_LORD_LEVEL;
        }
        float variance = 1.0F - TOKEN_SPREAD + random.nextFloat() * 2.0F * TOKEN_SPREAD;
        return Mth.clamp(Math.round(base * variance * scale), min, max);
    }

    // TODO: FactionRestriction only works for humans and thence npc hunters may not use all of their weapons' potential

    public boolean drawSidearm() {
        if (isInvisible()) return false;
        this.sidearmUsedAt = this.tickCount;
        if (this.weaponSwap == WeaponSwap.TO_SIDEARM) return true;
        if (this.sidearmDrawn) {
            if (this.weaponSwap != WeaponSwap.NONE) {
                this.weaponSwap = WeaponSwap.NONE;
                this.weaponReadyAt = this.tickCount + RESUME_TICKS;
            }
            return true;
        }
        if (this.sheathedWeapons.get(SIDEARM_SLOT).isEmpty()) return false;
        lowerSpyglass();
        putAwayFishingRod();
        putAwayPotion();
        stowMainHandCrucifix();
        ItemStack main = getMainHandItem();
        if (!main.isEmpty() && !this.sheathedWeapons.get(0).isEmpty()) return false;
        if (isUsingItem()) stopUsingItem();
        this.weaponSwap = WeaponSwap.TO_SIDEARM;
        this.swapAt = this.tickCount + (main.isEmpty() ? 0 : swapTicks());
        return true;
    }

    public boolean isSidearmDrawn() {
        return this.sidearmDrawn;
    }

    public boolean isSidearmReady() {
        return this.sidearmDrawn && this.weaponSwap == WeaponSwap.NONE && this.tickCount >= this.weaponReadyAt;
    }

    public boolean isMainWeaponReady() {
        return !this.sidearmDrawn && this.weaponSwap == WeaponSwap.NONE && this.tickCount >= this.weaponReadyAt;
    }

    public int sidearmReadyTicks() {
        if (this.sidearmDrawn && this.weaponSwap == WeaponSwap.NONE) return Math.max(0, this.weaponReadyAt - this.tickCount);
        if (this.weaponSwap == WeaponSwap.TO_SIDEARM) return Math.max(0, this.swapAt - this.tickCount) + SWAP_TICKS;
        if (this.sidearmDrawn) return RESUME_TICKS;
        return (getMainHandItem().isEmpty() ? 0 : SWAP_TICKS) + SWAP_TICKS;
    }

    public String weaponSwapStatus() {
        if (this.weaponSwap != WeaponSwap.NONE) return "lowering " + (this.sidearmDrawn ? "sidearm" : "weapon") + ", " + Math.max(0, this.swapAt - this.tickCount) + "t";
        if (this.tickCount < this.weaponReadyAt) return "raising " + (this.sidearmDrawn ? "sidearm" : "weapon") + ", " + (this.weaponReadyAt - this.tickCount) + "t";
        return "";
    }

    public void putAwaySidearm() {
        holsterSidearm(getBrain().hasMemoryValue(ModMemoryTypes.WEAPONS_UNSHEATHED.get()));
    }

    private void holsterSidearm(boolean redrawMain) {
        if (this.weaponSwap == WeaponSwap.TO_SIDEARM) {
            this.weaponSwap = WeaponSwap.NONE;
            return;
        }
        if (!this.sidearmDrawn || this.weaponSwap != WeaponSwap.NONE) return;
        this.weaponSwap = redrawMain ? WeaponSwap.TO_MAIN : WeaponSwap.TO_SHEATH;
        this.swapAt = this.tickCount + swapTicks();
    }

    private void holsterSidearmNow() {
        if (this.weaponSwap == WeaponSwap.TO_SIDEARM) this.weaponSwap = WeaponSwap.NONE;
        if (!this.sidearmDrawn) return;
        this.weaponSwap = WeaponSwap.NONE;
        this.sidearmDrawn = false;
        setSheathedWeapon(getMainHandItem().copy(), SIDEARM_SLOT);
        setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
    }

    private int swapTicks() {
        return SWAP_TICKS - SWAP_JITTER + this.random.nextInt(2 * SWAP_JITTER + 1);
    }

    private void tickWeaponSwap() {
        if (this.weaponSwap == WeaponSwap.NONE || this.tickCount < this.swapAt) return;
        WeaponSwap swap = this.weaponSwap;
        this.weaponSwap = WeaponSwap.NONE;
        if (swap == WeaponSwap.TO_SIDEARM) {
            if (this.tickCount - this.sidearmUsedAt > SIDEARM_HOLD_TICKS || isInvisible()) return;
            ItemStack sidearm = this.sheathedWeapons.get(SIDEARM_SLOT);
            ItemStack main = getMainHandItem();
            if (sidearm.isEmpty() || (!main.isEmpty() && !this.sheathedWeapons.get(0).isEmpty())) return;
            if (isUsingItem()) stopUsingItem();
            if (!main.isEmpty()) setSheathedWeapon(main.copy(), 0);
            setItemInHand(InteractionHand.MAIN_HAND, sidearm.copy());
            setSheathedWeapon(ItemStack.EMPTY, SIDEARM_SLOT);
            this.sidearmDrawn = true;
            this.weaponReadyAt = this.tickCount + swapTicks();
            return;
        }
        holsterSidearmNow();
        if (swap != WeaponSwap.TO_MAIN || isInvisible() || !getBrain().hasMemoryValue(ModMemoryTypes.WEAPONS_UNSHEATHED.get())) return;
        ItemStack main = this.sheathedWeapons.get(0);
        if (main.isEmpty()) return;
        setItemInHand(InteractionHand.MAIN_HAND, main.copy());
        setSheathedWeapon(ItemStack.EMPTY, 0);
        this.weaponReadyAt = this.tickCount + swapTicks();
    }

    private enum WeaponSwap {
        NONE, TO_SIDEARM, TO_MAIN, TO_SHEATH
    }

    public boolean isSneaking() {
        return isInvisible() || this.villageCapture.isApproaching();
    }

    public void unsheatheWeapons() {
        if (isInvisible()) return;
        holsterSidearmNow();
        lowerSpyglass();
        putAwayFishingRod();
        stowMainHandCrucifix();
        ItemStack main = this.sheathedWeapons.get(0);
        if (!main.isEmpty()) {
            this.setItemInHand(InteractionHand.MAIN_HAND, main.copy());
            setSheathedWeapon(ItemStack.EMPTY, 0);
        }

        ItemStack off = this.sheathedWeapons.get(OFFHAND_SLOT);
        if (!off.isEmpty() && !isCrucifix(getOffhandItem()) && !HunterLantern.isLantern(getOffhandItem())) {
            this.setItemInHand(InteractionHand.OFF_HAND, off.copy());
            setSheathedWeapon(ItemStack.EMPTY, 1);
        }
    }

    public void sheatheWeapons() {
        holsterSidearmNow();
        lowerSpyglass();
        putAwayFishingRod();
        putAwayPotion();
        stowMainHandCrucifix();
        lowerCrucifix();
        ItemStack main = this.getMainHandItem();
        ItemStack off = this.getOffhandItem();
        boolean lanternHeld = HunterLantern.isLantern(off);

        if (!main.isEmpty()) setSheathedWeapon(main.copy(), 0);
        if (!off.isEmpty() && !lanternHeld) setSheathedWeapon(off.copy(), 1);

        this.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        if (!lanternHeld) this.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
    }

    public ItemStack getSheathedSidearm() {
        return this.sheathedWeapons.get(SIDEARM_SLOT);
    }

    public ItemStack getSheathedLantern() {
        return this.sheathedWeapons.get(LANTERN_SLOT);
    }

    public boolean raiseLantern() {
        ItemStack lantern = getSheathedLantern();
        ItemStack off = getOffhandItem();
        if (!HunterLantern.isLantern(lantern) || isCrucifix(off) || HunterLantern.isLantern(off)) return false;
        if (!off.isEmpty()) {
            if (!this.sheathedWeapons.get(OFFHAND_SLOT).isEmpty()) return false;
            this.sheathedWeapons.set(OFFHAND_SLOT, off.copy());
        }
        this.sheathedWeapons.set(LANTERN_SLOT, ItemStack.EMPTY);
        setItemInHand(InteractionHand.OFF_HAND, lantern);
        return true;
    }

    public void stowLantern() {
        ItemStack held = getOffhandItem();
        if (!HunterLantern.isLantern(held)) return;
        if (this.sheathedWeapons.get(LANTERN_SLOT).isEmpty()) this.sheathedWeapons.set(LANTERN_SLOT, held.copy());
        boolean weaponsDrawn = this.getBrain().hasMemoryValue(ModMemoryTypes.WEAPONS_UNSHEATHED.get());
        ItemStack off = weaponsDrawn ? this.sheathedWeapons.get(OFFHAND_SLOT) : ItemStack.EMPTY;
        if (weaponsDrawn) this.sheathedWeapons.set(OFFHAND_SLOT, ItemStack.EMPTY);
        setItemInHand(InteractionHand.OFF_HAND, off.copy());
    }

    public ItemStack getSheathedWeapon(int index) {
        return this.sheathedWeapons.get(index);
    }

    public void setSheathedWeapon(ItemStack item, int index) {
        this.sheathedWeapons.set(index, item);
        if (!this.level().isClientSide()) {
            reevaluateHunterClass();
        }
    }

    public boolean raiseSpyglass() {
        if (!getMainHandItem().isEmpty()) return false;
        setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.SPYGLASS));
        startUsingItem(InteractionHand.MAIN_HAND);
        playSound(SoundEvents.SPYGLASS_USE);
        return true;
    }

    public void lowerSpyglass() {
        if (!getMainHandItem().is(Items.SPYGLASS)) return;
        stopUsingItem();
        setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        playSound(SoundEvents.SPYGLASS_STOP_USING);
    }

    public boolean isUsingSpyglass() {
        return isUsingItem() && getItemInHand(getUsedItemHand()).is(Items.SPYGLASS);
    }

    public boolean takeOutFishingRod() {
        if (getMainHandItem().is(Items.FISHING_ROD)) return true;
        if (!getMainHandItem().isEmpty()) return false;
        setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.FISHING_ROD));
        return true;
    }

    public void putAwayFishingRod() {
        if (getMainHandItem().is(Items.FISHING_ROD)) setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
    }

    public float getFishingInterest() {
        return this.fishingInterest;
    }

    public float getJumpCaution() {
        return this.jumpCaution;
    }

    protected float calculateJumpCautionFactor() {
        float experience = Mth.clamp((getFactionLevel() - MIN_LEVEL) / (float) (MAX_LEVEL - MIN_LEVEL), 0.0F, 1.0F);
        return NOVICE_JUMP_CAUTION - VETERAN_JUMP_CAUTION_DROP * experience;
    }

    public void requestCrouch(HunterCrouch.Reason reason, int ticks) {
        this.crouch.request(reason, level().getGameTime() + ticks);
    }

    public void releaseCrouch(HunterCrouch.Reason reason) {
        this.crouch.release(reason);
    }

    private void updateCrouch() {
        boolean wanted = this.crouch.isRequested(level().getGameTime()) && !isInWater();
        if (wanted && getPose() == Pose.STANDING) {
            setPose(Pose.CROUCHING);
            setShiftKeyDown(true);
        } else if (!wanted && getPose() == Pose.CROUCHING && canStandUp()) {
            setPose(Pose.STANDING);
            setShiftKeyDown(false);
        }
    }

    public boolean holdPotion(ItemStack potion) {
        if (!getMainHandItem().isEmpty()) return false;
        setItemInHand(InteractionHand.MAIN_HAND, potion);
        return true;
    }

    public boolean isHoldingPotion() {
        ItemStack held = getMainHandItem();
        return held.has(DataComponents.POTION_CONTENTS) || held.is(ModItems.SPLASH_MILK_BOTTLE.get());
    }

    public boolean drinkPotion(ItemStack potion) {
        if (!getMainHandItem().isEmpty()) return false;
        setItemInHand(InteractionHand.MAIN_HAND, potion);
        startUsingItem(InteractionHand.MAIN_HAND);
        return true;
    }

    public void putAwayPotion() {
        ItemStack held = getMainHandItem();
        if (!held.has(DataComponents.POTION_CONTENTS) && !held.is(Items.GLASS_BOTTLE) && !held.is(Items.MILK_BUCKET) && !held.is(Items.BUCKET) && !held.is(ModItems.SPLASH_MILK_BOTTLE.get())) return;
        if (isUsingItem()) stopUsingItem();
        setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
    }

    public int getPotionCount() {
        return this.potions;
    }

    public boolean hasPotions() {
        return this.potions > 0;
    }

    public boolean isOutOfPotions() {
        return isAlchemistClass() && this.potions <= 0;
    }

    public boolean needsPotions() {
        return this.potions < MAX_POTIONS;
    }

    public void consumePotion() {
        if (this.potions > 0) this.potions--;
    }

    private void tickBrewing() {
        if (!needsPotions()) {
            this.brewProgress = 0.0F;
            return;
        }

        int ticksPerPotion = getBrain().hasMemoryValue(ModMemoryTypes.BREWING.get()) ? STATION_BREW_TICKS : FIELD_BREW_TICKS;
        this.brewProgress += 1.0F / ticksPerPotion;
        if (this.brewProgress < 1.0F) return;

        this.brewProgress -= 1.0F;
        this.potions++;
    }

    private static boolean isCrucifix(ItemStack stack) {
        return stack.getItem() instanceof CrucifixItem;
    }

    public ItemStack getSheathedCrucifix() {
        return this.sheathedWeapons.get(CRUCIFIX_SLOT);
    }

    public ItemStack raiseCrucifix() {
        ItemStack crucifix = getSheathedCrucifix();
        if (crucifix.isEmpty() || isCrucifix(getOffhandItem())) return ItemStack.EMPTY;
        this.lantern.lower();
        stowLantern();
        ItemStack off = getOffhandItem();
        if (!off.isEmpty()) {
            if (!this.sheathedWeapons.get(OFFHAND_SLOT).isEmpty()) return ItemStack.EMPTY;
            this.sheathedWeapons.set(OFFHAND_SLOT, off.copy());
        }

        lowerSpyglass();
        putAwayFishingRod();
        this.sheathedWeapons.set(CRUCIFIX_SLOT, ItemStack.EMPTY);
        setItemInHand(InteractionHand.OFF_HAND, crucifix);
        return crucifix;
    }

    public void lowerCrucifix() {
        ItemStack held = getOffhandItem();
        if (!isCrucifix(held) || !this.sheathedWeapons.get(CRUCIFIX_SLOT).isEmpty()) return;

        this.sheathedWeapons.set(CRUCIFIX_SLOT, held.copy());
        boolean weaponsDrawn = this.getBrain().hasMemoryValue(ModMemoryTypes.WEAPONS_UNSHEATHED.get());
        ItemStack off = weaponsDrawn ? this.sheathedWeapons.get(OFFHAND_SLOT) : ItemStack.EMPTY;
        if (weaponsDrawn) this.sheathedWeapons.set(OFFHAND_SLOT, ItemStack.EMPTY);
        setItemInHand(InteractionHand.OFF_HAND, off.copy());
    }

    private void stowMainHandCrucifix() {
        ItemStack held = getMainHandItem();
        if (!isCrucifix(held) || !this.sheathedWeapons.get(CRUCIFIX_SLOT).isEmpty()) return;

        this.sheathedWeapons.set(CRUCIFIX_SLOT, held.copy());
        boolean weaponsDrawn = this.getBrain().hasMemoryValue(ModMemoryTypes.WEAPONS_UNSHEATHED.get());
        ItemStack main = weaponsDrawn ? this.sheathedWeapons.get(0) : ItemStack.EMPTY;
        if (weaponsDrawn) this.sheathedWeapons.set(0, ItemStack.EMPTY);
        setItemInHand(InteractionHand.MAIN_HAND, main.copy());
    }

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource damageSource, float amount) {
        boolean wasHurt = super.hurtServer(level, damageSource, amount);
        if (wasHurt) this.hazards.onHurt(damageSource, level.getGameTime());
        if (wasHurt && damageSource.getEntity() instanceof Player player) HostilePlayers.onAttacked(level, this, player);
        if (wasHurt && damageSource.getEntity() instanceof LivingEntity entity) {
            HunterAi.wasHurtBy(level, this, entity);
        }
        if (wasHurt) {
            Entity attacker = damageSource.getEntity();
            Vec3 source = damageSource.getSourcePosition();
            if (attacker != this) this.gaze.onHurt(attacker, source);
            if (attacker != null && attacker != this) {
                this.gaze.notify(GazeInterest.of(GazeKind.EVENT, attacker), true);
            } else if (source != null) {
                this.gaze.notify(GazeInterest.at(GazeKind.EVENT, source), true);
            }
        }

        return wasHurt;
    }

    @Override
    public void die(DamageSource source) {
        lowerSpyglass();
        putAwayFishingRod();
        putAwayPotion();
        if (level() instanceof ServerLevel serverLevel) BrewingStations.release(serverLevel, this);
        boolean ominous = !this.dead && hasOminousBanner() && !this.villageCapture.isActive();
        boolean frozen = !this.dead && hasEffect(ModEffects.FREEZE);
        super.die(source);
        if (frozen && this.dead && source.getEntity() instanceof ServerPlayer player && Helper.isVampire(player)) {
            ModAdvancements.TRIGGER_VAMPIRE_ACTION.get().trigger(player, VampireActionCriterionTrigger.Action.KILL_FROZEN_HUNTER);
        }
        if (ominous && this.dead && level() instanceof ServerLevel serverLevel) {
            FactionBadOmenMobEffect.grantBadOmen(source.getEntity(), ModFactions.HUNTER);
            if (this.squad != null) this.squad.startBannerCooldown(serverLevel.getGameTime());
        }
    }

    @Override
    protected int getBaseExperienceReward(ServerLevel level) {
        this.xpReward = experienceReward();
        return super.getBaseExperienceReward(level);
    }

    protected int experienceReward() {
        float progress = (Math.min(getFactionLevel(), MAX_LEVEL) - MIN_LEVEL) / (float) (MAX_LEVEL - MIN_LEVEL);
        return MIN_EXPERIENCE + Math.round((MAX_EXPERIENCE - MIN_EXPERIENCE) * Mth.clamp(progress, 0.0F, 1.0F));
    }

    @Override
    protected void dropCustomDeathLoot(ServerLevel level, DamageSource source, boolean killedByPlayer) {
        if (hasBanner()) {
            ItemEntity banner = spawnAtLocation(level, removeBanner());
            if (banner != null && this.squad != null) this.squad.onBannerDropped(banner);
        }
    }

    public static ItemStack createSquadBanner(ServerLevel level) {
        VillageBanner banner = ModFactions.HUNTER.components().get(FactionDataComponents.VILLAGE_BANNER);
        return banner != null ? banner.createBanner(level.registryAccess()) : ItemStack.EMPTY;
    }

    public static boolean isBanner(ItemStack stack) {
        return stack.has(FactionDataComponents.IS_FACTION_BANNER);
    }

    public ItemStack getBanner() {
        return this.entityData.get(DATA_BANNER);
    }

    public boolean hasBanner() {
        return !getBanner().isEmpty();
    }

    public boolean hasOminousBanner() {
        return this.ominousBanner && hasBanner();
    }

    public void makeBannerOminous() {
        if (hasBanner()) this.ominousBanner = true;
    }

    public void equipBanner(ItemStack banner, boolean ominous) {
        if (banner.isEmpty()) return;
        this.entityData.set(DATA_BANNER, banner);
        this.ominousBanner = ominous;
    }

    public ItemStack removeBanner() {
        ItemStack banner = getBanner();
        this.entityData.set(DATA_BANNER, ItemStack.EMPTY);
        this.ominousBanner = false;
        return banner;
    }

    public boolean isWithinPickupReach(ItemEntity item) {
        return getBoundingBox().inflate(BANNER_PICKUP_REACH).intersects(item.getBoundingBox());
    }

    public void pickUpBanner(ItemEntity item) {
        ItemStack stack = item.getItem();
        if (!isBanner(stack) || hasBanner()) return;

        take(item, 1);
        ItemStack banner = stack.split(1);
        if (stack.isEmpty()) {
            item.discard();
        } else {
            item.setItem(stack);
        }
        equipBanner(banner, false);
    }

    public long getBannerCooldownUntil() {
        return this.bannerCooldownUntil;
    }

    public void setBannerCooldownUntil(long gameTime) {
        this.bannerCooldownUntil = gameTime;
    }

    @Override
    public void setChargingCrossbow(boolean chargingCrossbow) {
        this.entityData.set(DATA_IS_CHARGING_CROSSBOW, chargingCrossbow);
    }

    @Override
    public void onCrossbowAttackPerformed() {
        this.noActionTime = 0;
        this.entityData.set(DATA_CROSSBOW_SHOTS, (byte) (this.entityData.get(DATA_CROSSBOW_SHOTS) + 1));
    }

    @Override
    public void performRangedAttack(LivingEntity target, float velocity) {
        this.performCrossbowAttack(this, ARROW_VELOCITY);
        recordShotAt(target);
        this.gaze.followShot();
    }

    public void setShotPlan(Vec3 direction) {
        this.shotPlan = direction;
        this.shotPlanTime = this.level().getGameTime();
    }

    public @Nullable Vec3 getShotPlan() {
        return this.shotPlan != null && this.shotPlanTime == this.level().getGameTime() ? this.shotPlan : null;
    }

    public float getAimFocus(LivingEntity target) {
        if (target.getId() != this.focusTargetId) return 1.0F;
        return 1.0F - AIM_FOCUS_PER_SHOT * Math.min(this.focusShots, MAX_AIM_FOCUS_SHOTS);
    }

    private void recordShotAt(LivingEntity target) {
        if (target.getId() != this.focusTargetId) {
            this.focusTargetId = target.getId();
            this.focusShots = 0;
        }
        this.focusShots++;
    }

    @Override
    public ItemStack getProjectile(ItemStack weaponStack) {
        if (weaponStack.getItem() instanceof TechCrossbowItem tech) {
            ItemStack clip = new ItemStack(ModItems.QUARREL_CLIP.get());
            clip.set(ModDataComponents.CONTAINED_PROJECTILES.get(), new ItemStackTemplate(getQuarrelType(), tech.getMaxLoadedProjectiles()));
            return CommonHooks.getProjectile(this, weaponStack, clip);
        }
        if (weaponStack.getItem() instanceof CrossbowItem) {
            return CommonHooks.getProjectile(this, weaponStack, getQuarrelType().getDefaultInstance());
        }

        return super.getProjectile(weaponStack);
    }

    public Optional<HunterHat> getFixedHat() {
        return getData(ModAttachments.SUPPORTER).overrides().hat();
    }

    public ItemStack getVisibleHeadwear() {
        ItemStack head = getItemBySlot(EquipmentSlot.HEAD);
        if (!isMeleeClass()) return head;
        Optional<HunterHat> fixed = getFixedHat();
        if (fixed.isPresent()) {
            if (this.fixedHat == null || this.fixedHatKind != fixed.get()) {
                this.fixedHatKind = fixed.get();
                this.fixedHat = fixed.get().createStack();
            }
            return this.fixedHat;
        }
        if (!HunterEquipmentAssigner.hidesFace(head)) return head;
        if (this.visibleHat == null) this.visibleHat = HunterEquipmentAssigner.pickHat(RandomSource.create(getUUID().getLeastSignificantBits()));
        return this.visibleHat;
    }

    public ItemStack getQuarrel(ItemStack crossbow) {
        return crossbow.getItem() instanceof TechCrossbowItem ? getQuarrelType().getDefaultInstance() : getProjectile(crossbow);
    }

    public static int magazineSize(ItemStack crossbow) {
        return crossbow.getItem() instanceof TechCrossbowItem tech ? tech.getMaxLoadedProjectiles() : 1;
    }

    @Override
    public boolean canUseNonMeleeWeapon(ItemStack item) {
        return item.getItem() instanceof CrossbowItem;
    }

    public void setQuarrelType(Item quarrel) {
        this.entityData.set(DATA_QUARREL_TYPE_ID, quarrel.builtInRegistryHolder());
    }

    public Item getQuarrelType() {
        return this.entityData.get(DATA_QUARREL_TYPE_ID).value();
    }

    private void handleNaturalRegeneration(ServerLevel level) {
        if (level.getDifficulty() == Difficulty.PEACEFUL) return;
        if (isFighting()) return;
        if (!this.isAlive() || this.getMaxHealth() == this.getHealth()) return;
        if (this.hasEffect(MobEffects.HUNGER)) return;

        int regenDelay = switch (level.getDifficulty()) {
            case EASY -> 300;
            case HARD -> 80;
            default -> 180;
        };

        if (this.tickCount % regenDelay == 0) {
            this.heal(1.0F);
        }
    }

    public void reevaluateHunterClass() {
        boolean hasRangedWeapon = isRangedHunterWeapon(this.getMainHandItem()) || isRangedHunterWeapon(this.getOffhandItem()) || this.sheathedWeapons.stream().anyMatch(Hunter::isRangedHunterWeapon);

        HunterClassType currentClass = getHunterClass();
        if (currentClass == HunterClassType.ALCHEMIST) return;
        HunterClassType evaluatedClass = hasRangedWeapon ? HunterClassType.RANGED : HunterClassType.MELEE;

        if (currentClass != evaluatedClass) {
            setHunterClass(evaluatedClass);
            HunterAi.updateActivity(this);
        }
    }

    public static boolean isRangedHunterWeapon(ItemStack stack) {
        return stack.getItem() instanceof CrossbowItem;
    }

    @Override
    public void setItemSlot(EquipmentSlot slot, ItemStack stack, boolean insideTransaction) {
        super.setItemSlot(slot, stack, insideTransaction);
        if (!this.level().isClientSide()) {
            reevaluateHunterClass();
        }
    }

    public boolean isFighting() {
        return this.getBrain().isActive(Activity.FIGHT);
    }

    public boolean isRetreating() {
        return this.getBrain().isActive(Activity.AVOID);
    }

    public boolean isEvading() {
        return this.getBrain().isActive(ModActivities.HUNTER_EVADE.get());
    }

    public boolean isRelaxed() {
        return !isFighting() && !isRetreating() && !isEvading();
    }

    public boolean isWounded() {
        return this.getBrain().hasMemoryValue(ModMemoryTypes.WOUNDED.get());
    }

    public boolean isWithdrawing() {
        return this.getBrain().hasMemoryValue(ModMemoryTypes.SQUAD_WITHDRAW.get());
    }

    public boolean isMeleeClass() {
        return getHunterClass() == HunterClassType.MELEE;
    }

    public boolean isRangedClass() {
        return getHunterClass() == HunterClassType.RANGED;
    }

    public boolean isAlchemistClass() {
        return getHunterClass() == HunterClassType.ALCHEMIST;
    }
}
