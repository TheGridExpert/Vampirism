package de.teamlapen.vampirism.common.world.entity.ai.navigation;

import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.pathfinder.PathfindingContext;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.DoubleSupplier;

public final class LeapSimulator {

    public static final double MAX_STANDING_SPEED = 0.27D;
    public static final int MAX_WATER_DROP = 32;
    private static final double MIN_STANDING_SPEED = 0.1D;
    private static final double RUN_UP_BOOST = 0.2D;
    private static final double TAKEOFF_FRICTION = 0.6D * 0.91D;
    private static final double AIR_DRAG = 0.91D;
    private static final double PLAYER_RUN_SPEED = 0.28D;
    private static final double PLAYER_AIR_ACCELERATION = 0.0255D;
    private static final double PLAYER_REACH = 0.8D;
    private static final double LANDING_OVERLAP = 0.15D;
    private static final double UNEVEN_DROP = 0.5D;
    private static final double MIN_PRECISE_AREA = 0.04D;
    private static final double PRECISE_TOLERANCE = 0.1D;
    private static final int STANDING_STEPS = 3;
    private static final double STANDING_STEP = 0.1D;
    private static final double GOOD_SUPPORT = 0.5D;
    private static final double STANDING_OFFSET_PENALTY = 0.05D;
    private static final double CLIMBING_STEP = 0.15D;
    private static final double RISE_MARGIN = 0.05D;
    private static final double STEP_HEIGHT = 0.6D;
    private static final double MISS_DEPTH = 2.0D;
    private static final double LADDER_MISS_DEPTH = 6.0D;
    private static final double SUPPORT_TOLERANCE = 0.01D;
    private static final double COLLISION_EPSILON = 1.0E-7D;
    private static final double FALL_EPSILON = 1.0E-6D;
    private static final double MIN_DISTANCE = 0.05D;
    private static final double OBSTACLE_GAP = 0.02D;
    private static final double RUN_PROBE_STEP = 0.05D;
    private static final double HAZARD_FLOOR_INSET = 0.05D;
    private static final double OBSTACLE_MARGIN = 0.01D;
    private static final double AIR_FRICTION = 0.91D;
    private static final double NORMAL_FRICTION = 0.6D;
    private static final double MOB_ACCELERATION = 0.216D;
    private static final double NORMAL_RETENTION = NORMAL_FRICTION * AIR_FRICTION;
    private static final int MAX_RUN_TICKS = 200;

    public enum Mode {
        STANDING, RUN_UP
    }

    public enum Landing {
        GROUND, WATER, LADDER;

        public static Landing of(BlockGetter level, BlockPos pos) {
            if (isLadder(level, pos)) return LADDER;
            return level.getFluidState(pos).is(FluidTags.WATER) ? WATER : GROUND;
        }
    }

    public record Jumper(double halfWidth, double height, double runSpeed, double safeFall, double damageMultiplier, CollisionContext context) {

        public static Jumper of(Hunter hunter) {
            return new Jumper(hunter.getBbWidth() / 2.0D, hunter.getDimensions(Pose.STANDING).height(), hunter.calculateRunVelocity(),
                    hunter.getAttributeValue(Attributes.SAFE_FALL_DISTANCE), hunter.getAttributeValue(Attributes.FALL_DAMAGE_MULTIPLIER), CollisionContext.of(hunter));
        }
    }

    public record Plan(Landing landing, Mode mode, double speed, int hold, int ticks, double requiredRunSpeed, double fall, double rise, int landingY,
                       float fallDistanceMultiplier, float fallDamageMultiplier, boolean precise) {

        public boolean requiresRunUp() {
            return this.mode == Mode.RUN_UP;
        }

        public int landingDamage(Jumper jumper) {
            if (this.landing != Landing.GROUND) return 0;
            double damage = (this.fall * this.fallDistanceMultiplier + FALL_EPSILON - jumper.safeFall()) * this.fallDamageMultiplier * jumper.damageMultiplier();
            return Math.max(0, Mth.floor(damage));
        }
    }

    public record RunUpGround(double room, double speedRatio, double retention) {

        public double topSpeed(double runSpeed) {
            return runSpeed * this.speedRatio;
        }

        public double speedAfter(double speed, double runSpeed, double distance) {
            double top = topSpeed(runSpeed);
            double covered = 0.0D;
            for (int tick = 0; tick < MAX_RUN_TICKS && covered < distance; tick++) {
                speed = speed * this.retention + top * (1.0D - this.retention);
                covered += speed;
            }
            return speed;
        }

        public double brakingDistance(double speed) {
            return speed * this.retention / (1.0D - this.retention);
        }
    }

    public static final class Stride {
        private final Mode mode;
        private final double speed;
        private final int hold;
        private double carried;
        private int moves;

        public Stride(Mode mode, double speed, int hold) {
            this.mode = mode;
            this.speed = speed;
            this.hold = hold;
        }

