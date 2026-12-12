package de.teamlapen.vampirism.common.world.entity.hunter.squad.march;

import de.teamlapen.vampirism.common.world.entity.ai.navigation.HunterNodeEvaluator;
import de.teamlapen.vampirism.common.world.entity.ai.navigation.PassageNode;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

public final class MarchPath {

    private static final int PROJECTION_WINDOW = 12;
    private static final double HEIGHT_WEIGHT = 2.0D;
    private static final double HEIGHT_FREE = 1.0D;
    private static final double MIN_HORIZONTAL_SQR = 0.01D;

    public enum Kind {
        LEAP, LADDER, DOOR
    }

    public record Range(double start, double end, Kind kind) {}

    public record Projection(double s, int segment, double lateral, double distance) {}

    private final List<Node> nodes;
    private final BlockPos target;
    private final boolean reached;
    private final Vec3[] points;
    private final double[] distances;
    private final Vec3[] directions;
    private final boolean[] narrow;
    private final List<Range> bottlenecks;

    private MarchPath(Level level, Path path) {
        int count = path.getNodeCount();
        this.nodes = new ArrayList<>(count);
        this.points = new Vec3[count];
        this.distances = new double[count];
        for (int i = 0; i < count; i++) {
            Node node = path.getNode(i);
            this.nodes.add(node);
            this.points[i] = Vec3.atBottomCenterOf(node.asBlockPos());
            if (i > 0) this.distances[i] = this.distances[i - 1] + this.points[i].distanceTo(this.points[i - 1]);
        }
        this.target = path.getTarget();
        this.reached = path.canReach();

        int segments = count - 1;
        this.directions = new Vec3[segments];
        this.narrow = new boolean[segments];
        Kind[] kinds = new Kind[segments];
        for (int i = 0; i < segments; i++) {
            Vec3 delta = this.points[i + 1].subtract(this.points[i]);
            this.directions[i] = delta.horizontalDistanceSqr() < MIN_HORIZONTAL_SQR ? null : new Vec3(delta.x, 0.0D, delta.z).normalize();
            kinds[i] = kindOf(level, this.nodes.get(i), this.nodes.get(i + 1));
            this.narrow[i] = kinds[i] != null;
        }
        fillDirections();

        this.bottlenecks = new ArrayList<>();
        int i = 0;
        while (i < segments) {
            if (kinds[i] == null) {
                i++;
                continue;
            }
            int end = i;
            while (end + 1 < segments && kinds[end + 1] == kinds[i]) end++;
            this.bottlenecks.add(new Range(this.distances[i], this.distances[end + 1], kinds[i]));
            i = end + 1;
        }
    }

    public static @Nullable MarchPath of(Level level, @Nullable Path path) {
        if (path == null || path.getNodeCount() < 2) return null;
        return new MarchPath(level, path);
    }

    private static @Nullable Kind kindOf(Level level, Node from, Node to) {
        if (HunterNodeEvaluator.isLeap(from, to)) return Kind.LEAP;
        if (isLadder(level, from.asBlockPos()) || isLadder(level, to.asBlockPos())) return Kind.LADDER;
        if (to instanceof PassageNode || isDoor(level, from.asBlockPos()) || isDoor(level, to.asBlockPos())) return Kind.DOOR;
        return null;
    }

    private static boolean isLadder(Level level, BlockPos pos) {
        return level.getBlockState(pos).getBlock() instanceof LadderBlock;
    }

    private static boolean isDoor(Level level, BlockPos pos) {
        Block block = level.getBlockState(pos).getBlock();
        return block instanceof DoorBlock || block instanceof FenceGateBlock;
    }

    private void fillDirections() {
        Vec3 last = null;
        for (int i = 0; i < this.directions.length; i++) {
            if (this.directions[i] != null) {
                last = this.directions[i];
            } else if (last != null) {
                this.directions[i] = last;
            }
        }
        Vec3 next = null;
        for (int i = this.directions.length - 1; i >= 0; i--) {
            if (this.directions[i] != null) {
                next = this.directions[i];
            } else {
                this.directions[i] = next != null ? next : new Vec3(1.0D, 0.0D, 0.0D);
            }
        }
    }

