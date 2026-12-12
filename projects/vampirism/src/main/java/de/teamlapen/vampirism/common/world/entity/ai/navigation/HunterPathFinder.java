package de.teamlapen.vampirism.common.world.entity.ai.navigation;

import de.teamlapen.vampirism.misc.mixin.accessor.PathAccessor;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.PathNavigationRegion;
import net.minecraft.world.level.pathfinder.BinaryHeap;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.NodeEvaluator;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.pathfinder.PathFinder;
import net.minecraft.world.level.pathfinder.Target;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.BooleanSupplier;

public class HunterPathFinder extends PathFinder {

    private static final float FUDGING = 1.5F;
    private static final int HAZARD_TARGET_MARGIN = 2;

    public enum Outcome {
        REACHED, BUDGET, LENGTH, CLOSED;

        public boolean isLong() {
            return this == BUDGET || this == LENGTH;
        }
    }

    private final Node[] neighbors = new Node[32];
    private final NodeEvaluator nodeEvaluator;
    private final BinaryHeap openSet = new BinaryHeap();
    private int maxVisitedNodes;
    private BooleanSupplier captureDebug = () -> false;
    private Outcome lastOutcome = Outcome.CLOSED;

    public HunterPathFinder(NodeEvaluator nodeEvaluator, int maxVisitedNodes) {
        super(nodeEvaluator, maxVisitedNodes);
        this.nodeEvaluator = nodeEvaluator;
        this.maxVisitedNodes = maxVisitedNodes;
    }

    @Override
    public void setCaptureDebug(BooleanSupplier captureDebug) {
        super.setCaptureDebug(captureDebug);
        this.captureDebug = captureDebug;
    }

    @Override
    public void setMaxVisitedNodes(int maxVisitedNodes) {
        super.setMaxVisitedNodes(maxVisitedNodes);
        this.maxVisitedNodes = maxVisitedNodes;
    }

    public Outcome lastOutcome() {
        return this.lastOutcome;
    }

    @Override
    public @Nullable Path findPath(PathNavigationRegion level, Mob entity, Set<BlockPos> targets, float maxPathLength, int reachRange, float maxVisitedNodesMultiplier) {
        Path path = findPathOnce(level, entity, targets, maxPathLength, reachRange, maxVisitedNodesMultiplier);
        if (!(this.nodeEvaluator instanceof HunterNodeEvaluator evaluator) || !shouldCrossHazards(evaluator, path, targets, reachRange)) return path;

        Outcome safeOutcome = this.lastOutcome;
        evaluator.setHazardsAllowed(true);
        Path hazardous;
        try {
            hazardous = findPathOnce(level, entity, targets, maxPathLength, reachRange, maxVisitedNodesMultiplier);
        } finally {
            evaluator.setHazardsAllowed(false);
        }
        if (hazardous != null && this.lastOutcome == Outcome.REACHED) return hazardous;
        this.lastOutcome = safeOutcome;
        return path;
    }

    private @Nullable Path findPathOnce(PathNavigationRegion level, Mob entity, Set<BlockPos> targets, float maxPathLength, int reachRange, float maxVisitedNodesMultiplier) {
        this.openSet.clear();
        this.lastOutcome = Outcome.CLOSED;
        this.nodeEvaluator.prepare(level, entity);
        Node from = this.nodeEvaluator.getStart();
        if (from == null) return null;
        Map<Target, BlockPos> tos = new HashMap<>();
        for (BlockPos pos : targets) {
            tos.put(this.nodeEvaluator.getTarget(pos.getX(), pos.getY(), pos.getZ()), pos);
        }
        Path path = search(from, tos, maxPathLength, reachRange, maxVisitedNodesMultiplier);
        this.nodeEvaluator.done();
        return path;
    }

    public @Nullable ReachField flood(PathNavigationRegion level, Mob entity, float maxPathLength, int maxNodes) {
        this.openSet.clear();
        this.nodeEvaluator.prepare(level, entity);
        Node from = this.nodeEvaluator.getStart();
        if (from == null) {
            this.nodeEvaluator.done();
            return null;
        }
        LongOpenHashSet cells = new LongOpenHashSet();
        from.g = 0.0F;
        from.f = 0.0F;
        this.openSet.insert(from);
        int count = 0;
        boolean lengthLimited = false;
        float frontier = Float.MAX_VALUE;
        while (!this.openSet.isEmpty()) {
            if (count >= maxNodes) {
                frontier = this.openSet.peek().g;
                break;
            }
            count++;
            Node current = this.openSet.pop();
            current.closed = true;
            cells.add(BlockPos.asLong(current.x, current.y, current.z));
            if (current.distanceTo(from) >= maxPathLength) {
                lengthLimited = true;
                continue;
            }
            int neighborCount = this.nodeEvaluator.getNeighbors(this.neighbors, current);
            for (int i = 0; i < neighborCount; i++) {
                Node neighbor = this.neighbors[i];
                float distance = this.distance(current, neighbor);
                neighbor.walkedDistance = current.walkedDistance + distance;
                float tentativeG = current.g + distance + neighbor.costMalus;
                if (neighbor.walkedDistance >= maxPathLength) {
                    lengthLimited = true;
                    continue;
                }
                if (!neighbor.inOpenSet() || tentativeG < neighbor.g) {
                    neighbor.cameFrom = current;
                    neighbor.g = tentativeG;
                    if (neighbor.inOpenSet()) {
                        this.openSet.changeCost(neighbor, tentativeG);
                    } else {
                        neighbor.f = tentativeG;
                        this.openSet.insert(neighbor);
                    }
                }
            }
        }
        boolean hazards = this.nodeEvaluator instanceof HunterNodeEvaluator evaluator && evaluator.hazardSeen();
        this.nodeEvaluator.done();
        return new ReachField(from.asBlockPos(), cells, frontier, maxPathLength, lengthLimited, hazards);
    }