        public double take(double wanted, double cap) {
            if (this.moves < this.hold) {
                this.moves++;
                return 0.0D;
            }
            double limit = this.mode == Mode.STANDING ? this.speed : this.moves == 0 ? this.speed + RUN_UP_BOOST : this.carried + runAirAcceleration(this.speed);
            double step = Mth.clamp(wanted, 0.0D, Math.min(limit, cap));
            this.carried = step * (this.moves == 0 ? TAKEOFF_FRICTION : AIR_DRAG);
            this.moves++;
            return step;
        }

        public Mode mode() {
            return this.mode;
        }

        public double speed() {
            return this.speed;
        }

        public int hold() {
            return this.hold;
        }
    }

    private record Flight(int ticks, double fall, int landingY, float fallDistanceMultiplier, float fallDamageMultiplier, boolean precise) {
    }

    private record Footing(double area, double share, boolean forbidden, float fallDistanceMultiplier, float fallDamageMultiplier) {
    }

    public static @Nullable Plan plan(BlockGetter level, BlockPos from, BlockPos to, Jumper jumper, DoubleSupplier runSpeed) {
        Geometry geometry = Geometry.between(level, from, to, jumper);
        if (geometry == null) return null;
        Plan standing = planStanding(level, geometry);
        if (standing != null || geometry.climbing() || !isWithinPlayerReach(geometry.distance(), geometry.maxComponent(), geometry.rise())) return standing;
        double speed = runSpeed.getAsDouble();
        return speed > 0.0D ? simulatePlan(level, geometry, new Stride(Mode.RUN_UP, speed, 0)) : null;
    }

    public static @Nullable Plan planFrom(BlockGetter level, BlockPos from, Vec3 position, BlockPos to, Jumper jumper, double runSpeed) {
        Geometry geometry = Geometry.at(level, from, position, to, jumper);
        if (geometry == null) return null;
        if (runSpeed > 0.0D) {
            Plan running = simulatePlan(level, geometry, new Stride(Mode.RUN_UP, runSpeed, 0));
            if (running != null) return running;
        }
        return planStanding(level, geometry);
    }

    public record Line(double startX, double startZ, double endX, double endZ, double dirX, double dirZ, double distance, double edge) {
    }

    public static @Nullable Line line(BlockGetter level, BlockPos from, BlockPos to, Jumper jumper) {
        boolean climbing = isLadder(level, from);
        Vec3 start = climbing ? Vec3.atBottomCenterOf(from) : standingPoint(level, from, jumper);
        Vec3 end = endPoint(level, to, jumper);
        double dx = end.x - start.x;
        double dz = end.z - start.z;
        double distance = Math.sqrt(dx * dx + dz * dz);
        if (distance < MIN_DISTANCE) return null;
        double dirX = dx / distance;
        double dirZ = dz / distance;
        double edge = climbing ? 0.0D : clearRun(level, start, dirX, dirZ, takeoffEdge(level, from, to, start.x, start.z, dirX, dirZ, jumper.halfWidth()), jumper);
        return new Line(start.x, start.z, end.x, end.z, dirX, dirZ, distance, edge);
    }

    private static double clearRun(BlockGetter level, Vec3 start, double dirX, double dirZ, double edge, Jumper jumper) {
        double halfWidth = jumper.halfWidth();
        double along = 0.0D;
        while (along < edge) {
            double next = Math.min(edge, along + RUN_PROBE_STEP);
            double x = start.x + dirX * next;
            double z = start.z + dirZ * next;
            AABB box = new AABB(x - halfWidth, start.y, z - halfWidth, x + halfWidth, start.y + jumper.height(), z + halfWidth);
            if (!isBodyClear(level, box, jumper.context())) return along;
            along = next;
        }
        return edge;
    }

    public static Vec3 standingPoint(BlockGetter level, BlockPos node, Jumper jumper) {
        double floor = BlockProfiles.floorLevel(level, node);
        Vec3 centre = new Vec3(node.getX() + 0.5D, floor, node.getZ() + 0.5D);
        BlockState support = level.getBlockState(BlockProfiles.supportPos(level, node));
        if (support.isAir() || BlockProfiles.of(support).shape() == BlockProfile.Shape.FULL) return centre;
        double halfWidth = jumper.halfWidth();
        Vec3 best = centre;
        double bestScore = Double.NEGATIVE_INFINITY;
        for (int offsetX = -STANDING_STEPS; offsetX <= STANDING_STEPS; offsetX++) {
            for (int offsetZ = -STANDING_STEPS; offsetZ <= STANDING_STEPS; offsetZ++) {
                double x = centre.x + offsetX * STANDING_STEP;
                double z = centre.z + offsetZ * STANDING_STEP;
                AABB box = new AABB(x - halfWidth, floor, z - halfWidth, x + halfWidth, floor + jumper.height(), z + halfWidth);
                if (!isBodyClear(level, box, jumper.context())) continue;
                double share = footing(level, box, floor, jumper.context()).share();
                if (share <= 0.0D) continue;
                double score = Math.min(share, GOOD_SUPPORT) - STANDING_OFFSET_PENALTY * STANDING_STEP * Math.sqrt(offsetX * offsetX + offsetZ * offsetZ);
                if (score > bestScore) {
                    bestScore = score;
                    best = new Vec3(x, floor, z);
                }
            }
        }
        return best;
    }

