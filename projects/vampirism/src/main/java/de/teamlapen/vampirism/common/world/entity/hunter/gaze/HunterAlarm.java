package de.teamlapen.vampirism.common.world.entity.hunter.gaze;

import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import de.teamlapen.vampirism.common.world.entity.hunter.brain.HunterMoveControl;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.HunterSquad;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public class HunterAlarm {

    private static final int MIN_FREEZE = 10;
    private static final int MAX_FREEZE = 30;
    private static final int ALARM_TICKS = 200;
    private static final int REPLAN_TICKS = 40;
    private static final float MIN_LISTEN_ANGLE = 30.0F;
    private static final float MAX_LISTEN_ANGLE = 60.0F;
    private static final double LISTEN_DISTANCE = 8.0D;
    private static final int MIN_CHECK_GLANCE = 8;
    private static final int MAX_CHECK_GLANCE = 16;
    private static final int MIN_OPENING_LOOK = 20;
    private static final int MAX_OPENING_LOOK = 40;
    private static final int GLANCE_EXPIRY = 200;
    private static final double ALLY_RANGE = 16.0D;
    private static final double EDGE_STEP = 0.5D;
    private static final int EDGE_STEPS = 8;
    private static final double WALL_GAP = 0.3D;
    private static final double BEYOND = 1.0D;
    private static final int MAX_OPENINGS = 3;
    private static final double MAX_RANGE = 32.0D;

    private final Hunter hunter;
    private final HunterGaze gaze;
    private long until;
    private long freezeEnd;
    private long lastPlan = Long.MIN_VALUE / 2;
    private boolean followUpQueued = true;
    private @Nullable Vec3 source;
    private @Nullable LivingEntity entity;
    private boolean visible;
    private final List<Vec3> openings = new ArrayList<>();

    HunterAlarm(Hunter hunter, HunterGaze gaze) {
        this.hunter = hunter;
        this.gaze = gaze;
    }

    void raise(Vec3 source, @Nullable LivingEntity entity, boolean visible, long now) {
        if (this.hunter.isFighting() || this.hunter.isRetreating() || this.hunter.isEvading()) return;
        if (source.distanceTo(this.hunter.getEyePosition()) > MAX_RANGE) return;
        boolean fresh = now >= this.until;
        this.until = now + ALARM_TICKS;
        this.source = source;
        this.entity = entity;
        this.visible = visible;
        if (!fresh && now - this.lastPlan < REPLAN_TICKS) return;
        this.lastPlan = now;
        this.openings.clear();
        if (!visible) findOpenings(source);
        if (!fresh) {
            queueOpenings(now);
            return;
        }
        RandomSource random = this.hunter.getRandom();
        int freeze = Mth.nextInt(random, MIN_FREEZE, MAX_FREEZE);
        this.freezeEnd = now + freeze;
        this.followUpQueued = false;
        if (this.hunter.getMoveControl() instanceof HunterMoveControl control && !control.isLeapInProgress()) control.pause(freeze);
        this.hunter.keepWeaponsReady();
        if (visible && entity != null) {
            this.gaze.capture(entity, freeze);
        } else {
            this.gaze.capture(listenPoint(source, random), freeze);
        }
    }

    void tick(long now) {
        if (now >= this.until) return;
        if (this.hunter.isFighting() || this.hunter.isRetreating() || this.hunter.isEvading()) {
            end();
            return;
        }
        if (!this.followUpQueued && now >= this.freezeEnd) {
            this.followUpQueued = true;
            checkWithAlly();
            queueOpenings(now);
        }
    }

    private void end() {
        this.until = 0L;
        this.followUpQueued = true;
        if (this.hunter.getMoveControl() instanceof HunterMoveControl control) control.resume();
    }

    public boolean isActive(long now) {
        return now < this.until;
    }

    public boolean isFrozen(long now) {
        return now < this.until && now < this.freezeEnd;
    }

    public List<Vec3> openings() {
        return this.openings;
    }

    @Nullable Vec3 source() {
        return this.source;
    }

    private Vec3 listenPoint(Vec3 source, RandomSource random) {
        Vec3 eye = this.hunter.getEyePosition();
        float toSource = (float) (Mth.atan2(source.z - eye.z, source.x - eye.x) * Mth.RAD_TO_DEG) - 90.0F;
        float offset = Mth.wrapDegrees(this.hunter.yBodyRot - toSource);
        float side = Math.abs(offset) > 1.0F ? Math.signum(offset) : (random.nextBoolean() ? 1.0F : -1.0F);
        float yaw = toSource + side * Mth.nextFloat(random, MIN_LISTEN_ANGLE, MAX_LISTEN_ANGLE);
        return eye.add(Vec3.directionFromRotation(0.0F, yaw).scale(LISTEN_DISTANCE));
    }

    private void checkWithAlly() {
        HunterSquad squad = this.hunter.getSquad();
        if (squad == null) return;
        Hunter best = null;
        double bestDistance = ALLY_RANGE * ALLY_RANGE;
        for (Hunter member : squad.members()) {
            if (member == this.hunter || !member.isAlive()) continue;
            double distance = member.distanceToSqr(this.hunter);
            if (member == squad.leader()) distance *= 0.5D;
            if (distance < bestDistance) {
                bestDistance = distance;
                best = member;
            }
        }
        if (best != null) this.gaze.queueGlance(GazeInterest.of(GazeKind.ALLY, best), Mth.nextInt(this.hunter.getRandom(), MIN_CHECK_GLANCE, MAX_CHECK_GLANCE), GLANCE_EXPIRY);
    }

    private void queueOpenings(long now) {
        RandomSource random = this.hunter.getRandom();
        Vec3 source = this.source;
        if (source == null) return;
        if (this.visible && this.entity != null) {
            this.gaze.queueGlance(GazeInterest.of(GazeKind.THREAT, this.entity), Mth.nextInt(random, MIN_OPENING_LOOK, MAX_OPENING_LOOK), GLANCE_EXPIRY);
            return;
        }
        if (this.openings.isEmpty()) {
            this.gaze.queueGlance(GazeInterest.at(GazeKind.LAST_SEEN, source).withKey(AlarmKey.SOURCE), Mth.nextInt(random, MIN_OPENING_LOOK, MAX_OPENING_LOOK), GLANCE_EXPIRY);
            return;
        }
        for (int i = 0; i < this.openings.size(); i++) {
            this.gaze.queueGlance(GazeInterest.at(GazeKind.LAST_SEEN, this.openings.get(i)).withKey(new OpeningKey(i)), Mth.nextInt(random, MIN_OPENING_LOOK, MAX_OPENING_LOOK), GLANCE_EXPIRY);
        }
    }

    private void findOpenings(Vec3 source) {
        Vec3 eye = this.hunter.getEyePosition();
        BlockHitResult hit = clip(eye, source);
        if (hit.getType() == HitResult.Type.MISS) return;
        Vec3 direction = source.subtract(eye).multiply(1.0D, 0.0D, 1.0D);
        if (direction.lengthSqr() < 1.0E-4D) return;
        direction = direction.normalize();
        Vec3 side = new Vec3(-direction.z, 0.0D, direction.x);
        Vec3 face = hit.getLocation().subtract(direction.scale(WALL_GAP));
        List<Vec3> found = new ArrayList<>();
        for (int sign = -1; sign <= 1; sign += 2) {
            for (int step = 1; step <= EDGE_STEPS; step++) {
                Vec3 along = face.add(side.scale(sign * step * EDGE_STEP));
                if (clip(eye, along).getType() != HitResult.Type.MISS) break;
                Vec3 beyond = along.add(direction.scale(BEYOND));
                if (clip(eye, beyond).getType() == HitResult.Type.MISS) {
                    found.add(beyond);
                    break;
                }
            }
        }
        found.sort(Comparator.comparingDouble(a -> a.distanceToSqr(source)));
        for (int i = 0; i < Math.min(MAX_OPENINGS, found.size()); i++) this.openings.add(found.get(i));
    }

    private BlockHitResult clip(Vec3 from, Vec3 to) {
        return this.hunter.level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this.hunter));
    }

    private enum AlarmKey {
        SOURCE
    }

    private record OpeningKey(int index) {
    }
}