    public double length() {
        return this.distances[this.distances.length - 1];
    }

    public int segments() {
        return this.directions.length;
    }

    public List<Range> bottlenecks() {
        return this.bottlenecks;
    }

    public BlockPos target() {
        return this.target;
    }

    public Vec3 end() {
        return this.points[this.points.length - 1];
    }

    public int segmentAt(double s) {
        if (s <= 0.0D) return 0;
        int low = 0;
        int high = this.distances.length - 2;
        while (low < high) {
            int middle = (low + high + 1) >>> 1;
            if (this.distances[middle] <= s) {
                low = middle;
            } else {
                high = middle - 1;
            }
        }
        return low;
    }

    public Vec3 pointAt(double s) {
        if (s <= 0.0D) return this.points[0].add(this.directions[0].scale(s));
        if (s >= length()) return end();
        int segment = segmentAt(s);
        double from = this.distances[segment];
        double span = this.distances[segment + 1] - from;
        return span <= 0.0D ? this.points[segment] : this.points[segment].lerp(this.points[segment + 1], (s - from) / span);
    }

    public Vec3 directionAt(double s) {
        return this.directions[segmentAt(Mth.clamp(s, 0.0D, length()))];
    }

    public Vec3 sideAt(double s) {
        Vec3 direction = directionAt(s);
        return new Vec3(-direction.z, 0.0D, direction.x);
    }

    public boolean isNarrow(int segment) {
        return segment >= 0 && segment < this.narrow.length && this.narrow[segment];
    }

    public @Nullable Range nextBottleneck(double s) {
        for (Range range : this.bottlenecks) {
            if (range.end() > s) return range;
        }
        return null;
    }

    public Projection project(Vec3 pos, int hint) {
        int segments = segments();
        int from = hint < 0 ? 0 : Math.max(0, hint - PROJECTION_WINDOW);
        int to = hint < 0 ? segments - 1 : Math.min(segments - 1, hint + PROJECTION_WINDOW);
        double bestS = 0.0D;
        int bestSegment = 0;
        double bestDistance = Double.MAX_VALUE;
        for (int i = from; i <= to; i++) {
            Vec3 a = this.points[i];
            Vec3 b = this.points[i + 1];
            double dx = b.x - a.x;
            double dz = b.z - a.z;
            double horizontal = dx * dx + dz * dz;
            double t;
            if (horizontal < MIN_HORIZONTAL_SQR) {
                t = b.y == a.y ? 0.0D : (pos.y - a.y) / (b.y - a.y);
            } else {
                t = ((pos.x - a.x) * dx + (pos.z - a.z) * dz) / horizontal;
            }
            t = i == 0 ? Math.min(t, 1.0D) : Mth.clamp(t, 0.0D, 1.0D);
            if (i == segments - 1) t = Math.min(t, 1.0D);
            double s = this.distances[i] + t * (this.distances[i + 1] - this.distances[i]);
            Vec3 point = pointAt(s);
            double distance = Math.sqrt(point.distanceToSqr(pos.x, point.y, pos.z)) + HEIGHT_WEIGHT * Math.max(0.0D, Math.abs(pos.y - point.y) - HEIGHT_FREE);
            if (distance < bestDistance) {
                bestDistance = distance;
                bestS = s;
                bestSegment = i;
            }
        }
        Vec3 side = sideAt(bestS);
        Vec3 point = pointAt(bestS);
        double lateral = (pos.x - point.x) * side.x + (pos.z - point.z) * side.z;
        return new Projection(bestS, bestSegment, lateral, bestDistance);
    }

    public int nextNodeIndex(double s) {
        if (s < 0.0D) return 0;
        return Math.min(this.nodes.size() - 1, segmentAt(s) + 1);
    }

    public boolean isPlainBetween(int fromNode, int toNode) {
        for (int i = Math.max(0, fromNode - 1); i < toNode && i < this.narrow.length; i++) {
            if (this.narrow[i]) return false;
        }
        return true;
    }

    public Path copyPath() {
        return new Path(new ArrayList<>(this.nodes), this.target, this.reached);
    }

    public List<Vec3> points() {
        return List.of(this.points);
    }
}