    private static Vec3 endPoint(BlockGetter level, BlockPos to, Jumper jumper) {
        return Landing.of(level, to) == Landing.GROUND ? standingPoint(level, to, jumper) : Vec3.atBottomCenterOf(to);
    }

    private static boolean isBodyClear(BlockGetter level, AABB box, CollisionContext context) {
        AABB body = new AABB(box.minX + COLLISION_EPSILON, box.minY + SUPPORT_TOLERANCE, box.minZ + COLLISION_EPSILON, box.maxX - COLLISION_EPSILON, box.maxY - COLLISION_EPSILON, box.maxZ - COLLISION_EPSILON);
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int x = Mth.floor(body.minX); x <= Mth.floor(body.maxX); x++) {
            for (int y = Mth.floor(body.minY) - 1; y <= Mth.floor(body.maxY); y++) {
                for (int z = Mth.floor(body.minZ); z <= Mth.floor(body.maxZ); z++) {
                    BlockState state = level.getBlockState(cursor.set(x, y, z));
                    if (state.isAir()) continue;
                    for (AABB part : BlockProfiles.collisionBoxes(level, cursor, state, context)) {
                        if (body.intersects(part.minX + x, part.minY + y, part.minZ + z, part.maxX + x, part.maxY + y, part.maxZ + z)) return false;
                    }
                }
            }
        }
        return true;
    }

    private static double takeoffEdge(BlockGetter level, BlockPos from, BlockPos to, double startX, double startZ, double dirX, double dirZ, double halfWidth) {
        if (isObstructed(level, from, to)) return cellLimit(from, startX, startZ, dirX, dirZ, halfWidth + OBSTACLE_GAP);
        double footing = supportFooting(level, from, startX, startZ, halfWidth, dirX, dirZ) - LANDING_OVERLAP;
        if (!hasHazardousFloor(level, from, exitCell(from, to))) return footing;
        return Math.min(footing, cellLimit(from, startX, startZ, dirX, dirZ, HAZARD_FLOOR_INSET));
    }

    private static double cellLimit(BlockPos cell, double startX, double startZ, double dirX, double dirZ, double inset) {
        double limitX = Math.abs(dirX) > COLLISION_EPSILON ? ((dirX > 0.0D ? cell.getX() + 1.0D - startX : startX - cell.getX()) - inset) / Math.abs(dirX) : Double.MAX_VALUE;
        double limitZ = Math.abs(dirZ) > COLLISION_EPSILON ? ((dirZ > 0.0D ? cell.getZ() + 1.0D - startZ : startZ - cell.getZ()) - inset) / Math.abs(dirZ) : Double.MAX_VALUE;
        return Math.min(limitX, limitZ);
    }

    private static boolean hasHazardousFloor(BlockGetter level, BlockPos from, BlockPos exit) {
        BlockPos support = BlockProfiles.supportPos(level, exit);
        if (BlockProfiles.hazardOf(level, support) == BlockProfiles.Hazard.NONE) return false;
        VoxelShape shape = BlockProfiles.collisionShape(level, support, level.getBlockState(support), CollisionContext.empty());
        return !shape.isEmpty() && Math.abs(support.getY() + shape.max(Direction.Axis.Y) - BlockProfiles.floorLevel(level, from)) <= SUPPORT_TOLERANCE;
    }

    private static double supportFooting(BlockGetter level, BlockPos from, double startX, double startZ, double halfWidth, double dirX, double dirZ) {
        BlockPos support = BlockProfiles.supportPos(level, from);
        BlockState state = level.getBlockState(support);
        double floor = BlockProfiles.floorLevel(level, from);
        double extentX = Double.NEGATIVE_INFINITY;
        double extentZ = Double.NEGATIVE_INFINITY;
        for (AABB part : BlockProfiles.collisionBoxes(level, support, state, CollisionContext.empty())) {
            AABB moved = part.move(support);
            if (Math.abs(moved.maxY - floor) > SUPPORT_TOLERANCE) continue;
            extentX = Math.max(extentX, dirX >= 0.0D ? moved.maxX - startX : startX - moved.minX);
            extentZ = Math.max(extentZ, dirZ >= 0.0D ? moved.maxZ - startZ : startZ - moved.minZ);
        }
        if (extentX == Double.NEGATIVE_INFINITY) return LeapPhysics.footing(halfWidth, dirX, dirZ);
        double limitX = Math.abs(dirX) > COLLISION_EPSILON ? (extentX + halfWidth) / Math.abs(dirX) : Double.MAX_VALUE;
        double limitZ = Math.abs(dirZ) > COLLISION_EPSILON ? (extentZ + halfWidth) / Math.abs(dirZ) : Double.MAX_VALUE;
        return Math.min(limitX, limitZ);
    }

    private static boolean isObstructed(BlockGetter level, BlockPos from, BlockPos to) {
        BlockPos exit = exitCell(from, to);
        if (BlockProfiles.hazardOf(level, exit) != BlockProfiles.Hazard.NONE) return true;
        return obstacleTop(level, exit) > BlockProfiles.floorLevel(level, from) + COLLISION_EPSILON;
    }

    private static BlockPos exitCell(BlockPos from, BlockPos to) {
        int dx = to.getX() - from.getX();
        int dz = to.getZ() - from.getZ();
        int absX = Math.abs(dx);
        int absZ = Math.abs(dz);
        return from.offset(absX >= absZ ? Integer.signum(dx) : 0, 0, absZ >= absX ? Integer.signum(dz) : 0);
    }

    private static double obstacleTop(BlockGetter level, BlockPos cell) {
        double top = Double.NEGATIVE_INFINITY;
        BlockProfile profile = BlockProfiles.at(level, cell);
        if (profile.shape() != BlockProfile.Shape.EMPTY) top = cell.getY() + profile.floor();
        FluidState fluid = level.getFluidState(cell);
        if (!fluid.isEmpty()) top = Math.max(top, cell.getY() + fluid.getHeight(level, cell));
        return top;
    }

    public static boolean isReachable(double distance, double dirX, double dirZ, double rise, Jumper jumper, boolean climbing) {
        int ticks = LeapPhysics.airTicks(rise);
        if (ticks < 2) return false;
        double edge = climbing ? 0.0D : LeapPhysics.takeoffEdge(jumper.halfWidth(), dirX, dirZ);
        double need = distance - edge - LeapPhysics.landingReach(jumper.halfWidth(), dirX, dirZ);
        if (need <= MAX_STANDING_SPEED * (ticks - 1)) return true;
        return !climbing && runDistance(jumper.runSpeed(), ticks - 1) >= need && isWithinPlayerReach(distance, Math.max(Math.abs(dirX), Math.abs(dirZ)), rise);
    }

    public static RunUpGround scanRunUp(PathfindingContext context, BlockPos takeoff, Line line, double halfWidth, double step, double maxDistance) {
        BlockGetter level = context.level();
        double startX = line.startX();
        double startZ = line.startZ();
        double dirX = line.dirX();
        double dirZ = line.dirZ();
        double edge = line.edge();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        double speedRatio = groundSpeedRatio(level, takeoff);
        double retention = groundRetention(level, takeoff);
        double free = 0.0D;
        for (double distance = step; distance <= maxDistance + COLLISION_EPSILON; distance += step) {
            double pointX = startX + dirX * (edge - distance);
            double pointZ = startZ + dirZ * (edge - distance);
            for (int corner = 0; corner < 4; corner++) {
                int x = Mth.floor(pointX + ((corner & 1) == 0 ? -halfWidth : halfWidth));
                int z = Mth.floor(pointZ + ((corner & 2) == 0 ? -halfWidth : halfWidth));
                if (x == takeoff.getX() && z == takeoff.getZ()) continue;
                if ((x + 0.5D - startX) * dirX + (z + 0.5D - startZ) * dirZ > 0.5D) continue;
                PathType type = WalkNodeEvaluator.getPathTypeStatic(context, cursor.set(x, takeoff.getY(), z));
                if (type != PathType.WALKABLE && type != PathType.WATER_BORDER) return new RunUpGround(free, speedRatio, retention);
                cursor.set(x, takeoff.getY() + 1, z);
                if (!level.getBlockState(cursor).getCollisionShape(level, cursor).isEmpty()) return new RunUpGround(free, speedRatio, retention);
                cursor.set(x, takeoff.getY(), z);
                speedRatio = Math.min(speedRatio, groundSpeedRatio(level, cursor));
                retention = Math.max(retention, groundRetention(level, cursor));
            }
            free = distance;
        }
        return new RunUpGround(free, speedRatio, retention);
    }

    private static double groundSpeedRatio(BlockGetter level, BlockPos feet) {
        double friction = groundFriction(level, feet);
        double retention = AIR_FRICTION * friction * groundSpeedFactor(level, feet);
        double acceleration = MOB_ACCELERATION / (friction * friction * friction);
        return acceleration * (1.0D - NORMAL_RETENTION) / (1.0D - retention);
    }

    private static double groundRetention(BlockGetter level, BlockPos feet) {
        return AIR_FRICTION * groundFriction(level, feet) * groundSpeedFactor(level, feet);
    }

    private static double groundFriction(BlockGetter level, BlockPos feet) {
        return Mth.clamp(BlockProfiles.at(level, BlockProfiles.supportPos(level, feet)).friction(), 0.1D, 0.99D);
    }

    private static double groundSpeedFactor(BlockGetter level, BlockPos feet) {
        float own = BlockProfiles.at(level, feet).speedFactor();
        return own != 1.0F ? own : BlockProfiles.at(level, BlockProfiles.supportPos(level, feet)).speedFactor();
    }

    public static boolean isLadder(BlockGetter level, BlockPos pos) {
        return level.getBlockState(pos).getBlock() instanceof LadderBlock;
    }

    private static @Nullable Plan planStanding(BlockGetter level, Geometry geometry) {
        int ticks = LeapPhysics.airTicks(geometry.rise());
        int hold = geometry.hold();
        if (hold < 0 || ticks - 1 - hold < 1) return null;
        double speed = standingSpeed(geometry, ticks, hold);
        Plan plan = speed < MAX_STANDING_SPEED ? simulatePlan(level, geometry, new Stride(Mode.STANDING, speed, hold)) : null;
        return plan != null ? plan : simulatePlan(level, geometry, new Stride(Mode.STANDING, MAX_STANDING_SPEED, hold));
    }

    private static double standingSpeed(Geometry geometry, int ticks, int hold) {
        double speed = Math.max(MIN_STANDING_SPEED, geometry.target() / (ticks - 1 - hold));
        int up = LeapPhysics.riseTicks(geometry.rise() + RISE_MARGIN);
        if (geometry.rise() > STEP_HEIGHT && up > hold) {
            speed = Math.min(speed, Math.max(MIN_STANDING_SPEED, (geometry.target() - geometry.footing()) / (up - hold)));
        }
        return speed;
    }

    public static List<String> explain(BlockGetter level, BlockPos from, BlockPos to, Jumper jumper, double runSpeed) {
        List<String> lines = new ArrayList<>();
        Geometry geometry = Geometry.between(level, from, to, jumper);
        if (geometry == null) {
            lines.add("Simulation: takeoff and landing are the same column");
            return lines;
        }
        lines.add(String.format(Locale.ROOT, "Simulation: %s, takeoff floor %.3f, landing floor %.3f, rise %.3f, edge %.2f, hold %d, aiming at %.2f %.2f",
                geometry.landing().name().toLowerCase(Locale.ROOT), geometry.startY(), geometry.landingY(), geometry.rise(), geometry.distance() - geometry.target(), geometry.hold(),
                geometry.endX() - geometry.to().getX(), geometry.endZ() - geometry.to().getZ()));
        int ticks = LeapPhysics.airTicks(geometry.rise());
        int hold = geometry.hold();
        if (hold < 0) {
            lines.add("  standing: obstacle in the first cell is too tall to hop over");
        } else if (ticks < 2 || ticks - 1 - hold < 1) {
            lines.add("  standing: landing is higher than the top of the jump");
        } else {
            double speed = standingSpeed(geometry, ticks, hold);
            if (speed < MAX_STANDING_SPEED) lines.add(String.format(Locale.ROOT, "  standing %.3f: %s", speed, trace(level, geometry, new Stride(Mode.STANDING, speed, hold))));
            lines.add(String.format(Locale.ROOT, "  standing %.3f: %s", MAX_STANDING_SPEED, trace(level, geometry, new Stride(Mode.STANDING, MAX_STANDING_SPEED, hold))));
        }
        if (geometry.climbing()) {
            lines.add("  run-up: not from a ladder");
        } else if (!isWithinPlayerReach(geometry.distance(), geometry.maxComponent(), geometry.rise())) {
            lines.add("  run-up: farther than a running player can jump");
        } else if (runSpeed <= 0.0D) {
            lines.add("  run-up: no room to run up");
        } else {
            lines.add(String.format(Locale.ROOT, "  run-up %.3f: %s", runSpeed, trace(level, geometry, new Stride(Mode.RUN_UP, runSpeed, 0))));
        }
        return lines;
    }

    private static String trace(BlockGetter level, Geometry geometry, Stride stride) {
        Trace trace = new Trace();
        Flight flight = simulate(level, geometry, stride, trace);
        return flight != null ? String.format(Locale.ROOT, "lands on tick %d, fall %.2f", flight.ticks(), flight.fall()) : "fails, " + trace.reason;
    }

    private static final class Trace {
        private String reason = "flight too long";
    }

    private static void fail(@Nullable Trace trace, String reason) {
        if (trace != null) trace.reason = reason;
    }

    private static @Nullable Plan simulatePlan(BlockGetter level, Geometry geometry, Stride stride) {
        Flight flight = simulate(level, geometry, stride, null);
        if (flight == null) return null;
        double required = stride.mode() == Mode.RUN_UP ? requiredRunSpeed(geometry.target() - geometry.reach(), flight.ticks() - 1) : 0.0D;
        return new Plan(geometry.landing(), stride.mode(), stride.speed(), stride.hold(), flight.ticks(), required, flight.fall(), geometry.rise(), flight.landingY(),
                flight.fallDistanceMultiplier(), flight.fallDamageMultiplier(), flight.precise());
    }

    private static @Nullable Flight simulate(BlockGetter level, Geometry geometry, Stride stride, @Nullable Trace trace) {
        boolean ignoreLadders = geometry.climbing() || geometry.landing() == Landing.LADDER;
        CollisionContext context = geometry.context();
        AABB box = geometry.boxAt(geometry.startX(), geometry.startY(), geometry.startZ());
        double velocity = LeapPhysics.JUMP_VELOCITY;
        double covered = 0.0D;
        double apex = geometry.startY();
        for (int tick = 1; tick <= LeapPhysics.MAX_TICKS; tick++) {
            double centerX = geometry.startX() + geometry.dirX() * covered;
            double centerZ = geometry.startZ() + geometry.dirZ() * covered;
            boolean climbing = geometry.climbing() && isLadder(level, BlockPos.containing(centerX, box.minY, centerZ));

            double moveY = collide(level, box, Direction.Axis.Y, velocity, ignoreLadders, context);
            box = box.move(0.0D, moveY, 0.0D);
            if (Math.abs(moveY - velocity) > COLLISION_EPSILON) {
                if (velocity < 0.0D) return land(level, geometry, box, centerX, centerZ, tick, apex, trace);
                velocity = 0.0D;
            }
            if (!climbing) apex = Math.max(apex, box.minY);
            if (geometry.landing() == Landing.WATER && box.minY <= geometry.landingY() && geometry.isOver(centerX, centerZ, 0.0D)) {
                return new Flight(tick, 0.0D, geometry.to().getY(), 1.0F, 1.0F, false);
            }
            if (geometry.landing() == Landing.LADDER && geometry.isInLandingColumn(centerX, centerZ) && isLadder(level, BlockPos.containing(centerX, box.minY, centerZ))) {
                return new Flight(tick, 0.0D, Mth.floor(box.minY), 1.0F, 1.0F, false);
            }
            if (geometry.landing() != Landing.WATER && isInFluid(level, centerX, box.minY, centerZ)) {
                fail(trace, "fell into a fluid on tick " + tick);
                return null;
            }

            double step = stride.take(geometry.target() - covered, climbing ? CLIMBING_STEP / geometry.maxComponent() : Double.MAX_VALUE);
            double moveX = geometry.dirX() * step;
            double moveZ = geometry.dirZ() * step;
            if (step > 0.0D && collidesHorizontally(level, box, moveX, moveZ, ignoreLadders, context)) {
                fail(trace, String.format(Locale.ROOT, "hit something sideways on tick %d at %.2f %.2f %.2f", tick, centerX, box.minY, centerZ));
                return null;
            }
            box = box.move(moveX, 0.0D, moveZ);
            covered += step;

            velocity = (velocity - LeapPhysics.GRAVITY) * LeapPhysics.DRAG;
            if (box.minY < geometry.missY()) {
                fail(trace, "fell past the landing on tick " + tick);
                return null;
            }
        }
        return null;
    }

    private static @Nullable Flight land(BlockGetter level, Geometry geometry, AABB box, double centerX, double centerZ, int tick, double apex, @Nullable Trace trace) {
        double support = box.minY;
        if (geometry.landing() != Landing.GROUND) {
            fail(trace, String.format(Locale.ROOT, "touched ground at %.3f on tick %d before reaching the %s", support, tick, geometry.landing().name().toLowerCase(Locale.ROOT)));
            return null;
        }
        if (support > geometry.landingY() + SUPPORT_TOLERANCE || support < geometry.landingY() - UNEVEN_DROP - SUPPORT_TOLERANCE) {
            fail(trace, String.format(Locale.ROOT, "touched ground at %.3f on tick %d at %.2f %.2f, landing floor is %.3f", support, tick, centerX, centerZ, geometry.landingY()));
            return null;
        }
        if (!geometry.isOver(centerX, centerZ, LANDING_OVERLAP)) {
            fail(trace, String.format(Locale.ROOT, "touched down on tick %d at %.2f %.2f, not over the landing block", tick, centerX, centerZ));
            return null;
        }
        Footing footing = footing(level, box, support, geometry.context());
        if (footing.forbidden()) {
            fail(trace, "landing block is tagged no_landing or bouncy");
            return null;
        }
        boolean precise = footing.share() < BlockProfile.MIN_SUPPORT;
        if (precise && footing.area() < MIN_PRECISE_AREA) {
            fail(trace, String.format(Locale.ROOT, "support is too small: %.3f of a block", footing.area()));
            return null;
        }
        if (precise && (Math.abs(centerX - geometry.endX()) > PRECISE_TOLERANCE || Math.abs(centerZ - geometry.endZ()) > PRECISE_TOLERANCE)) {
            fail(trace, String.format(Locale.ROOT, "small support (%.0f%% of the hitbox) but touched down %.2f %.2f off the standing point", footing.share() * 100.0D,
                    centerX - geometry.endX(), centerZ - geometry.endZ()));
            return null;
        }
        return new Flight(tick, apex - support, geometry.to().getY(), footing.fallDistanceMultiplier(), footing.fallDamageMultiplier(), precise);
    }

    private static Footing footing(BlockGetter level, AABB box, double support, CollisionContext context) {
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        int top = Mth.floor(support - SUPPORT_TOLERANCE);
        double area = 0.0D;
        double largest = 0.0D;
        boolean forbidden = false;
        float distanceMultiplier = 1.0F;
        float damageMultiplier = 1.0F;
        for (int x = Mth.floor(box.minX); x <= Mth.floor(box.maxX - COLLISION_EPSILON); x++) {
            for (int z = Mth.floor(box.minZ); z <= Mth.floor(box.maxZ - COLLISION_EPSILON); z++) {
                for (int y = top - 1; y <= top; y++) {
                    BlockState state = level.getBlockState(cursor.set(x, y, z));
                    if (state.isAir()) continue;
                    AABB[] parts = BlockProfiles.collisionBoxes(level, cursor, state, context);
                    if (parts.length == 0) continue;
                    double contact = 0.0D;
                    for (AABB part : parts) {
                        if (Math.abs(part.maxY + y - support) > SUPPORT_TOLERANCE) continue;
                        double width = Math.min(part.maxX + x, box.maxX) - Math.max(part.minX + x, box.minX);
                        double depth = Math.min(part.maxZ + z, box.maxZ) - Math.max(part.minZ + z, box.minZ);
                        if (width > 0.0D && depth > 0.0D) contact += width * depth;
                    }
                    if (contact <= 0.0D) continue;
                    area += contact;
                    BlockProfile profile = BlockProfiles.of(state);
                    if (profile.isUnsafeToLand()) forbidden = true;
                    if (contact > largest) {
                        largest = contact;
                        distanceMultiplier = profile.fallDistanceMultiplier();
                        damageMultiplier = profile.fallDamageMultiplier();
                    }
                }
            }
        }
        double footprint = (box.maxX - box.minX) * (box.maxZ - box.minZ);
        return new Footing(area, area / footprint, forbidden, distanceMultiplier, damageMultiplier);
    }

    private static boolean collidesHorizontally(BlockGetter level, AABB box, double moveX, double moveZ, boolean ignoreLadders, CollisionContext context) {
        boolean xFirst = Math.abs(moveX) >= Math.abs(moveZ);
        Direction.Axis first = xFirst ? Direction.Axis.X : Direction.Axis.Z;
        Direction.Axis second = xFirst ? Direction.Axis.Z : Direction.Axis.X;
        double firstMove = xFirst ? moveX : moveZ;
        double secondMove = xFirst ? moveZ : moveX;
        if (Math.abs(collide(level, box, first, firstMove, ignoreLadders, context) - firstMove) > COLLISION_EPSILON) return true;
        AABB moved = xFirst ? box.move(moveX, 0.0D, 0.0D) : box.move(0.0D, 0.0D, moveZ);
        return Math.abs(collide(level, moved, second, secondMove, ignoreLadders, context) - secondMove) > COLLISION_EPSILON;
    }

    private static double collide(BlockGetter level, AABB box, Direction.Axis axis, double distance, boolean ignoreLadders, CollisionContext context) {
        if (Math.abs(distance) < COLLISION_EPSILON) return 0.0D;
        AABB swept = box.expandTowards(axis == Direction.Axis.X ? distance : 0.0D, axis == Direction.Axis.Y ? distance : 0.0D, axis == Direction.Axis.Z ? distance : 0.0D);
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        double allowed = distance;
        for (int x = Mth.floor(swept.minX - COLLISION_EPSILON); x <= Mth.floor(swept.maxX + COLLISION_EPSILON); x++) {
            for (int y = Mth.floor(swept.minY - COLLISION_EPSILON) - 1; y <= Mth.floor(swept.maxY + COLLISION_EPSILON); y++) {
                for (int z = Mth.floor(swept.minZ - COLLISION_EPSILON); z <= Mth.floor(swept.maxZ + COLLISION_EPSILON); z++) {
                    BlockState state = level.getBlockState(cursor.set(x, y, z));
                    if (state.isAir() || (ignoreLadders && state.getBlock() instanceof LadderBlock)) continue;
                    VoxelShape shape = BlockProfiles.collisionShape(level, cursor, state, context);
                    if (shape.isEmpty()) continue;
                    allowed = shape.collide(axis, box.move(-x, -y, -z), allowed);
                    if (Math.abs(allowed) < COLLISION_EPSILON) return 0.0D;
                }
            }
        }
        return allowed;
    }

    private static boolean isInFluid(BlockGetter level, double x, double y, double z) {
        BlockPos pos = BlockPos.containing(x, y, z);
        FluidState fluid = level.getFluidState(pos);
        return !fluid.isEmpty() && y < pos.getY() + fluid.getHeight(level, pos);
    }

    private static boolean isWithinPlayerReach(double distance, double maxComponent, double rise) {
        int ticks = LeapPhysics.airTicks(rise);
        return ticks > 1 && runDistance(PLAYER_RUN_SPEED, ticks - 1) >= distance - 2.0D * PLAYER_REACH / maxComponent;
    }

    private static double runAirAcceleration(double runSpeed) {
        return PLAYER_AIR_ACCELERATION * runSpeed / PLAYER_RUN_SPEED;
    }

    private static double runDistance(double runSpeed, int moves) {
        Stride stride = new Stride(Mode.RUN_UP, runSpeed, 0);
        double distance = 0.0D;
        for (int i = 0; i < moves; i++) {
            distance += stride.take(Double.MAX_VALUE, Double.MAX_VALUE);
        }
        return distance;
    }

    private static double requiredRunSpeed(double distance, int moves) {
        if (moves <= 0) return 0.0D;
        double base = runDistance(0.0D, moves);
        double slope = runDistance(1.0D, moves) - base;
        return Math.max(0.0D, (distance - base) / slope);
    }

    private record Geometry(Landing landing, BlockPos to, boolean climbing, double startX, double startY, double startZ, double landingY,
                            double dirX, double dirZ, double distance, double target, double endX, double endZ, double footing, double reach, int hold,
                            double halfWidth, double height, CollisionContext context) {

        private static @Nullable Geometry between(BlockGetter level, BlockPos from, BlockPos to, Jumper jumper) {
            Line line = line(level, from, to, jumper);
            if (line == null) return null;
            boolean climbing = isLadder(level, from);
            double startY = climbing ? from.getY() : BlockProfiles.floorLevel(level, from);
            return create(level, from, to, climbing, line.startX() + line.dirX() * line.edge(), startY, line.startZ() + line.dirZ() * line.edge(),
                    line.dirX(), line.dirZ(), line.distance(), line.distance() - line.edge(), line.endX(), line.endZ(), jumper);
        }

        private static @Nullable Geometry at(BlockGetter level, BlockPos from, Vec3 position, BlockPos to, Jumper jumper) {
            Vec3 end = endPoint(level, to, jumper);
            double dx = end.x - position.x;
            double dz = end.z - position.z;
            double distance = Math.sqrt(dx * dx + dz * dz);
            if (distance < MIN_DISTANCE) return null;
            boolean climbing = isLadder(level, BlockPos.containing(position));
            return create(level, from, to, climbing, position.x, position.y, position.z, dx / distance, dz / distance, distance, distance, end.x, end.z, jumper);
        }

        private static Geometry create(BlockGetter level, BlockPos from, BlockPos to, boolean climbing, double startX, double startY, double startZ, double dirX, double dirZ,
                                       double distance, double target, double endX, double endZ, Jumper jumper) {
            Landing landing = Landing.of(level, to);
            double landingY = switch (landing) {
                case GROUND -> BlockProfiles.floorLevel(level, to);
                case WATER -> to.getY() + level.getFluidState(to).getHeight(level, to);
                case LADDER -> to.getY();
            };
            int hold = 0;
            double obstacle = climbing ? Double.NEGATIVE_INFINITY : obstacleTop(level, exitCell(from, to));
            if (obstacle > startY + COLLISION_EPSILON) {
                int up = LeapPhysics.riseTicks(obstacle - startY + OBSTACLE_MARGIN);
                hold = up < 0 ? -1 : up - 1;
            }
            double halfWidth = jumper.halfWidth();
            return new Geometry(landing, to, climbing, startX, startY, startZ, landingY, dirX, dirZ, distance, target, endX, endZ,
                    LeapPhysics.footing(halfWidth, dirX, dirZ), LeapPhysics.landingReach(halfWidth, dirX, dirZ), hold, halfWidth, jumper.height(), jumper.context());
        }

        private double rise() {
            return this.landingY - this.startY;
        }

        private double maxComponent() {
            return Math.max(Math.abs(this.dirX), Math.abs(this.dirZ));
        }

        private double missY() {
            return this.landing == Landing.LADDER ? this.landingY - LADDER_MISS_DEPTH : Math.min(this.startY, this.landingY) - MISS_DEPTH;
        }

        private AABB boxAt(double x, double y, double z) {
            return new AABB(x - this.halfWidth, y, z - this.halfWidth, x + this.halfWidth, y + this.height, z + this.halfWidth);
        }

        private boolean isOver(double x, double z, double margin) {
            double reach = 0.5D + this.halfWidth - margin;
            return Math.abs(x - (this.to.getX() + 0.5D)) < reach && Math.abs(z - (this.to.getZ() + 0.5D)) < reach;
        }

        private boolean isInLandingColumn(double x, double z) {
            return Mth.floor(x) == this.to.getX() && Mth.floor(z) == this.to.getZ();
        }
    }
}
