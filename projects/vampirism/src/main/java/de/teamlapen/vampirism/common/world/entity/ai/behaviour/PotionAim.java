package de.teamlapen.vampirism.common.world.entity.ai.behaviour;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.jspecify.annotations.Nullable;

public class PotionAim {

    private static final double GRAVITY = 0.05D;
    private static final double INERTIA = 0.99D;
    private static final int MAX_FLIGHT_TICKS = 100;
    private static final double MIN_PITCH = Math.toRadians(-60.0D);
    private static final double MAX_PITCH = Math.toRadians(88.0D);
    private static final double PITCH_STEP = Math.toRadians(2.0D);
    private static final int REFINE_STEPS = 14;
    private static final int LEAD_ITERATIONS = 4;
    private static final double TARGET_HEIGHT_FRACTION = 0.4D;
    private static final double MAX_MISS = 0.5D;
    private static final double TARGET_MARGIN = 0.3D;
    private static final double SPLASH_CLEARANCE = 2.0D;
    private static final double RELEASE_DROP = 0.1D;

    public record Throw(Vec3 direction, double ticks, boolean clear) {
    }

    public static Vec3 origin(LivingEntity thrower) {
        return new Vec3(thrower.getX(), thrower.getEyeY() - RELEASE_DROP, thrower.getZ());
    }

    public static @Nullable Throw aim(Level level, Vec3 origin, LivingEntity target, double speed) {
        Vec3 aimPoint = target.position().add(0, target.getBbHeight() * TARGET_HEIGHT_FRACTION, 0);
        Vec3 velocity = target.position().subtract(target.xo, target.yo, target.zo);
        Vec3 lead = new Vec3(velocity.x, target.onGround() ? 0 : velocity.y, velocity.z);

        Throw best = null;
        for (boolean lob : new boolean[]{false, true}) {
            Throw shot = solveLeading(origin, aimPoint, lead, speed, lob);
            if (shot == null) continue;
            Vec3 offset = lead.scale(shot.ticks());
            boolean clear = isClear(level, origin, shot, speed, target.getBoundingBox().move(offset).inflate(TARGET_MARGIN), aimPoint.add(offset));
            shot = new Throw(shot.direction(), shot.ticks(), clear);
            if (best == null || isBetter(shot, best)) best = shot;
        }
        return best;
    }

    private static boolean isBetter(Throw shot, Throw other) {
        if (shot.clear() != other.clear()) return shot.clear();
        return shot.ticks() < other.ticks();
    }

    private static @Nullable Throw solveLeading(Vec3 origin, Vec3 aimPoint, Vec3 lead, double speed, boolean lob) {
        Vec3 point = aimPoint;
        Throw shot = null;
        for (int i = 0; i < LEAD_ITERATIONS; i++) {
            Throw next = solve(origin, point, speed, lob);
            if (next == null) return shot;
            shot = next;
            point = aimPoint.add(lead.scale(shot.ticks()));
        }
        return shot;
    }

    private static @Nullable Throw solve(Vec3 origin, Vec3 point, double speed, boolean lob) {
        Vec3 delta = point.subtract(origin);
        double distance = Math.sqrt(delta.x * delta.x + delta.z * delta.z);
        double previousPitch = MIN_PITCH;
        double previousMiss = miss(distance, delta.y, previousPitch, speed);
        for (double pitch = MIN_PITCH + PITCH_STEP; pitch <= MAX_PITCH; pitch += PITCH_STEP) {
            double miss = miss(distance, delta.y, pitch, speed);
            boolean crossing = lob ? previousMiss >= 0 && miss < 0 : previousMiss < 0 && miss >= 0;
            if (crossing) {
                double root = refine(distance, delta.y, previousPitch, pitch, speed, lob);
                Flight flight = simulate(distance, root, speed);
                if (!flight.reached() || Math.abs(flight.height() - delta.y) > MAX_MISS) return null;
                return new Throw(createDirection(delta, root), flight.ticks(), false);
            }
            previousPitch = pitch;
            previousMiss = miss;
        }
        return null;
    }

    private static double refine(double distance, double height, double low, double high, double speed, boolean lob) {
        for (int i = 0; i < REFINE_STEPS; i++) {
            double mid = (low + high) * 0.5D;
            double miss = miss(distance, height, mid, speed);
            boolean beforeRoot = lob ? miss >= 0 : miss < 0;
            if (beforeRoot) {
                low = mid;
            } else {
                high = mid;
            }
        }
        return (low + high) * 0.5D;
    }

    private static double miss(double distance, double height, double pitch, double speed) {
        Flight flight = simulate(distance, pitch, speed);
        return flight.reached() ? flight.height() - height : Double.NEGATIVE_INFINITY;
    }

    private static Flight simulate(double distance, double pitch, double speed) {
        double horizontal = 0;
        double vertical = 0;
        double horizontalSpeed = speed * Math.cos(pitch);
        double verticalSpeed = speed * Math.sin(pitch);
        for (int tick = 0; tick < MAX_FLIGHT_TICKS; tick++) {
            verticalSpeed = (verticalSpeed - GRAVITY) * INERTIA;
            horizontalSpeed *= INERTIA;
            double nextHorizontal = horizontal + horizontalSpeed;
            double nextVertical = vertical + verticalSpeed;
            if (nextHorizontal >= distance) {
                double progress = horizontalSpeed > 0 ? (distance - horizontal) / horizontalSpeed : 0;
                return new Flight(true, vertical + (nextVertical - vertical) * progress, tick + progress);
            }
            horizontal = nextHorizontal;
            vertical = nextVertical;
        }
        return new Flight(false, vertical, MAX_FLIGHT_TICKS);
    }

    private static boolean isClear(Level level, Vec3 origin, Throw shot, double speed, AABB body, Vec3 point) {
        Vec3 position = origin;
        Vec3 velocity = shot.direction().scale(speed);
        int ticks = (int) Math.ceil(shot.ticks()) + 2;
        for (int tick = 0; tick < ticks; tick++) {
            velocity = new Vec3(velocity.x * INERTIA, (velocity.y - GRAVITY) * INERTIA, velocity.z * INERTIA);
            Vec3 next = position.add(velocity);
            if (body.contains(next) || body.clip(position, next).isPresent()) return true;
            HitResult hit = level.clip(new ClipContext(position, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
            if (hit.getType() != HitResult.Type.MISS) return hit.getLocation().distanceTo(point) <= SPLASH_CLEARANCE;
            position = next;
        }
        return position.distanceTo(point) <= SPLASH_CLEARANCE;
    }

    private static Vec3 createDirection(Vec3 delta, double pitch) {
        Vec3 horizontal = new Vec3(delta.x, 0, delta.z);
        horizontal = horizontal.lengthSqr() < 1.0E-8 ? new Vec3(1, 0, 0) : horizontal.normalize();
        return horizontal.scale(Math.cos(pitch)).add(0, Math.sin(pitch), 0);
    }

    private record Flight(boolean reached, double height, double ticks) {
    }
}
