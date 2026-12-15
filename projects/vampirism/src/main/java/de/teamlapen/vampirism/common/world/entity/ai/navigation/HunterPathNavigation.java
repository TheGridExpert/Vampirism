package de.teamlapen.vampirism.common.world.entity.ai.navigation;

import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import de.teamlapen.vampirism.common.world.entity.hunter.HunterCrouch;
import de.teamlapen.vampirism.common.world.entity.hunter.trace.HunterTrace;
import de.teamlapen.vampirism.common.world.entity.hunter.trace.TraceHistory;
import de.teamlapen.vampirism.common.world.entity.hunter.brain.HunterMoveControl;
import de.teamlapen.vampirism.common.world.entity.hunter.brain.LeapControl;
import de.teamlapen.vampirism.common.world.entity.hunter.brain.PassageControl;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.PatrolZone;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.PathNavigationRegion;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.pathfinder.PathFinder;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.pathfinder.PathfindingContext;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.EventHooks;
import org.jetbrains.annotations.NotNull;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;

public class HunterPathNavigation extends GroundPathNavigation {

    private static final int PROBE_RADIUS_OFFSET = 16;
    private static final int FLOOD_NODES = 2048;
    private static final int MAX_LADDER_WAIT = 100;
    private static final double LADDER_WAIT_DISTANCE = 2.5D;
    private static final double LADDER_COLUMN = 0.8D;
    private static final double LADDER_EXIT = 0.8D;
    private static final double BELOW_PATH_RISE = 1.3D;
    private static final double BELOW_PATH_DROP = 0.9D;
    private static final double BELOW_PATH_REACH = 2.5D;
    private static final int BELOW_PATH_TICKS = 20;
    private static final int AIRBORNE_SCAN_DEPTH = 4;
    private static final double MIN_PROGRESS = 2.0D;
    private static final double NEAR_TARGET_DISTANCE = 4.0D;
    private static final double LADDER_NODE_TOLERANCE = 0.25D;
    private static final double EDGE_NODE_TOLERANCE = 0.25D;
    private static final double FALL_TOLERANCE = 0.5D;
    private static final double LEAP_TAKEOFF_RANGE = 1.0D;
    private static final double LEAP_HEIGHT_TOLERANCE = 0.5D;
    private static final double UNEVEN_FLOOR_TOLERANCE = 0.55D;
    private static final int LEAP_CORRIDOR_HEIGHT = 3;
    private static final double LEAP_CORRIDOR_RADIUS = 1.0D;
    private static final double LEAP_CORRIDOR_RUN_UP = 3.3D;
    private static final int MAX_SKIP_NODES = 10;
    private static final int SMOOTH_INTERVAL = 5;
    private static final int WEDGED_TICKS = 10;
    private static final double WEDGED_STEP = 0.04D;
    private static final int UNWEDGE_TICKS = 60;
    private static final double STRAIGHT_SAMPLE_STEP = 0.3D;
    private static final double STRAIGHT_HEIGHT_TOLERANCE = 0.5D;
    private static final long FAILED_LEAP_MEMORY = 1200L;
    private static final long REFUSED_LEAP_MEMORY = 2400L;
    private static final long ABORTED_LEAP_MEMORY = 600L;
    private static final long CONTESTED_PASSAGE_MEMORY = 1200L;
    private static final long TREACHEROUS_PASSAGE_MEMORY = 2400L;
    private static final int PASSAGE_ROUTE_RADIUS = 2;
    private static final double WEB_REACH = 4.5D;
    private static final int WEB_LOOKAHEAD = 3;
    private static final int WEB_CUT_TICKS = 10;
    private static final int WEB_SWING_INTERVAL = 4;
    private static final double WEB_SAMPLE_STEP = 0.5D;
    private static final double WEB_BODY_MARGIN = 0.05D;
    private static final double BRACE_DROP = 4.0D;
    private static final double BRACE_DISTANCE_SQR = 1.5D * 1.5D;
    private static final int BRACE_TICKS = 30;
    private static final int BRACE_JITTER = 10;
    private static final int FUTILE_GRACE = 2;
    private static final int FUTILE_BASE_BACKOFF = 20;
    private static final int FUTILE_MAX_BACKOFF = 400;
    private static final double FUTILE_TARGET_RADIUS_SQR = 3.0D * 3.0D;
    private static final double FUTILE_RESET_RADIUS_SQR = 24.0D * 24.0D;
    private static final int MAX_FUTILE_SEARCHES = 8;

    private HunterPathFinder probeFinder;
    private @Nullable Path dropPath;
    private ThreatField pendingField = ThreatField.EMPTY;
    private ThreatField pathField = ThreatField.EMPTY;
    private int lastSmoothIndex = -1;
    private int nextSmoothTick;
    private int wedgedTicks;
    private int unwedgeUntil;
    private String followMode = "idle";
    private int lastReachRange;
    private @Nullable BlockPos web;
    private int webProgress;
    private long bracedDrop = Long.MIN_VALUE;
    private long braceUntil;
    private final List<FutileSearch> futileSearches = new ArrayList<>();
    private boolean lastSearchSkipped;
    private int ladderWait;
    private long ladderPatienceUntil;
    private int belowPathTicks;

    public HunterPathNavigation(Mob mob, Level level) {
        super(mob, level);
    }

    @Override
    protected @NotNull PathFinder createPathFinder(int pMaxVisitedNodes) {
        HunterNodeEvaluator evaluator = new HunterNodeEvaluator();
        evaluator.setCanPassDoors(true);
        this.nodeEvaluator = evaluator;
        this.probeFinder = new HunterPathFinder(evaluator, pMaxVisitedNodes);
        return this.probeFinder;
    }

    public void rememberFailedLeap(BlockPos from, BlockPos to) {
        long gameTime = this.level.getGameTime();
        ((HunterNodeEvaluator) this.nodeEvaluator).blockLeap(from, to, HunterNodeEvaluator.LeapBlock.FAILED, gameTime + FAILED_LEAP_MEMORY, gameTime);
        traceNote("LEAP", "leap " + from.toShortString() + " -> " + to.toShortString() + " blocked as failed for " + FAILED_LEAP_MEMORY + "t");
    }

    public void rememberRefusedLeap(BlockPos from, BlockPos to) {
        long gameTime = this.level.getGameTime();
        ((HunterNodeEvaluator) this.nodeEvaluator).blockLeap(from, to, HunterNodeEvaluator.LeapBlock.REFUSED, gameTime + REFUSED_LEAP_MEMORY, gameTime);
        traceNote("LEAP", "leap " + from.toShortString() + " -> " + to.toShortString() + " blocked as refused for " + REFUSED_LEAP_MEMORY + "t");
    }

