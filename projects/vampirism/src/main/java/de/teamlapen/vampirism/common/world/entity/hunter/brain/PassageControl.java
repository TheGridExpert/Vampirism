package de.teamlapen.vampirism.common.world.entity.hunter.brain;

import de.teamlapen.vampirism.common.core.ModMemoryTypes;
import de.teamlapen.vampirism.common.world.entity.ai.navigation.HunterNodeEvaluator;
import de.teamlapen.vampirism.common.world.entity.ai.navigation.HunterPathNavigation;
import de.teamlapen.vampirism.common.world.entity.ai.navigation.PassageNode;
import de.teamlapen.vampirism.common.world.entity.ai.navigation.Passages;
import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public class PassageControl {

    private static final double REACH = 1.3D;
    private static final double REACH_HEIGHT = 1.5D;
    private static final double PASSED_DISTANCE = 0.6D;
    private static final int MIN_STUMBLE = 6;
    private static final int MAX_STUMBLE = 10;
    private static final int MIN_URGENT_STUMBLE = 2;
    private static final double URGENCY_SHARE = 0.7D;
    private static final double STUMBLE_RECOIL = 0.08D;
    private static final double STUMBLE_SWAY = 0.03D;
    private static final double STUMBLE_DAMPING = 0.3D;
    private static final int SETTLE_TICKS = 3;
    private static final float FACING_TURN = 30.0F;
    private static final double STANDER_LOW = 0.1D;
    private static final double STANDER_HIGH = 1.1D;
    private static final double GATE_STANDER_OFFSET = 1.3D;

    private static final int MAX_RETRIES = 3;
    private static final long REVERT_WINDOW = 200L;
    private static final long ATTEMPT_MEMORY = 600L;
    private static final long RISK_MEMORY = 1200L;

    private static final double BETRAYAL_DROP = 1.0D;
    private static final double WARNING_RANGE = 16.0D;

    private final Hunter hunter;
    private final HunterMoveControl control;
    private final Map<BlockPos, Attempt> attempts = new HashMap<>();
    private final Map<BlockPos, Long> ownFlips = new HashMap<>();
    private final Map<BlockPos, Long> risky = new HashMap<>();
    private @Nullable Step step;
    private @Nullable BlockPos support;
    private @Nullable Drop drop;

    public PassageControl(Hunter hunter, HunterMoveControl control) {
        this.hunter = hunter;
        this.control = control;
    }

    public boolean holds(Path path) {
        if (path.isDone()) {
            this.step = null;
            return false;
        }
        long now = gameTime();
        Node next = path.getNextNode();
        BlockPos target = next.asBlockPos();
        if (this.step != null && !this.step.target.equals(target)) finishStep(this.step);
        List<PassageNode.Flip> flips = PassageNode.flipsOf(next);
        if (flips.isEmpty()) return false;
        List<PassageNode.Flip> unmet = unmet(flips);
        if (unmet == null) return false;
        if (this.step == null) this.step = new Step(target, flips);
        Step step = this.step;

        if (unmet.isEmpty()) {
            if (step.phase == Phase.SETTLE && now < step.phaseEnd) return hold();
            step.phase = Phase.PASS;
            return false;
        }
        if (step.phase == Phase.SETTLE || step.phase == Phase.PASS) {
            if (giveUp(unmet, now)) {
                this.step = null;
                return false;
            }
            step.phase = Phase.APPROACH;
        }
        Node previous = path.getPreviousNode();
        boolean leap = previous != null && HunterNodeEvaluator.isLeap(previous, next);
        if (leap ? !isWithinHandReach(unmet) : !isWithinReach(next) && !isBesideFlips(unmet)) return false;
        if (step.phase == Phase.APPROACH) {
            if (isOccupied(unmet)) return hold();
            int stumble = isRisky(unmet, now) ? 0 : stumbleTicks();
            step.phase = Phase.STUMBLE;
            step.phaseEnd = now + stumble;
            if (stumble > 0 && !leap) stumble(next);
        }
        face(unmet.getFirst().pos());
        if (now < step.phaseEnd) return hold();
        flip(unmet, now);
        step.phase = Phase.SETTLE;
        step.phaseEnd = now + SETTLE_TICKS;
        return hold();
    }

    public void tick() {
        if (this.hunter.onGround() || this.hunter.onClimbable() || this.hunter.isInLiquid()) {
            this.drop = null;
            this.support = this.hunter.onGround() ? findSupport() : null;
            return;
        }
        if (this.support != null) {
            BlockState state = this.hunter.level().getBlockState(this.support);
            if (state.getBlock() instanceof TrapDoorBlock && Passages.isOpen(state) && !this.control.isLeapInProgress()) {
                this.drop = new Drop(this.support, this.hunter.getY());
            }
            this.support = null;
        }
        if (this.drop != null && this.drop.fromY() - this.hunter.getY() >= BETRAYAL_DROP) {
            warn(this.drop.pos());
            this.drop = null;
        }
    }

    public void forgetOwnFlip(BlockPos pos) {
        this.ownFlips.remove(pos);
        this.attempts.remove(pos);
    }

    public String phaseName() {
        return this.step != null ? this.step.phase.name().toLowerCase(Locale.ROOT) : "none";
    }

    public List<String> describe() {
        List<String> lines = new ArrayList<>();
        long now = gameTime();
        if (this.step != null) {
            Attempt attempt = this.attempts.get(this.step.flips.getFirst().pos());
            lines.add(String.format(Locale.ROOT, "Passage: %s at %s | %d flips%s%s", phaseName(), this.step.target.toShortString(), this.step.flips.size(),
                    attempt != null ? " | reverted " + attempt.reverts : "", isRisky(this.step.flips, now) ? " | risky" : ""));
        }
        return lines;
    }

    private @Nullable List<PassageNode.Flip> unmet(List<PassageNode.Flip> flips) {
        Level level = this.hunter.level();
        List<PassageNode.Flip> unmet = new ArrayList<>();
        for (PassageNode.Flip flip : flips) {
            BlockState state = level.getBlockState(flip.pos());
            if (!Passages.isFlippable(state)) return null;
            if (Passages.isOpen(state) != flip.open()) unmet.add(flip);
        }
        return unmet;
    }

    private void finishStep(Step step) {
        double dx = this.hunter.getX() - (step.target.getX() + 0.5D);
        double dz = this.hunter.getZ() - (step.target.getZ() + 0.5D);
        if (dx * dx + dz * dz <= PASSED_DISTANCE * PASSED_DISTANCE) {
            for (PassageNode.Flip flip : step.flips) {
                this.attempts.remove(flip.pos());
                this.ownFlips.remove(flip.pos());
            }
        }
        this.step = null;
    }

    private boolean giveUp(List<PassageNode.Flip> unmet, long now) {
        for (PassageNode.Flip flip : unmet) {
            Long flipped = this.ownFlips.remove(flip.pos());
            if (flipped == null || now - flipped > REVERT_WINDOW) continue;
            Attempt attempt = this.attempts.get(flip.pos());
            if (attempt == null || now - attempt.last > ATTEMPT_MEMORY) {
                attempt = new Attempt();
                this.attempts.put(flip.pos(), attempt);
            }
            attempt.reverts++;
            attempt.last = now;
            if (attempt.reverts <= MAX_RETRIES || isRisky(flip.pos(), now)) continue;
            if (!attempt.rerouted && this.hunter.getNavigation() instanceof HunterPathNavigation navigation) {
                attempt.rerouted = true;
                if (navigation.rerouteAround(flip.pos())) return true;
            }
            this.risky.put(flip.pos(), now + RISK_MEMORY);
        }
        return false;
    }

    private boolean isRisky(List<PassageNode.Flip> flips, long now) {
        for (PassageNode.Flip flip : flips) {
            if (isRisky(flip.pos(), now)) return true;
        }
        return false;
    }

    private boolean isRisky(BlockPos pos, long now) {
        Long until = this.risky.get(pos);
        return until != null && until > now;
    }

    private boolean isWithinReach(Node node) {
        double dx = this.hunter.getX() - (node.x + 0.5D);
        double dz = this.hunter.getZ() - (node.z + 0.5D);
        return dx * dx + dz * dz <= REACH * REACH && Math.abs(this.hunter.getY() - node.y) <= REACH_HEIGHT;
    }

    private boolean isBesideFlips(List<PassageNode.Flip> unmet) {
        for (PassageNode.Flip flip : unmet) {
            BlockPos pos = flip.pos();
            double dx = this.hunter.getX() - (pos.getX() + 0.5D);
            double dz = this.hunter.getZ() - (pos.getZ() + 0.5D);
            if (dx * dx + dz * dz > REACH * REACH || Math.abs(this.hunter.getY() - pos.getY()) > REACH_HEIGHT) return false;
        }
        return isWithinHandReach(unmet);
    }

    private boolean isWithinHandReach(List<PassageNode.Flip> unmet) {
        Level level = this.hunter.level();
        Vec3 eye = this.hunter.getEyePosition();
        CollisionContext context = CollisionContext.of(this.hunter);
        for (PassageNode.Flip flip : unmet) {
            BlockState state = level.getBlockState(flip.pos());
            if (!Passages.isInHandReach(eye, flip.pos(), state, Passages.HAND_REACH) || !Passages.isInSight(level, eye, flip.pos(), state, context)) return false;
        }
        return true;
    }

    private boolean isOccupied(List<PassageNode.Flip> unmet) {
        Level level = this.hunter.level();
        for (PassageNode.Flip flip : unmet) {
            BlockPos pos = flip.pos();
            Block block = level.getBlockState(pos).getBlock();
            if (!flip.open() && !(block instanceof TrapDoorBlock)) {
                AABB cell = block instanceof DoorBlock ? new AABB(pos).expandTowards(0.0D, 1.0D, 0.0D) : new AABB(pos);
                if (!level.getEntitiesOfClass(LivingEntity.class, cell, LivingEntity::isAlive).isEmpty()) return true;
                continue;
            }
            if (!flip.open() || block instanceof DoorBlock) continue;
            double base = block instanceof FenceGateBlock ? GATE_STANDER_OFFSET : 0.0D;
            AABB top = new AABB(pos.getX(), pos.getY() + base + STANDER_LOW, pos.getZ(), pos.getX() + 1.0D, pos.getY() + base + STANDER_HIGH, pos.getZ() + 1.0D);
            if (!level.getEntitiesOfClass(Hunter.class, top, other -> other != this.hunter && other.isAlive()).isEmpty()) return true;
        }
        return false;
    }

    private int stumbleTicks() {
        double urgency = this.control.getLeaps().calculateUrgency();
        int ticks = Mth.nextInt(this.hunter.getRandom(), MIN_STUMBLE, MAX_STUMBLE);
        return Math.max(MIN_URGENT_STUMBLE, (int) Math.round(ticks * (1.0D - URGENCY_SHARE * urgency)));
    }

    private void stumble(Node node) {
        double dx = this.hunter.getX() - (node.x + 0.5D);
        double dz = this.hunter.getZ() - (node.z + 0.5D);
        double length = Math.sqrt(dx * dx + dz * dz);
        if (length < 1.0E-4D) return;
        dx /= length;
        dz /= length;
        RandomSource random = this.hunter.getRandom();
        double sway = Mth.nextDouble(random, -STUMBLE_SWAY, STUMBLE_SWAY);
        Vec3 motion = this.hunter.getDeltaMovement();
        this.hunter.setDeltaMovement(motion.x * STUMBLE_DAMPING + dx * STUMBLE_RECOIL - dz * sway, motion.y, motion.z * STUMBLE_DAMPING + dz * STUMBLE_RECOIL + dx * sway);
    }

    private void face(BlockPos pos) {
        Vec3 point = Vec3.atCenterOf(pos);
        float target = (float) (Mth.atan2(point.z - this.hunter.getZ(), point.x - this.hunter.getX()) * Mth.RAD_TO_DEG) - 90.0F;
        float yaw = Mth.approachDegrees(this.hunter.getYRot(), target, FACING_TURN);
        this.hunter.setYRot(yaw);
        this.hunter.setYBodyRot(yaw);
        this.hunter.getLookControl().setLookAt(point.x, point.y, point.z);
    }

    private void flip(List<PassageNode.Flip> unmet, long now) {
        if (!(this.hunter.level() instanceof ServerLevel level)) return;
        this.ownFlips.values().removeIf(time -> now - time > REVERT_WINDOW);
        this.attempts.values().removeIf(attempt -> now - attempt.last > ATTEMPT_MEMORY);
        this.risky.values().removeIf(until -> until <= now);
        this.hunter.swing(InteractionHand.MAIN_HAND);
        for (PassageNode.Flip flip : unmet) {
            BlockState state = level.getBlockState(flip.pos());
            Passages.setOpen(level, this.hunter, flip.pos(), state, flip.open());
            this.ownFlips.put(flip.pos(), now);
            if (flip.open() && !(state.getBlock() instanceof TrapDoorBlock)) rememberToClose(level, flip.pos());
        }
    }

    private void rememberToClose(ServerLevel level, BlockPos pos) {
        Brain<?> brain = this.hunter.getBrain();
        Set<GlobalPos> gates = new HashSet<>(brain.getMemory(ModMemoryTypes.GATES_TO_CLOSE.get()).orElse(Set.of()));
        gates.add(GlobalPos.of(level.dimension(), pos));
        brain.setMemory(ModMemoryTypes.GATES_TO_CLOSE.get(), gates);
    }

    private boolean hold() {
        this.control.pause(1);
        return true;
    }

    private @Nullable BlockPos findSupport() {
        Level level = this.hunter.level();
        BlockPos feet = this.hunter.blockPosition();
        BlockState state = level.getBlockState(feet);
        if (state.getBlock() instanceof TrapDoorBlock && !Passages.isOpen(state) && state.getValue(TrapDoorBlock.HALF) == Half.BOTTOM) return feet;
        BlockPos below = feet.below();
        BlockState under = level.getBlockState(below);
        return under.getBlock() instanceof TrapDoorBlock && !Passages.isOpen(under) ? below : null;
    }

    private void warn(BlockPos pos) {
        for (Hunter other : this.hunter.level().getEntitiesOfClass(Hunter.class, this.hunter.getBoundingBox().inflate(WARNING_RANGE), Entity::isAlive)) {
            if (other != this.hunter && (other.distanceTo(this.hunter) > WARNING_RANGE || !other.hasLineOfSight(this.hunter))) continue;
            if (other.getNavigation() instanceof HunterPathNavigation navigation) navigation.distrustPassage(pos);
        }
    }

    private long gameTime() {
        return this.hunter.level().getGameTime();
    }

    private enum Phase {
        APPROACH, STUMBLE, SETTLE, PASS
    }

    private static final class Step {

        private final BlockPos target;
        private final List<PassageNode.Flip> flips;
        private Phase phase = Phase.APPROACH;
        private long phaseEnd;

        private Step(BlockPos target, List<PassageNode.Flip> flips) {
            this.target = target;
            this.flips = flips;
        }
    }

    private static final class Attempt {

        private int reverts;
        private long last;
        private boolean rerouted;
    }

    private record Drop(BlockPos pos, double fromY) {}
}
