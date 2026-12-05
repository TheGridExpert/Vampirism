package de.teamlapen.vampirism.common.world.entity.hunter.gaze;

import de.teamlapen.vampirism.common.world.entity.ai.navigation.BlockProfiles;
import de.teamlapen.vampirism.common.world.entity.ai.navigation.HunterNodeEvaluator;
import de.teamlapen.vampirism.common.world.entity.ai.navigation.LeapSimulator;
import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import it.unimi.dsi.fastutil.doubles.DoubleArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

public final class PathTerrain {

    private static final double RANGE = 12.0D;
    private static final double CLUSTER_GAP = 3.0D;
    private static final double WINDOW = 6.0D;
    private static final double SIGNIFICANT = 0.25D;
    private static final double SLOPE = 2.0D;
    private static final double STEP_HEIGHT = 1.05D;
    private static final double DROP = 2.0D;
    private static final double WHOLE_TOLERANCE = 0.05D;
    private static final int EDGE_DEPTH = 3;
    private static final double EDGE_OFFSET = 0.5D;
    private static final int MAX_GAP_DEPTH = 8;

    public enum Type {
        FLAT, STEP, ASCENT, DESCENT, ROUGH, EDGE
    }

    public record Segment(Type type, int from, int to, int peak, boolean ladder, boolean leap, boolean drop, boolean rough, BlockPos origin) {
    }

    private final Level level;
    private final Path path;
    private final int first;
    private final Vec3[] floors;
    private final double[] distances;
    private final boolean[] ladders;
    private final @Nullable Vec3[] edges;
    private final List<Segment> segments = new ArrayList<>();

    private PathTerrain(Level level, Path path, int first, List<Vec3> floors, DoubleArrayList distances) {
        this.level = level;
        this.path = path;
        this.first = first;
        this.floors = floors.toArray(new Vec3[0]);
        this.distances = distances.toDoubleArray();
        this.ladders = new boolean[this.floors.length];
        this.edges = new Vec3[this.floors.length];
        for (int i = 0; i < this.floors.length; i++) {
            this.ladders[i] = LeapSimulator.isLadder(level, node(i).asBlockPos());
        }
        findSlopes();
        findEdges();
    }

    public static @Nullable PathTerrain analyze(Hunter hunter) {
        Path path = hunter.getNavigation().getPath();
        if (path == null || path.isDone()) return null;
        Level level = hunter.level();
        int next = path.getNextNodeIndex();
        int first = Math.max(0, next - 1);
        List<Vec3> floors = new ArrayList<>();
        DoubleArrayList distances = new DoubleArrayList();
        double total = 0.0D;
        double start = 0.0D;
        for (int i = first; i < path.getNodeCount(); i++) {
            Node node = path.getNode(i);
            Vec3 floor = LeapSimulator.isLadder(level, node.asBlockPos()) ? new Vec3(node.x + 0.5D, node.y, node.z + 0.5D) : floorPoint(level, node);
            if (!floors.isEmpty()) total += floors.getLast().distanceTo(floor);
            floors.add(floor);
            distances.add(total);
            if (i == next) start = total - hunter.position().distanceTo(floor);
            if (i > next && total - start > RANGE) break;
        }
        return new PathTerrain(level, path, first, floors, distances);
    }