    public void rememberAbortedLeap(BlockPos from, BlockPos to) {
        long gameTime = this.level.getGameTime();
        ((HunterNodeEvaluator) this.nodeEvaluator).blockLeap(from, to, HunterNodeEvaluator.LeapBlock.ABORTED, gameTime + ABORTED_LEAP_MEMORY, gameTime);
        traceNote("LEAP", "leap " + from.toShortString() + " -> " + to.toShortString() + " blocked as aborted for " + ABORTED_LEAP_MEMORY + "t");
    }

    public boolean isDroppingIntoWater(int x, int z) {
        if (this.path == null || this.path.isDone()) return false;
        Node next = this.path.getNextNode();
        return next.x == x && next.z == z && isDropIntoWater(next);
    }

    private boolean isDropIntoWater(Node node) {
        return node.y < this.mob.getY() - 1.0D && isWater(node.x, node.y, node.z);
    }

    public List<HunterNodeEvaluator.BlockedLeapEntry> getBlockedLeaps() {
        return ((HunterNodeEvaluator) this.nodeEvaluator).getBlockedLeaps(this.level.getGameTime());
    }

    public List<HunterNodeEvaluator.DoubtedPassage> getDoubtedPassages() {
        return ((HunterNodeEvaluator) this.nodeEvaluator).getDoubtedPassages(this.level.getGameTime());
    }

    public void distrustPassage(BlockPos pos) {
        long gameTime = this.level.getGameTime();
        ((HunterNodeEvaluator) this.nodeEvaluator).doubtPassage(pos, HunterNodeEvaluator.PassageDoubt.TREACHEROUS, gameTime + TREACHEROUS_PASSAGE_MEMORY, gameTime);
        traceNote("PASSAGE", "passage " + pos.toShortString() + " distrusted as treacherous for " + TREACHEROUS_PASSAGE_MEMORY + "t");
        if (passesNear(pos)) recomputePath();
    }

    public boolean rerouteAround(BlockPos passage) {
        if (this.path == null || this.path.isDone()) return false;
        long gameTime = this.level.getGameTime();
        HunterNodeEvaluator evaluator = (HunterNodeEvaluator) this.nodeEvaluator;
        evaluator.doubtPassage(passage, HunterNodeEvaluator.PassageDoubt.CONTESTED, gameTime + CONTESTED_PASSAGE_MEMORY, gameTime);
        traceNote("PASSAGE", "passage " + passage.toShortString() + " contested, trying a route around it");
        Path current = this.path;
        this.path = null;
        Path alternative = createPath(current.getTarget(), this.lastReachRange);
        this.path = current;
        if (alternative != null && (alternative.canReach() || !current.canReach()) && moveTo(alternative, this.speedModifier)) return true;
        evaluator.forgetContest(passage);
        return false;
    }

    private void traceNote(String category, String text) {
        HunterTrace trace = HunterTrace.of(this.mob);
        if (trace != null) trace.note(category, text);
    }

    private boolean passesNear(BlockPos pos) {
        if (this.path == null || this.path.isDone()) return false;
        for (int i = this.path.getNextNodeIndex(); i < this.path.getNodeCount(); i++) {
            if (this.path.getNode(i).asBlockPos().distManhattan(pos) <= PASSAGE_ROUTE_RADIUS) return true;
        }
        return false;
    }

    private boolean holdForPassage() {
        if (!(this.mob.getMoveControl() instanceof HunterMoveControl control) || isOnLadder()) return false;
        PassageControl passages = control.getPassages();
        if (!passages.holds(this.path)) return false;
        this.followMode = "passage, " + passages.phaseName();
        holdStuckDetection();
        return true;
    }

    private boolean holdForLadder() {
        if (!(this.mob.getMoveControl() instanceof HunterMoveControl control) || isOnLadder() || !this.mob.onGround()) return resetLadderWait();
        if (this.mob instanceof Hunter hunter && (hunter.isRetreating() || hunter.isEvading())) return resetLadderWait();
        int start = findLadderStart();
        if (start < 0 || this.level.getGameTime() < this.ladderPatienceUntil || !isLadderBusy(start)) return resetLadderWait();
        this.ladderWait++;
        if (this.ladderWait >= MAX_LADDER_WAIT) {
            this.ladderPatienceUntil = this.level.getGameTime() + MAX_LADDER_WAIT;
            return resetLadderWait();
        }
        this.followMode = "waiting for ladder";
        control.pause(1);
        holdStuckDetection();
        return true;
    }

    private boolean resetLadderWait() {
        this.ladderWait = 0;
        return false;
    }

    private int findLadderStart() {
        int index = this.path.getNextNodeIndex();
        int last = Math.min(this.path.getNodeCount() - 1, index + 1);
        for (int i = index; i <= last; i++) {
            Node node = this.path.getNode(i);
            if (!isLadder(node.asBlockPos())) continue;
            double dx = node.x + 0.5D - this.mob.getX();
            double dz = node.z + 0.5D - this.mob.getZ();
            return dx * dx + dz * dz <= LADDER_WAIT_DISTANCE * LADDER_WAIT_DISTANCE ? i : -1;
        }
        return -1;
    }

    private boolean isLadderBusy(int start) {
        Node bottom = this.path.getNode(start);
        int end = start;
        while (end + 1 < this.path.getNodeCount() && isLadder(this.path.getNode(end + 1).asBlockPos()) && this.path.getNode(end + 1).x == bottom.x && this.path.getNode(end + 1).z == bottom.z) {
            end++;
        }
        Node top = this.path.getNode(end);
        @Nullable Node exit = end + 1 < this.path.getNodeCount() ? this.path.getNode(end + 1) : null;
        AABB area = new AABB(bottom.x - 1, Math.min(bottom.y, top.y) - 1, bottom.z - 1, bottom.x + 2, Math.max(bottom.y, top.y) + 3, bottom.z + 2);
        if (exit != null) area = area.minmax(new AABB(exit.asBlockPos()).inflate(1.0D));
        for (Hunter other : this.level.getEntitiesOfClass(Hunter.class, area, other -> other != this.mob && other.isAlive())) {
            if (other.onClimbable() && Math.abs(other.getX() - bottom.x - 0.5D) < LADDER_COLUMN && Math.abs(other.getZ() - bottom.z - 0.5D) < LADDER_COLUMN) return true;
            if (exit != null && Math.abs(other.getX() - exit.x - 0.5D) < LADDER_EXIT && Math.abs(other.getZ() - exit.z - 0.5D) < LADDER_EXIT && Math.abs(other.getY() - exit.y) < 1.0D) return true;
        }
        return false;
    }