    private boolean shouldCrossHazards(HunterNodeEvaluator evaluator, @Nullable Path path, Set<BlockPos> targets, int reachRange) {
        if (!evaluator.hazardSeen() || this.lastOutcome == Outcome.REACHED || this.lastOutcome == Outcome.BUDGET) return false;
        Node end = path != null ? path.getEndNode() : null;
        if (end == null) return true;
        for (BlockPos target : targets) {
            if (end.asBlockPos().distManhattan(target) <= reachRange + HAZARD_TARGET_MARGIN) return false;
        }
        return true;
    }

    private @Nullable Path search(Node from, Map<Target, BlockPos> targetMap, float maxPathLength, int reachRange, float maxVisitedNodesMultiplier) {
        Set<Target> targets = targetMap.keySet();
        from.g = 0.0F;
        from.h = bestH(from, targets);
        from.f = from.h;
        this.openSet.clear();
        this.openSet.insert(from);
        boolean debug = this.captureDebug.getAsBoolean();
        Set<Node> closedSet = debug ? new HashSet<>() : Set.of();
        int count = 0;
        boolean budgetSpent = false;
        boolean lengthLimited = false;
        Set<Target> reachedTargets = new HashSet<>();
        int maxVisited = (int) (this.maxVisitedNodes * maxVisitedNodesMultiplier);

        while (!this.openSet.isEmpty()) {
            count++;
            if (count >= maxVisited) {
                budgetSpent = true;
                break;
            }
            Node current = this.openSet.pop();
            current.closed = true;
            for (Target target : targets) {
                if (current.distanceManhattan(target) <= reachRange) {
                    target.setReached();
                    reachedTargets.add(target);
                }
            }
            if (!reachedTargets.isEmpty()) break;
            if (debug) closedSet.add(current);
            if (current.distanceTo(from) >= maxPathLength) {
                lengthLimited = true;
                continue;
            }
            int neighborCount = this.nodeEvaluator.getNeighbors(this.neighbors, current);
            for (int i = 0; i < neighborCount; i++) {
                Node neighbor = this.neighbors[i];
                float distance = this.distance(current, neighbor);
                neighbor.walkedDistance = current.walkedDistance + distance;
                float tentativeG = current.g + distance + neighbor.costMalus;
                if (neighbor.walkedDistance >= maxPathLength) {
                    lengthLimited = true;
                    continue;
                }
                if (!neighbor.inOpenSet() || tentativeG < neighbor.g) {
                    neighbor.cameFrom = current;
                    neighbor.g = tentativeG;
                    neighbor.h = bestH(neighbor, targets) * FUDGING;
                    if (neighbor.inOpenSet()) {
                        this.openSet.changeCost(neighbor, neighbor.g + neighbor.h);
                    } else {
                        neighbor.f = neighbor.g + neighbor.h;
                        this.openSet.insert(neighbor);
                    }
                }
            }
        }

        if (!reachedTargets.isEmpty()) {
            this.lastOutcome = Outcome.REACHED;
        } else if (budgetSpent) {
            this.lastOutcome = Outcome.BUDGET;
        } else {
            this.lastOutcome = lengthLimited ? Outcome.LENGTH : Outcome.CLOSED;
        }

        Optional<Path> best = !reachedTargets.isEmpty()
                ? reachedTargets.stream().map(target -> reconstruct(target.getBestNode(), targetMap.get(target), true)).min(Comparator.comparingInt(Path::getNodeCount))
                : targets.stream().map(target -> reconstruct(target.getBestNode(), targetMap.get(target), false))
                .min(Comparator.comparingDouble(Path::getDistToTarget).thenComparingInt(Path::getNodeCount));
        if (best.isEmpty()) return null;
        Path path = best.get();
        if (this.nodeEvaluator instanceof HunterNodeEvaluator evaluator) evaluator.annotatePassages(path);
        if (debug) ((PathAccessor) (Object) path).invokeSetDebug(this.openSet.getHeap(), closedSet.toArray(Node[]::new), targets);
        return path;
    }

    private static float bestH(Node from, Set<Target> targets) {
        float best = Float.MAX_VALUE;
        for (Target target : targets) {
            float h = from.distanceTo(target);
            target.updateBest(h, from);
            best = Math.min(h, best);
        }
        return best;
    }

    private static Path reconstruct(Node closest, BlockPos target, boolean reached) {
        List<Node> nodes = new ArrayList<>();
        Node node = closest;
        nodes.add(closest);
        while (node.cameFrom != null) {
            node = node.cameFrom;
            nodes.add(node);
        }
        return new Path(nodes.reversed(), target, reached);
    }
}