    private void findSlopes() {
        int count = this.floors.length;
        int k = 0;
        while (k < count - 1) {
            if (!isSignificant(k)) {
                k++;
                continue;
            }
            if (isLadderMove(k)) {
                int end = k;
                while (end + 1 < count - 1 && isLadderMove(end + 1)) end++;
                Type type = height(end + 1) > height(k) ? Type.ASCENT : Type.DESCENT;
                this.segments.add(new Segment(type, k, end + 1, end + 1, true, false, false, false, origin(k)));
                k = end + 1;
                continue;
            }
            double rise = height(k + 1) - height(k);
            if (isLeap(k)) {
                this.segments.add(new Segment(rise >= 1.0D - WHOLE_TOLERANCE ? Type.ASCENT : Type.DESCENT, k, k + 1, k + 1, false, true, false, false, origin(k)));
                k++;
                continue;
            }
            if (rise <= -DROP) {
                this.segments.add(new Segment(Type.DESCENT, k, k + 1, k + 1, false, false, true, false, origin(k)));
                k++;
                continue;
            }
            int end = k;
            for (int scan = k + 1; scan < count - 1 && this.distances[scan] - this.distances[end + 1] <= CLUSTER_GAP; scan++) {
                if (!isSignificant(scan)) continue;
                if (isSpecial(scan)) break;
                end = scan;
            }
            this.segments.add(classify(k, end + 1));
            k = end + 1;
        }
    }

    private Segment classify(int from, int to) {
        int transitions = 0;
        int turns = 0;
        double lastSign = 0.0D;
        boolean partial = false;
        for (int t = from; t < to; t++) {
            double rise = height(t + 1) - height(t);
            if (Math.abs(rise) < SIGNIFICANT) continue;
            transitions++;
            double sign = Math.signum(rise);
            if (lastSign != 0.0D && sign != lastSign) turns++;
            lastSign = sign;
            if (Math.abs(rise - Math.rint(rise)) > WHOLE_TOLERANCE) partial = true;
        }
        double climb = 0.0D;
        double fall = 0.0D;
        int highest = from;
        int lowest = from;
        for (int i = from; i <= to; i++) {
            if (height(i) > height(highest)) highest = i;
            if (height(i) < height(lowest)) lowest = i;
            for (int j = i + 1; j <= to && this.distances[j] - this.distances[i] <= WINDOW; j++) {
                climb = Math.max(climb, height(j) - height(i));
                fall = Math.max(fall, height(i) - height(j));
            }
        }
        double net = height(to) - height(from);
        boolean rough = turns > 0 || partial;
        if (climb >= SLOPE && net > 0.0D) return new Segment(Type.ASCENT, from, to, highest, false, false, false, rough, origin(from));
        if (fall >= SLOPE && net < 0.0D) return new Segment(Type.DESCENT, from, to, lowest, false, false, false, rough, origin(from));
        if (transitions == 1 && Math.abs(net) <= STEP_HEIGHT) return new Segment(Type.STEP, from, to, to, false, false, false, false, origin(from));
        return new Segment(Type.ROUGH, from, to, to, false, false, false, true, origin(from));
    }

    private void findEdges() {
        int count = this.floors.length;
        for (int i = 0; i < count; i++) {
            BlockPos pos = node(i).asBlockPos();
            if (this.ladders[i] || !this.level.getFluidState(pos).isEmpty()) continue;
            for (Direction direction : Direction.Plane.HORIZONTAL) {
                BlockPos side = pos.relative(direction);
                if (isOnPath(i - 1, side) || isOnPath(i + 1, side) || !isEdge(side)) continue;
                this.edges[i] = this.floors[i].add(direction.getStepX() * EDGE_OFFSET, 0.0D, direction.getStepZ() * EDGE_OFFSET);
                break;
            }
        }
        int i = 0;
        while (i < count) {
            if (this.edges[i] == null) {
                i++;
                continue;
            }
            int end = i;
            while (end + 1 < count && this.edges[end + 1] != null) end++;
            this.segments.add(new Segment(Type.EDGE, i, end, i, false, false, false, false, origin(i)));
            i = end + 1;
        }
    }

    private boolean isOnPath(int index, BlockPos column) {
        int nodeIndex = this.first + index;
        if (nodeIndex < 0 || nodeIndex >= this.path.getNodeCount()) return false;
        Node node = this.path.getNode(nodeIndex);
        return node.x == column.getX() && node.z == column.getZ();
    }