    private void checkBelowPath() {
        if (this.path == null || this.path.isDone() || !this.mob.onGround() || isOnLadder()) {
            this.belowPathTicks = 0;
            return;
        }
        int index = this.path.getNextNodeIndex();
        if (index <= 0 || index >= this.path.getNodeCount()) {
            this.belowPathTicks = 0;
            return;
        }
        Node previous = this.path.getNode(index - 1);
        Node next = this.path.getNode(index);
        double dx = next.x + 0.5D - this.mob.getX();
        double dz = next.z + 0.5D - this.mob.getZ();
        boolean below = next.y - this.mob.getY() > BELOW_PATH_RISE && previous.y - this.mob.getY() > BELOW_PATH_DROP && dx * dx + dz * dz <= BELOW_PATH_REACH * BELOW_PATH_REACH
                && !HunterNodeEvaluator.isLeap(previous, next) && !isLadder(next.asBlockPos()) && !isLadder(next.asBlockPos().below());
        if (!below) {
            this.belowPathTicks = 0;
            return;
        }
        this.belowPathTicks++;
        if (this.belowPathTicks < BELOW_PATH_TICKS) return;
        this.belowPathTicks = 0;
        traceNote("PATH", "fell below the path (next node " + next.asBlockPos().toShortString() + "), recomputing");
        recomputePath();
    }

    private boolean moveToPath(@Nullable Path newPath, double speedModifier) {
        boolean moving = super.moveTo(newPath, speedModifier);
        if (moving && this.mob.getMoveControl() instanceof HunterMoveControl control) {
            LeapControl.Leap leap = control.getCurrentLeap();
            if (leap != null) resumeLeap(leap);
        }
        return moving;
    }

    private void resumeLeap(LeapControl.Leap leap) {
        for (int i = 1; i < this.path.getNodeCount(); i++) {
            if (this.path.getNode(i - 1).asBlockPos().equals(leap.from()) && this.path.getNode(i).asBlockPos().equals(leap.to())) {
                this.path.setNextNodeIndex(i);
                return;
            }
        }
    }

    @Override
    protected @NotNull Vec3 getTempMobPos() {
        return this.mob.isUnderWater() ? this.mob.position() : super.getTempMobPos();
    }

    @Override
    protected boolean canUpdatePath() {
        return super.canUpdatePath() || isOnLadder();
    }

    public boolean canPlanFromHere() {
        return canUpdatePath();
    }

    public boolean isFollowingDropPath() {
        return this.path != null && this.path == this.dropPath;
    }

    @Override
    public void tick() {
        if (!isDone() && hasFallenUnexpectedly()) stop();
        if (isDone()) {
            resetWeb();
            this.followMode = "idle";
        } else if (!canUpdatePath()) {
            this.followMode = "airborne";
            clearWebs(true);
        } else {
            checkBelowPath();
        }
        super.tick();
    }

    public String getFollowMode() {
        return this.followMode;
    }

    private boolean hasFallenUnexpectedly() {
        if (this.mob.onGround() || this.mob.onClimbable() || this.mob.isInLiquid() || isFollowingDropPath() || isLeaping()) return false;
        if (this.path != null && !this.path.isDone() && isDropIntoWater(this.path.getNextNode())) return false;
        return this.mob.fallDistance > this.mob.getMaxFallDistance() + FALL_TOLERANCE;
    }

    private boolean isLeaping() {
        return this.mob.getMoveControl() instanceof HunterMoveControl control && control.isLeaping();
    }

    @Override
    protected void followThePath() {
        if (this.path == null) return;
        if (clearWebs(false)) return;
        if (holdForPassage()) return;
        if (holdForLadder()) return;
        if (braceForDrop()) return;
        LeapStep leap = findLeapStep();
        boolean ladderTakeoff = leap != null && leap.atTakeoff() && isLadder(leap.takeoff().asBlockPos());
        if (isOnLadder() && !ladderTakeoff) {
            this.followMode = "ladder";
            followLadder();
        } else if (leap != null) {
            this.followMode = leap.atTakeoff() ? "leap" : "leap, approaching";
            followLeap(leap);
        } else if (isNearDrop()) {
            this.followMode = "precise, near drop";
            followPrecisely();
        } else if (isApproachingEnd()) {
            this.followMode = "precise, last node";
            followPrecisely();
        } else if (isUnwedging()) {
            this.followMode = "precise, unwedging";
            followPrecisely();
        } else {
            this.followMode = "walk";
            super.followThePath();
            if (this.path != null && !this.path.isDone()) skipToFarthestReachableNode();
        }
    }

    public static boolean isWeb(BlockGetter level, BlockPos pos) {
        return level.getBlockState(pos).is(Blocks.COBWEB);
    }

    public static boolean canCutWebs(Mob mob) {
        return mob instanceof Hunter && mob.level() instanceof ServerLevel level && EventHooks.canEntityGrief(level, mob);
    }

    private boolean clearWebs(boolean bodyOnly) {
        if (!(this.level instanceof ServerLevel serverLevel) || !canCutWebs(this.mob) || !(this.mob.getMoveControl() instanceof HunterMoveControl control)) {
            resetWeb();
            return false;
        }
        boolean leaping = control.isLeapInProgress();
        if (this.web == null || !isWeb(this.level, this.web) || !isInWebReach(this.web)) {
            resetWeb();
            this.web = findBodyWeb();
            if (this.web == null && !bodyOnly && !leaping) this.web = findPathWeb();
            if (this.web == null) return false;
        }

        this.followMode = "cutting web";
        boolean drawing = false;
        if (this.mob instanceof Hunter hunter) {
            if (hunter.isMeleeClass()) {
                hunter.keepWeaponsReady();
            } else {
                hunter.drawSidearm();
                drawing = !hunter.isSidearmReady();
            }
        }
        if (!leaping) control.pause(1);
        holdStuckDetection();
        Vec3 center = Vec3.atCenterOf(this.web);
        this.mob.getLookControl().setLookAt(center.x, center.y, center.z);
        if (drawing) {
            this.followMode = "cutting web, drawing knife";
            return true;
        }
        if (this.webProgress % WEB_SWING_INTERVAL == 0) this.mob.swing(InteractionHand.MAIN_HAND);
        this.webProgress++;
        if (this.webProgress < WEB_CUT_TICKS) {
            serverLevel.destroyBlockProgress(this.mob.getId(), this.web, this.webProgress * 10 / WEB_CUT_TICKS);
            return true;
        }
        serverLevel.destroyBlockProgress(this.mob.getId(), this.web, -1);
        serverLevel.destroyBlock(this.web, false, this.mob);
        this.web = null;
        this.webProgress = 0;
        return true;
    }

    private void resetWeb() {
        if (this.web != null && this.level instanceof ServerLevel serverLevel) serverLevel.destroyBlockProgress(this.mob.getId(), this.web, -1);
        this.web = null;
        this.webProgress = 0;
    }

    private @Nullable BlockPos findBodyWeb() {
        AABB body = this.mob.getBoundingBox().inflate(WEB_BODY_MARGIN);
        for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(body.minX, body.minY, body.minZ), BlockPos.containing(body.maxX, body.maxY, body.maxZ))) {
            if (isWeb(this.level, pos)) return pos.immutable();
        }
        return null;
    }

    private @Nullable BlockPos findPathWeb() {
        if (this.path == null) return null;
        int index = this.path.getNextNodeIndex();
        int last = Math.min(this.path.getNodeCount() - 1, index + WEB_LOOKAHEAD);
        for (int i = Math.max(0, index - 1); i <= last; i++) {
            Node node = this.path.getNode(i);
            if (i > 0 && HunterNodeEvaluator.isLeap(this.path.getNode(i - 1), node)) {
                BlockPos web = findCorridorWeb(this.path.getNode(i - 1), node);
                if (web != null) return isInWebReach(web) ? web : null;
            }
            for (int dy = 0; dy <= 1; dy++) {
                BlockPos pos = new BlockPos(node.x, node.y + dy, node.z);
                if (isWeb(this.level, pos)) return isInWebReach(pos) ? pos : null;
            }
        }
        return null;
    }

    private @Nullable BlockPos findCorridorWeb(Node from, Node to) {
        double dx = to.x - from.x;
        double dz = to.z - from.z;
        int samples = Math.max(1, Mth.ceil(Math.sqrt(dx * dx + dz * dz) / WEB_SAMPLE_STEP));
        int minY = Math.min(from.y, to.y);
        int maxY = Math.max(from.y, to.y) + LEAP_CORRIDOR_HEIGHT;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int s = 0; s <= samples; s++) {
            double t = (double) s / samples;
            int x = Mth.floor(from.x + 0.5D + dx * t);
            int z = Mth.floor(from.z + 0.5D + dz * t);
            for (int y = minY; y <= maxY; y++) {
                if (isWeb(this.level, cursor.set(x, y, z))) return cursor.immutable();
            }
        }
        return null;
    }

    private boolean isInWebReach(BlockPos pos) {
        return this.mob.getEyePosition().distanceToSqr(Vec3.atCenterOf(pos)) <= WEB_REACH * WEB_REACH;
    }

    private void skipToFarthestReachableNode() {
        if (!this.mob.onGround() && !this.mob.isInWater()) return;
        int index = this.path.getNextNodeIndex();
        if (index == this.lastSmoothIndex && this.tick < this.nextSmoothTick) return;
        this.nextSmoothTick = this.tick + SMOOTH_INTERVAL;

        int last = Math.min(this.path.getNodeCount() - 1, index + MAX_SKIP_NODES);
        Vec3 from = this.mob.position();
        PathfindingContext context = new PathfindingContext(this.level, this.mob);
        int best = index;
        for (int i = index + 1; i <= last; i++) {
            Node node = this.path.getNode(i);
            if (!isSmoothStep(this.path.getNode(i - 1), node) || !canMoveStraight(context, from, node)) break;
            best = i;
        }
        if (best > index) {
            this.path.setNextNodeIndex(best);
            this.followMode = "walk, skipped " + (best - index);
        }
        this.lastSmoothIndex = best;
    }

    private boolean isUnwedging() {
        if (this.tick < this.unwedgeUntil) return true;
        double dx = this.mob.getX() - this.mob.xo;
        double dz = this.mob.getZ() - this.mob.zo;
        boolean wedged = this.mob.horizontalCollision && this.mob.onGround() && dx * dx + dz * dz < WEDGED_STEP * WEDGED_STEP;
        this.wedgedTicks = wedged ? this.wedgedTicks + 1 : 0;
        if (this.wedgedTicks < WEDGED_TICKS) return false;
        this.wedgedTicks = 0;
        rewindToNearestNode();
        this.unwedgeUntil = this.tick + UNWEDGE_TICKS;
        return true;
    }

    private void rewindToNearestNode() {
        int index = this.path.getNextNodeIndex();
        PathfindingContext context = new PathfindingContext(this.level, this.mob);
        Vec3 from = this.mob.position();
        int nearest = index;
        int straight = -1;
        double nearestDistance = Double.MAX_VALUE;
        double straightDistance = Double.MAX_VALUE;
        for (int i = Math.max(0, index - MAX_SKIP_NODES); i <= index; i++) {
            Node node = this.path.getNode(i);
            double distance = from.distanceToSqr(node.x + 0.5D, from.y, node.z + 0.5D);
            if (distance < nearestDistance) {
                nearestDistance = distance;
                nearest = i;
            }
            if (distance < straightDistance && canMoveStraight(context, from, node)) {
                straightDistance = distance;
                straight = i;
            }
        }
        int target = straight >= 0 ? straight : nearest;
        this.path.setNextNodeIndex(target);
        traceNote("PATH", "wedged against a wall at node " + index + ", back to node " + target + " and following precisely for " + UNWEDGE_TICKS + "t");
    }

    private boolean isSmoothStep(Node previous, Node node) {
        if (HunterNodeEvaluator.isLeap(previous, node) || isLadder(node.asBlockPos())) return false;
        if (isPassageCell(previous) || isPassageCell(node)) return false;
        if (node.type == PathType.WATER) return previous.type == PathType.WATER;
        return node.type == PathType.WALKABLE && previous.type == PathType.WALKABLE && node.y == previous.y;
    }

    private boolean isPassageCell(Node node) {
        if (!PassageNode.flipsOf(node).isEmpty()) return true;
        BlockPos pos = node.asBlockPos();
        return Passages.isPassage(this.level.getBlockState(pos)) || Passages.isPassage(this.level.getBlockState(pos.above()));
    }

    private boolean canMoveStraight(PathfindingContext context, Vec3 from, Node node) {
        boolean swimming = node.type == PathType.WATER;
        if (!swimming && Math.abs(from.y - node.y) >= STRAIGHT_HEIGHT_TOLERANCE) return false;

        Vec3 to = swimming ? new Vec3(node.x + 0.5D, isWater(node.x, node.y + 1, node.z) ? node.y : from.y, node.z + 0.5D) : Vec3.atBottomCenterOf(node.asBlockPos());
        double distance = swimming ? from.distanceTo(to) : Math.sqrt(from.distanceToSqr(to.x, from.y, to.z));
        int samples = Math.max(1, Mth.ceil(distance / STRAIGHT_SAMPLE_STEP));
        double halfWidth = this.mob.getBbWidth() / 2.0D;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int s = 1; s <= samples; s++) {
            Vec3 point = from.lerp(to, (double) s / samples);
            for (int corner = 0; corner < 4; corner++) {
                int x = Mth.floor(point.x + ((corner & 1) == 0 ? -halfWidth : halfWidth));
                int z = Mth.floor(point.z + ((corner & 2) == 0 ? -halfWidth : halfWidth));
                if (swimming ? !isSwimmable(x, point.y, z) : !isWalkable(x, node.y, z)) return false;
            }
            if (!swimming && !isCheapGround(context, cursor.set(Mth.floor(point.x), node.y, Mth.floor(point.z)), node)) return false;
        }
        return true;
    }

    private boolean isWalkable(int x, int y, int z) {
        return isOpen(x, y, z) && isOpen(x, y + 1, z) && !isOpen(x, y - 1, z) && !isWeb(this.level, new BlockPos(x, y, z)) && !isWeb(this.level, new BlockPos(x, y + 1, z));
    }

    private boolean isSwimmable(int x, double y, int z) {
        int feet = Mth.floor(y);
        int head = Mth.floor(y + this.mob.getBbHeight() - 0.01D);
        if (!isWater(x, feet, z)) return false;
        for (int cell = feet; cell <= head; cell++) {
            if (!isOpen(x, cell, z)) return false;
        }
        return true;
    }

    private boolean isCheapGround(PathfindingContext context, BlockPos.MutableBlockPos pos, Node node) {
        PathType type = WalkNodeEvaluator.getPathTypeStatic(context, pos);
        if (type == PathType.WATER) return isWater(node.x, node.y, node.z);
        return type == PathType.WALKABLE || type == PathType.WATER_BORDER;
    }

    private boolean isOpen(int x, int y, int z) {
        BlockPos pos = new BlockPos(x, y, z);
        return this.level.getBlockState(pos).getCollisionShape(this.level, pos).isEmpty();
    }

    private boolean isWater(int x, int y, int z) {
        return this.level.getFluidState(new BlockPos(x, y, z)).is(FluidTags.WATER);
    }

    private boolean isLadder(BlockPos pos) {
        return this.level.getBlockState(pos).getBlock() instanceof LadderBlock;
    }

    private @Nullable LeapStep findLeapStep() {
        int index = this.path.getNextNodeIndex();
        int count = this.path.getNodeCount();
        if (index > 0 && index < count && HunterNodeEvaluator.isLeap(this.path.getNode(index - 1), this.path.getNode(index))) {
            return new LeapStep(this.path.getNode(index - 1), this.path.getNode(index), index, true);
        }
        if (index + 1 < count && HunterNodeEvaluator.isLeap(this.path.getNode(index), this.path.getNode(index + 1))) {
            return new LeapStep(this.path.getNode(index), this.path.getNode(index + 1), index + 1, false);
        }
        return null;
    }

    private boolean isApproachingEnd() {
        return this.path.getNextNodeIndex() == this.path.getNodeCount() - 1;
    }

    private void followLeap(LeapStep leap) {
        double reach = 0.5D + this.mob.getBbWidth() / 2.0D;
        if (hasReachedLanding(leap.landing(), reach)) {
            this.path.setNextNodeIndex(leap.landingIndex() + 1);
            this.doStuckDetection(this.getTempMobPos());
            return;
        }
        BlockPos from = leap.takeoff().asBlockPos();
        BlockPos to = leap.landing().asBlockPos();
        if (hasUnmetFlips(leap.landing())) {
            if (!leap.atTakeoff()) {
                this.followMode = "leap, approaching to flip";
                followPrecisely();
                return;
            }
            rememberAbortedLeap(from, to);
            stop();
            return;
        }
        boolean standing = this.mob.onGround() || (this.mob.onClimbable() && isLadder(from));
        if (!standing || !(this.mob.getMoveControl() instanceof HunterMoveControl control)) {
            stop();
            return;
        }
        boolean inProgress = control.isLeapInProgress(from, to);
        if (!inProgress && leap.atTakeoff() && !isOver(leap.takeoff(), LEAP_TAKEOFF_RANGE)) {
            stop();
            return;
        }
        control.leap(from, to);
        if (inProgress) {
            holdStuckDetection();
        } else {
            this.doStuckDetection(this.getTempMobPos());
        }
    }

    private boolean hasUnmetFlips(Node node) {
        for (PassageNode.Flip flip : PassageNode.flipsOf(node)) {
            BlockState state = this.level.getBlockState(flip.pos());
            if (Passages.isPassage(state) && Passages.isOpen(state) != flip.open()) return true;
        }
        return false;
    }

    private void holdStuckDetection() {
        this.lastStuckCheck = this.tick;
        this.lastStuckCheckPos = this.getTempMobPos();
        this.lastTimeoutCheck = this.level.getGameTime();
    }

    private boolean isOver(Node node, double reach) {
        if (!isAbove(node, reach)) return false;
        double floor = BlockProfiles.floorLevel(this.level, node.asBlockPos());
        return this.mob.getY() > floor - UNEVEN_FLOOR_TOLERANCE && this.mob.getY() < floor + LEAP_HEIGHT_TOLERANCE;
    }

    @Override
    public boolean shouldRecomputePath(@NotNull BlockPos pos) {
        if (this.mob instanceof Hunter hunter && hunter.getSquad() != null) hunter.getSquad().unreachable().onBlockChanged(pos, this.level.getGameTime());
        ReachCache.of(this.level).blockChanged(pos, this.level.getGameTime());
        forgetFutileSearches(pos);
        if (super.shouldRecomputePath(pos)) {
            traceNote("PATH", "block change at " + pos.toShortString() + " (" + this.level.getBlockState(pos).getBlock().getName().getString() + ") near the path, recomputing");
            return true;
        }
        if (this.path == null || this.path.isDone()) return false;
        for (int i = Math.max(1, this.path.getNextNodeIndex()); i < this.path.getNodeCount(); i++) {
            Node from = this.path.getNode(i - 1);
            Node to = this.path.getNode(i);
            if (HunterNodeEvaluator.isLeap(from, to) && isInLeapCorridor(pos, from, to)) {
                traceNote("PATH", "block change at " + pos.toShortString() + " in the corridor of leap " + from.asBlockPos().toShortString() + " -> " + to.asBlockPos().toShortString() + ", recomputing");
                return true;
            }
        }
        return false;
    }

    private static boolean isInLeapCorridor(BlockPos pos, Node from, Node to) {
        if (pos.getY() < Math.min(from.y, to.y) - 1 || pos.getY() > Math.max(from.y, to.y) + LEAP_CORRIDOR_HEIGHT) return false;
        double lineX = to.x - from.x;
        double lineZ = to.z - from.z;
        double length = Math.sqrt(lineX * lineX + lineZ * lineZ);
        double dirX = lineX / length;
        double dirZ = lineZ / length;
        double offsetX = pos.getX() - from.x;
        double offsetZ = pos.getZ() - from.z;
        double along = Mth.clamp(offsetX * dirX + offsetZ * dirZ, -LEAP_CORRIDOR_RUN_UP, length);
        double sideX = offsetX - dirX * along;
        double sideZ = offsetZ - dirZ * along;
        return sideX * sideX + sideZ * sideZ <= LEAP_CORRIDOR_RADIUS * LEAP_CORRIDOR_RADIUS;
    }

    private boolean isAbove(Node node, double reach) {
        return Math.abs(this.mob.getX() - (node.x + 0.5D)) <= reach && Math.abs(this.mob.getZ() - (node.z + 0.5D)) <= reach;
    }

    private boolean hasReachedLanding(Node landing, double reach) {
        if (isOver(landing, reach)) return true;
        if (isLadder(landing.asBlockPos())) {
            return this.mob.onClimbable() && this.mob.getBlockX() == landing.x && this.mob.getBlockZ() == landing.z && Math.abs(this.mob.getBlockY() - landing.y) <= 1;
        }
        return this.mob.isInWater() && isWater(landing.x, landing.y, landing.z) && isAbove(landing, reach);
    }

    private void followLadder() {
        BlockPos feet = this.mob.blockPosition();
        while (!this.path.isDone()) {
            Node next = this.path.getNextNode();
            boolean inColumn = next.x == feet.getX() && next.z == feet.getZ();
            if (!inColumn || Math.abs(this.mob.getY() - next.y) >= LADDER_NODE_TOLERANCE) break;
            this.path.advance();
        }
        this.doStuckDetection(this.getTempMobPos());
    }

    private void followPrecisely() {
        Vec3 mobPos = this.getTempMobPos();
        Node next = this.path.getNextNode();
        if (isOwnCell(next) && isStepUpAfter(next)) {
            this.path.advance();
            next = this.path.getNextNode();
        }
        double dx = Math.abs(this.mob.getX() - (next.x + 0.5D));
        double dz = Math.abs(this.mob.getZ() - (next.z + 0.5D));
        if (dx <= EDGE_NODE_TOLERANCE && dz <= EDGE_NODE_TOLERANCE && Math.abs(this.mob.getY() - next.y) < 1.0D) {
            this.path.advance();
        }
        this.doStuckDetection(mobPos);
    }

    private boolean isOwnCell(Node node) {
        return node.x == this.mob.getBlockX() && node.y == this.mob.getBlockY() && node.z == this.mob.getBlockZ();
    }

    private boolean isStepUpAfter(Node node) {
        int index = this.path.getNextNodeIndex() + 1;
        if (index >= this.path.getNodeCount()) return false;
        Node after = this.path.getNode(index);
        return after.y == node.y + 1 && Math.abs(after.x - node.x) + Math.abs(after.z - node.z) == 1;
    }

    private boolean braceForDrop() {
        if (!isFollowingDropPath() || !(this.mob instanceof Hunter hunter) || !this.mob.onGround()) return false;
        Node next = this.path.getNextNode();
        if (this.mob.getY() - next.y < BRACE_DROP) return false;
        long now = this.level.getGameTime();
        long key = next.asBlockPos().asLong();
        if (this.bracedDrop != key) {
            double dx = next.x + 0.5D - this.mob.getX();
            double dz = next.z + 0.5D - this.mob.getZ();
            if (dx * dx + dz * dz > BRACE_DISTANCE_SQR) return false;
            int ticks = Math.round(BRACE_TICKS * hunter.getJumpCaution()) + hunter.getRandom().nextInt(BRACE_JITTER + 1);
            this.bracedDrop = key;
            this.braceUntil = now + ticks;
            hunter.requestCrouch(HunterCrouch.Reason.LEAP_PEEK, ticks);
            traceNote("DROP", String.format(java.util.Locale.ROOT, "bracing %dt before a %.0f block drop to %s, budget %.1f", ticks, this.mob.getY() - next.y, next.asBlockPos().toShortString(), hunter.getDescent().damageBudget()));
        }
        if (now >= this.braceUntil) return false;
        this.followMode = "bracing for drop";
        if (this.mob.getMoveControl() instanceof HunterMoveControl control) control.pause(1);
        holdStuckDetection();
        Vec3 landing = Vec3.atBottomCenterOf(next.asBlockPos());
        this.mob.getLookControl().setLookAt(landing.x, landing.y, landing.z);
        return true;
    }

    private boolean isNearDrop() {
        if (!(this.mob instanceof Hunter hunter) || isFollowingDropPath()) return false;
        BlockPos feet = this.mob.blockPosition();
        int maxFall = hunter.getMaxFallDistance();
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            if (!HunterMoveControl.hasSupport(this.level, feet.getX() + direction.getStepX(), feet.getY(), feet.getZ() + direction.getStepZ(), maxFall)) return true;
        }
        return false;
    }

    private boolean isOnLadder() {
        BlockPos feet = this.mob.blockPosition();
        return this.level.getBlockState(feet).getBlock() instanceof LadderBlock || this.level.getBlockState(feet.below()).getBlock() instanceof LadderBlock;
    }

    @Override
    protected @Nullable Path createPath(Set<BlockPos> targets, int radiusOffset, boolean above, int reachRange, float maxPathLength) {
        this.lastSearchSkipped = !canUpdatePath();
        if (this.lastSearchSkipped) return null;
        ThreatField field = ThreatField.EMPTY;
        if (this.mob instanceof Hunter hunter && hunter.getSquad() != null) {
            field = hunter.isWithdrawing() ? hunter.getSquad().retreat().fieldFor(hunter) : hunter.getSquad().retreat().invincibleFieldFor(hunter);
        }
        long gameTime = this.level.getGameTime();
        BlockPos start = this.mob.blockPosition();
        int mode = searchMode();
        this.futileSearches.removeIf(search -> !search.start.equals(start));
        FutileSearch futile = findFutile(start, targets, mode);
        this.lastSearchSkipped = futile != null && gameTime < futile.retryAt;
        if (this.lastSearchSkipped) {
            if (futile.stranded && this.mob instanceof Hunter hunter) hunter.getDescent().markStranded(gameTime);
            if (!futile.announced) {
                futile.announced = true;
                traceNote("PATH", "search to " + futile.target.toShortString() + " skipped: " + futile.failures + " fruitless searches from here, next in " + (futile.retryAt - gameTime) + "t unless blocks nearby change");
            }
            return null;
        }
        HunterNodeEvaluator evaluator = (HunterNodeEvaluator) this.nodeEvaluator;
        evaluator.setThreatField(field);
        try {
            Path path = createPathAvoidingStrands(targets, radiusOffset, above, reachRange, maxPathLength);
            this.pendingField = field;
            if (path != null) this.lastReachRange = reachRange;
            recordPath(targets, reachRange, path, path != null && path == this.dropPath ? "drop path" : "path");
            rememberOutcome(futile, start, targets, mode, path, gameTime);
            return path;
        } finally {
            evaluator.setThreatField(ThreatField.EMPTY);
        }
    }

    public boolean wasLastSearchSkipped() {
        return this.lastSearchSkipped;
    }

    private int searchMode() {
        if (!(this.mob instanceof Hunter hunter)) return 0;
        return Objects.hash(hunter.getMaxFallDistance(), hunter.getDropFallDistance(), hunter.isWithdrawing(), hunter.getTarget() != null, this.mob.isInWater(), getBlockedLeaps().size());
    }

    private @Nullable FutileSearch findFutile(BlockPos start, Set<BlockPos> targets, int mode) {
        for (FutileSearch search : this.futileSearches) {
            if (search.mode == mode && search.start.equals(start) && targets.stream().anyMatch(target -> target.distSqr(search.target) <= FUTILE_TARGET_RADIUS_SQR)) return search;
        }
        return null;
    }

    private void rememberOutcome(@Nullable FutileSearch futile, BlockPos start, Set<BlockPos> targets, int mode, @Nullable Path path, long gameTime) {
        if (targets.isEmpty()) return;
        if (makesProgress(path, targets)) {
            if (futile != null) this.futileSearches.remove(futile);
            return;
        }
        if (futile == null) {
            if (this.futileSearches.size() >= MAX_FUTILE_SEARCHES) this.futileSearches.removeFirst();
            futile = new FutileSearch(start, targets.iterator().next(), mode);
            this.futileSearches.add(futile);
        }
        futile.failures++;
        futile.stranded = this.mob instanceof Hunter hunter && hunter.getDescent().isStranded();
        if (futile.failures <= FUTILE_GRACE) return;
        int doublings = Math.min(futile.failures - FUTILE_GRACE - 1, 5);
        futile.retryAt = gameTime + Math.min(FUTILE_MAX_BACKOFF, FUTILE_BASE_BACKOFF << doublings);
        futile.announced = false;
    }

    private void forgetFutileSearches(BlockPos changed) {
        if (this.futileSearches.isEmpty() || changed.distToCenterSqr(this.mob.position()) > FUTILE_RESET_RADIUS_SQR) return;
        this.futileSearches.clear();
        traceNote("PATH", "block change at " + changed.toShortString() + ", fruitless searches forgotten");
    }

    private static final class FutileSearch {
        private final BlockPos start;
        private final BlockPos target;
        private final int mode;
        private int failures;
        private long retryAt;
        private boolean stranded;
        private boolean announced;

        private FutileSearch(BlockPos start, BlockPos target, int mode) {
            this.start = start;
            this.target = target;
            this.mode = mode;
        }
    }

    public @Nullable Path createGroupPath(BlockPos target, HunterNodeEvaluator.GroupRules rules) {
        HunterNodeEvaluator evaluator = (HunterNodeEvaluator) this.nodeEvaluator;
        evaluator.setGroupRules(rules);
        try {
            return createPath(target, 0);
        } finally {
            evaluator.setGroupRules(HunterNodeEvaluator.GroupRules.NONE);
        }
    }

    public boolean isFollowingPlainly() {
        return this.followMode.startsWith("walk");
    }

    @Override
    public boolean moveTo(@Nullable Path newPath, double speedModifier) {
        boolean moving = moveToPath(newPath, speedModifier);
        HunterTrace trace = HunterTrace.of(this.mob);
        if (trace != null) trace.pathAccepted(newPath, moving);
        if (moving) this.pathField = newPath != null && newPath.getNodeCount() > 0 ? this.pendingField : ThreatField.EMPTY;
        return moving;
    }

    @Override
    public void stop() {
        HunterTrace trace = HunterTrace.of(this.mob);
        if (trace != null) trace.pathStopped(this.path);
        super.stop();
    }

    private void recordPath(Set<BlockPos> targets, int reachRange, @Nullable Path path, String kind) {
        if (!(this.mob instanceof Hunter hunter)) return;
        if (TraceHistory.isEnabled()) {
            String target = targets.size() == 1 ? targets.iterator().next().toShortString() : targets.size() + " targets";
            hunter.getTraceHistory().add(this.level.getGameTime(), kind + " to " + target + " -> " + (path == null ? "none" : path.getNodeCount() + " nodes" + (path.canReach() ? "" : ", partial")));
        }
        HunterTrace trace = HunterTrace.of(hunter);
        if (trace != null) trace.pathCreated(targets, reachRange, path, kind);
    }

    public boolean needsReroute() {
        return this.path != null && !this.path.isDone() && !this.pathField.isEmpty() && this.pathField.needsReroute(this.mob, this.path);
    }

    public ThreatField getPathField() {
        return isDone() ? ThreatField.EMPTY : this.pathField;
    }

    private @Nullable Path createPathAvoidingStrands(Set<BlockPos> targets, int radiusOffset, boolean above, int reachRange, float maxPathLength) {
        Path path = trimWetEnd(super.createPath(targets, radiusOffset, above, reachRange, maxPathLength));
        if (!(this.mob instanceof Hunter hunter) || !hunter.isAvoidingDrops() || !isStranded(hunter, path, targets)) return path;

        hunter.getDescent().markStranded(this.level.getGameTime());
        hunter.setAllowingDrops(true);
        try {
            Path fallback = trimWetEnd(super.createPath(targets, radiusOffset, above, reachRange, maxPathLength));
            if (fallback == null) return path;
            this.dropPath = fallback;
            return fallback;
        } finally {
            hunter.setAllowingDrops(false);
        }
    }

    private @Nullable Path trimWetEnd(@Nullable Path path) {
        if (path == null || path.canReach() || !(this.mob instanceof Hunter hunter) || !hunter.isRelaxed()) return path;
        for (int i = path.getNodeCount() - 1; i >= 0; i--) {
            if (this.level.getFluidState(path.getNodePos(i)).isEmpty()) {
                path.truncateNodes(i + 1);
                return path;
            }
        }
        return path;
    }

    private boolean isStranded(Hunter hunter, @Nullable Path path, Set<BlockPos> targets) {
        if (makesProgress(path, targets)) return false;
        BlockPos start = this.mob.blockPosition();
        if (targets.stream().anyMatch(target -> start.distSqr(target) <= NEAR_TARGET_DISTANCE * NEAR_TARGET_DISTANCE)) return false;
        PatrolZone zone = hunter.getPatrolZone();
        return zone == null || zone.size() <= 1 || !zone.contains(hunter.blockPosition());
    }

    private boolean makesProgress(@Nullable Path path, Set<BlockPos> targets) {
        if (path == null) return false;
        if (path.canReach()) return true;

        Node end = path.getEndNode();
        if (end == null) return false;
        BlockPos start = this.mob.blockPosition();
        return targets.stream().anyMatch(target -> Math.sqrt(end.asBlockPos().distSqr(target)) + MIN_PROGRESS <= Math.sqrt(start.distSqr(target)));
    }

    public boolean canReach(Entity target, int reachRange) {
        return probe(standingBlock(target), reachRange, 1.0F).reached();
    }

    public static BlockPos standingBlock(Entity entity) {
        BlockPos pos = entity.blockPosition();
        if (entity.onGround() || entity.isInLiquid() || (entity instanceof LivingEntity living && living.onClimbable())) return pos;
        Level level = entity.level();
        BlockPos.MutableBlockPos cursor = pos.mutable();
        for (int i = 0; i < AIRBORNE_SCAN_DEPTH && cursor.getY() > level.getMinY(); i++) {
            cursor.move(Direction.DOWN);
            if (!level.getBlockState(cursor).getCollisionShape(level, cursor).isEmpty()) return cursor.above();
        }
        return pos;
    }

    public Probe probe(BlockPos target, int reachRange, float scale) {
        return probe(target, reachRange, scale, ThreatField.EMPTY);
    }

    public Probe probeShared(BlockPos target, int reachRange, float scale) {
        if (this.mob.getY() < this.level.getMinY() || !this.canUpdatePath()) return probe(target, reachRange, scale);
        BlockPos start = this.mob.blockPosition();
        long now = this.level.getGameTime();
        ReachCache cache = ReachCache.of(this.level);
        ReachCache.Key key = ReachCache.key(start, target, reachRange, scale, ((HunterNodeEvaluator) this.nodeEvaluator).reachSignature(this.mob));
        Probe cached = cache.get(key, now);
        if (cached != null) {
            traceNote("PATH", "probe to " + target.toShortString() + " answered from the shared reach cache (" + cached.outcome().name().toLowerCase(java.util.Locale.ROOT) + ")");
            return cached;
        }
        Probe probe = probe(target, reachRange, scale);
        if (probe.isKnown()) cache.put(key, start, target, probe, now);
        return probe;
    }

    public Probe probeField(BlockPos target, int reachRange) {
        if (this.mob.getY() < this.level.getMinY() || !this.canUpdatePath()) return probe(target, reachRange, 1.0F);
        long now = this.level.getGameTime();
        ReachCache cache = ReachCache.of(this.level);
        BlockPos start = this.mob.blockPosition();
        int rules = ((HunterNodeEvaluator) this.nodeEvaluator).reachSignature(this.mob);
        ReachField field = cache.field(start, rules, now);
        if (field == null) {
            field = flood();
            if (field != null) {
                cache.putField(start, rules, field, now);
                traceNote("PATH", "reach field flooded from " + start.toShortString() + ": " + field.size() + " cells");
            }
        }
        Probe answer = field != null && field.covers(start) ? field.answer(target, reachRange) : null;
        if (answer == null) return probeShared(target, reachRange, 1.0F);
        traceNote("PATH", "probe to " + target.toShortString() + " answered from the reach field (" + answer.outcome().name().toLowerCase(java.util.Locale.ROOT) + ")");
        return answer;
    }

    private @Nullable ReachField flood() {
        float maxPathLength = (float) this.mob.getAttributeValue(Attributes.FOLLOW_RANGE);
        BlockPos from = this.mob.blockPosition().above();
        int radius = (int) (maxPathLength + PROBE_RADIUS_OFFSET);
        PathNavigationRegion region = new PathNavigationRegion(this.level, from.offset(-radius, -radius, -radius), from.offset(radius, radius, radius));
        HunterNodeEvaluator evaluator = (HunterNodeEvaluator) this.nodeEvaluator;
        evaluator.setIgnoringWaterAvoidance(true);
        evaluator.setProbing(true);
        try {
            return this.probeFinder.flood(region, this.mob, maxPathLength, FLOOD_NODES);
        } finally {
            evaluator.setIgnoringWaterAvoidance(false);
            evaluator.setProbing(false);
        }
    }

    public Probe probe(BlockPos target, int reachRange, float scale, ThreatField field) {
        if (this.mob.getY() < this.level.getMinY()) return new Probe(null, HunterPathFinder.Outcome.CLOSED);
        if (!this.canUpdatePath()) return new Probe(null, HunterPathFinder.Outcome.REACHED);

        float maxPathLength = (float) this.mob.getAttributeValue(Attributes.FOLLOW_RANGE) * scale;
        BlockPos from = this.mob.blockPosition().above();
        int radius = (int) (maxPathLength + PROBE_RADIUS_OFFSET);
        PathNavigationRegion region = new PathNavigationRegion(this.level, from.offset(-radius, -radius, -radius), from.offset(radius, radius, radius));
        HunterNodeEvaluator evaluator = (HunterNodeEvaluator) this.nodeEvaluator;
        evaluator.setIgnoringWaterAvoidance(true);
        evaluator.setProbing(true);
        evaluator.setThreatField(field);
        Path path;
        try {
            path = this.probeFinder.findPath(region, this.mob, Set.of(target), maxPathLength, reachRange, scale);
        } finally {
            evaluator.setIgnoringWaterAvoidance(false);
            evaluator.setProbing(false);
            evaluator.setThreatField(ThreatField.EMPTY);
        }
        HunterTrace trace = HunterTrace.of(this.mob);
        if (trace != null) trace.pathCreated(Set.of(target), reachRange, path, "probe (" + this.probeFinder.lastOutcome().name().toLowerCase(java.util.Locale.ROOT) + ")");
        return new Probe(path, this.probeFinder.lastOutcome());
    }

    public record Probe(@Nullable Path path, HunterPathFinder.Outcome outcome, @Nullable BlockPos closest) {

        public Probe(@Nullable Path path, HunterPathFinder.Outcome outcome) {
            this(path, outcome, null);
        }

        public boolean reached() {
            return this.outcome == HunterPathFinder.Outcome.REACHED;
        }

        public boolean isKnown() {
            return this.path != null || this.closest != null || this.outcome != HunterPathFinder.Outcome.REACHED;
        }

        public @Nullable BlockPos end() {
            Node end = this.path != null ? this.path.getEndNode() : null;
            return end != null ? end.asBlockPos() : this.closest;
        }
    }

    private record LeapStep(Node takeoff, Node landing, int landingIndex, boolean atTakeoff) {
    }
}