    private boolean isEdge(BlockPos side) {
        if (!this.level.getFluidState(side).isEmpty() || !this.level.getFluidState(side.below()).isEmpty()) return true;
        for (int depth = 0; depth <= EDGE_DEPTH; depth++) {
            BlockPos pos = side.below(depth);
            if (!this.level.getBlockState(pos).getCollisionShape(this.level, pos).isEmpty()) return false;
        }
        return true;
    }

    private boolean isSignificant(int k) {
        return Math.abs(height(k + 1) - height(k)) >= SIGNIFICANT || isLeap(k) || isLadderMove(k);
    }

    private boolean isSpecial(int k) {
        return isLeap(k) || isLadderMove(k) || height(k + 1) - height(k) <= -DROP;
    }

    private boolean isLeap(int k) {
        return HunterNodeEvaluator.isLeap(node(k), node(k + 1));
    }

    private boolean isLadderMove(int k) {
        return (this.ladders[k] || this.ladders[k + 1]) && !isLeap(k) && Math.abs(height(k + 1) - height(k)) >= SIGNIFICANT;
    }

    private double height(int index) {
        return this.floors[index].y;
    }

    private BlockPos origin(int index) {
        return node(index).asBlockPos();
    }

    public Node node(int index) {
        return this.path.getNode(this.first + index);
    }

    public boolean isFor(@Nullable Path path) {
        return this.path == path;
    }

    public double progress(Hunter hunter) {
        int local = Mth.clamp(this.path.getNextNodeIndex() - this.first, 0, this.floors.length - 1);
        return this.distances[local] - hunter.position().distanceTo(this.floors[local]);
    }

    public int size() {
        return this.floors.length;
    }

    public double distance(int index) {
        return this.distances[index];
    }

    public Vec3 floor(int index) {
        return this.floors[Mth.clamp(index, 0, this.floors.length - 1)];
    }

    public @Nullable Vec3 edge(int index) {
        return this.edges[index];
    }

    public List<Segment> segments() {
        return this.segments;
    }

    public @Nullable Segment slopeAt(double progress) {
        for (Segment segment : this.segments) {
            if (segment.type() == Type.STEP || segment.type() == Type.EDGE) continue;
            if (this.distances[segment.from()] <= progress && progress <= this.distances[segment.to()]) return segment;
        }
        return null;
    }

    public @Nullable Segment edgeAt(double progress) {
        for (Segment segment : this.segments) {
            if (segment.type() == Type.EDGE && this.distances[segment.from()] - 1.0D <= progress && progress <= this.distances[segment.to()] + 0.5D) return segment;
        }
        return null;
    }

    public Vec3 lip(int from) {
        Vec3 high = floor(from);
        Vec3 low = floor(from + 1);
        return new Vec3((high.x + low.x) * 0.5D, high.y, (high.z + low.z) * 0.5D);
    }

    public Vec3 gapBottom(int from) {
        Node a = node(from);
        Node b = node(Math.min(from + 1, this.floors.length - 1));
        int x = Math.floorDiv(a.x + b.x, 2);
        int z = Math.floorDiv(a.z + b.z, 2);
        int top = Math.min(a.y, b.y) - 1;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int y = top; y > top - MAX_GAP_DEPTH && y >= this.level.getMinY(); y--) {
            cursor.set(x, y, z);
            if (!this.level.getFluidState(cursor).isEmpty()) return new Vec3(x + 0.5D, y + this.level.getFluidState(cursor).getOwnHeight(), z + 0.5D);
            if (!this.level.getBlockState(cursor).getCollisionShape(this.level, cursor).isEmpty()) return new Vec3(x + 0.5D, y + 1.0D, z + 0.5D);
        }
        return new Vec3(x + 0.5D, top - MAX_GAP_DEPTH + 1.0D, z + 0.5D);
    }

    static Vec3 floorPoint(Level level, Node node) {
        return new Vec3(node.x + 0.5D, BlockProfiles.floorLevel(level, node.asBlockPos()), node.z + 0.5D);
    }
}
