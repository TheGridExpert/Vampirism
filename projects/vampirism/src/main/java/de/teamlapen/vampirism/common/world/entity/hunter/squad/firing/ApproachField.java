package de.teamlapen.vampirism.common.world.entity.hunter.squad.firing;

import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2DoubleOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2IntMap;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.pathfinder.PathfindingContext;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.PriorityQueue;

public final class ApproachField {

    public static final int HORIZON = 240;
    public static final int RADIUS = 24;
    public static final double MELEE_REACH = 1.5D;

    private static final int MAX_GRAPH_PURSUERS = 6;
    private static final int MAX_EXPANSIONS = 2500;
    private static final int MAX_HEIGHT_SPAN = 16;
    private static final int MAX_DROP = 3;
    private static final int START_SEARCH_UP = 3;
    private static final int START_SEARCH_DOWN = 6;
    private static final double DIAGONAL = Math.sqrt(2.0D);
    private static final double WATER_COST = 2.0D;
    private static final double LADDER_COST = 3.0D;
    private static final long NO_POS = Long.MAX_VALUE;
    private static final int[][] DIRECTIONS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}};

    private static final byte GROUND = 1;
    private static final byte WATER = 2;
    private static final byte LADDER = 3;
    private static final byte OPEN = 4;
    private static final byte BLOCKED = 5;
    private static final byte DANGER = 6;

    private final Vec3 center;
    private final long computedAt;
    private final List<Pursuer> pursuers;
    private final List<Pursuer> graphPursuers;
    private final List<Pursuer> straightPursuers;
    private final Long2IntOpenHashMap cells;
    private final Long2IntOpenHashMap columns;

    private ApproachField(Vec3 center, long computedAt, List<Pursuer> pursuers, List<Pursuer> graphPursuers, List<Pursuer> straightPursuers, Long2IntOpenHashMap cells, Long2IntOpenHashMap columns) {
        this.center = center;
        this.computedAt = computedAt;
        this.pursuers = pursuers;
        this.graphPursuers = graphPursuers;
        this.straightPursuers = straightPursuers;
        this.cells = cells;
        this.columns = columns;
    }

    public static ApproachField compute(PathfindingContext context, Vec3 center, long gameTime, List<Pursuer> pursuers) {
        Long2IntOpenHashMap cells = new Long2IntOpenHashMap();
        Long2IntOpenHashMap columns = new Long2IntOpenHashMap();
        cells.defaultReturnValue(Integer.MAX_VALUE);
        columns.defaultReturnValue(Integer.MAX_VALUE);

        List<Pursuer> sorted = new ArrayList<>(pursuers);
        sorted.sort(Comparator.comparingDouble(pursuer -> pursuer.position().distanceToSqr(center)));
        List<Pursuer> graph = new ArrayList<>();
        List<Pursuer> straight = new ArrayList<>();
        Search search = new Search(context, center);
        for (Pursuer pursuer : sorted) {
            if (pursuer.mode().usesGraph() && graph.size() < MAX_GRAPH_PURSUERS && search.run(pursuer, cells, columns)) {
                graph.add(pursuer);
            } else {
                straight.add(pursuer);
            }
        }
        return new ApproachField(center, gameTime, List.copyOf(sorted), graph, straight, cells, columns);
    }

    public Vec3 center() {
        return this.center;
    }

    public long computedAt() {
        return this.computedAt;
    }

    public List<Pursuer> pursuers() {
        return this.pursuers;
    }

    public boolean isEmpty() {
        return this.pursuers.isEmpty();
    }

    public boolean contains(LivingEntity entity) {
        for (Pursuer pursuer : this.pursuers) {
            if (pursuer.entity() == entity) return true;
        }
        return false;
    }

    public int arrival(BlockPos cell) {
        Vec3 feet = Vec3.atBottomCenterOf(cell);
        boolean inside = isInside(cell.getX(), cell.getZ());
        int best = HORIZON;
        if (inside) best = Math.min(best, this.cells.get(cell.asLong()));
        best = Math.min(best, straightArrival(feet, inside));
        return best;
    }

    public int arrivalAt(Vec3 position) {
        int x = Mth.floor(position.x);
        int z = Mth.floor(position.z);
        boolean inside = isInside(x, z);
        int best = HORIZON;
        if (inside) best = Math.min(best, this.columns.get(columnKey(x, z)));
        return Math.min(best, straightArrival(position, inside));
    }

    private int straightArrival(Vec3 position, boolean inside) {
        int best = HORIZON;
        for (Pursuer pursuer : this.straightPursuers) {
            best = Math.min(best, pursuer.straightTime(position));
        }
        if (!inside) {
            for (Pursuer pursuer : this.graphPursuers) {
                best = Math.min(best, pursuer.straightTime(position));
            }
        }
        return best;
    }

    public @Nullable Pursuer nearestPursuer(Vec3 position) {
        Pursuer best = null;
        int bestTime = Integer.MAX_VALUE;
        for (Pursuer pursuer : this.pursuers) {
            int time = pursuer.straightTime(position);
            if (time < bestTime) {
                bestTime = time;
                best = pursuer;
            }
        }
        return best;
    }

    public boolean isGraphPursuer(Pursuer pursuer) {
        return this.graphPursuers.contains(pursuer);
    }

    public List<Long2IntMap.Entry> nearestCells(int limit) {
        List<Long2IntMap.Entry> entries = new ArrayList<>(this.cells.long2IntEntrySet());
        entries.sort(Comparator.comparingDouble(entry -> Vec3.atBottomCenterOf(BlockPos.of(entry.getLongKey())).distanceToSqr(this.center)));
        return entries.size() > limit ? entries.subList(0, limit) : entries;
    }

    private boolean isInside(int x, int z) {
        double dx = x + 0.5D - this.center.x;
        double dz = z + 0.5D - this.center.z;
        return dx * dx + dz * dz <= RADIUS * RADIUS;
    }

    private static long columnKey(int x, int z) {
        return ((long) x << 32) | (z & 0xFFFFFFFFL);
    }

    private static final class Search {

        private final PathfindingContext context;
        private final Vec3 center;
        private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        private final Long2ByteOpenHashMap kinds = new Long2ByteOpenHashMap();

        private Search(PathfindingContext context, Vec3 center) {
            this.context = context;
            this.center = center;
        }

        private boolean run(Pursuer pursuer, Long2IntOpenHashMap cells, Long2IntOpenHashMap columns) {
            Start start = findStart(pursuer);
            if (start == null) return false;

            Long2DoubleOpenHashMap lengths = new Long2DoubleOpenHashMap();
            lengths.defaultReturnValue(Double.MAX_VALUE);
            PriorityQueue<Node> open = new PriorityQueue<>(Comparator.comparingDouble(Node::length));
            lengths.put(start.pos(), start.length());
            open.add(new Node(start.pos(), start.length()));
            double maxLength = HORIZON * pursuer.speed() + MELEE_REACH;
            boolean swimmer = pursuer.mode() == Pursuer.Mode.SWIMMER;
            int expansions = 0;

            while (!open.isEmpty()) {
                Node node = open.poll();
                if (node.length() > lengths.get(node.pos())) continue;
                if (expansions >= MAX_EXPANSIONS) return false;
                expansions++;

                int ticks = (int) Math.max(0.0D, (node.length() - MELEE_REACH) / pursuer.speed());
                if (ticks < cells.get(node.pos())) cells.put(node.pos(), ticks);
                int x = BlockPos.getX(node.pos());
                int y = BlockPos.getY(node.pos());
                int z = BlockPos.getZ(node.pos());
                long column = columnKey(x, z);
                if (ticks < columns.get(column)) columns.put(column, ticks);

                byte here = kind(x, y, z);
                long[] resolved = new long[4];
                for (int i = 0; i < DIRECTIONS.length; i++) {
                    int dx = DIRECTIONS[i][0];
                    int dz = DIRECTIONS[i][1];
                    long next;
                    double step;
                    if (i < 4) {
                        next = resolve(y, x + dx, z + dz);
                        resolved[i] = next;
                        step = 1.0D;
                    } else {
                        if (resolved[dx > 0 ? 0 : 1] == NO_POS || resolved[dz > 0 ? 2 : 3] == NO_POS) continue;
                        next = resolve(y, x + dx, z + dz);
                        step = DIAGONAL;
                    }
                    if (next == NO_POS) continue;
                    if (kind(next) == WATER && !swimmer) step *= WATER_COST;
                    relax(open, lengths, node, next, step, maxLength);
                }
                if (here == LADDER) {
                    byte up = kind(x, y + 1, z);
                    if (up == LADDER || up == GROUND) relax(open, lengths, node, BlockPos.asLong(x, y + 1, z), LADDER_COST, maxLength);
                    byte down = kind(x, y - 1, z);
                    if (down == LADDER || down == GROUND) relax(open, lengths, node, BlockPos.asLong(x, y - 1, z), 1.0D, maxLength);
                }
            }
            return true;
        }

        private void relax(PriorityQueue<Node> open, Long2DoubleOpenHashMap lengths, Node from, long next, double step, double maxLength) {
            double length = from.length() + step;
            if (length > maxLength || length >= lengths.get(next)) return;
            if (!isInside(BlockPos.getX(next), BlockPos.getY(next), BlockPos.getZ(next))) return;
            lengths.put(next, length);
            open.add(new Node(next, length));
        }

        private @Nullable Start findStart(Pursuer pursuer) {
            Vec3 position = pursuer.position();
            double dx = position.x - this.center.x;
            double dz = position.z - this.center.z;
            double horizontal = Math.sqrt(dx * dx + dz * dz);
            double outside = 0.0D;
            Vec3 entry = position;
            if (horizontal > RADIUS - 1) {
                double scale = (RADIUS - 1) / horizontal;
                entry = new Vec3(this.center.x + dx * scale, position.y, this.center.z + dz * scale);
                outside = horizontal - (RADIUS - 1);
            }
            int x = Mth.floor(entry.x);
            int z = Mth.floor(entry.z);
            int baseY = Mth.floor(entry.y + 0.1D);
            for (int dy = 0; dy <= START_SEARCH_DOWN + START_SEARCH_UP; dy++) {
                int y = dy <= START_SEARCH_DOWN ? baseY - dy : baseY + dy - START_SEARCH_DOWN;
                byte kind = kind(x, y, z);
                if (kind == GROUND || kind == WATER || kind == LADDER) return new Start(BlockPos.asLong(x, y, z), outside);
            }
            return null;
        }

        private boolean isInside(int x, int y, int z) {
            double dx = x + 0.5D - this.center.x;
            double dz = z + 0.5D - this.center.z;
            return dx * dx + dz * dz <= RADIUS * RADIUS && Math.abs(y - this.center.y) <= MAX_HEIGHT_SPAN;
        }

        private long resolve(int y, int x, int z) {
            byte kind = kind(x, y, z);
            switch (kind) {
                case GROUND, WATER, LADDER -> {
                    return BlockPos.asLong(x, y, z);
                }
                case BLOCKED -> {
                    byte above = kind(x, y + 1, z);
                    return above == GROUND || above == WATER || above == LADDER ? BlockPos.asLong(x, y + 1, z) : NO_POS;
                }
                case OPEN -> {
                    for (int drop = 1; drop <= MAX_DROP; drop++) {
                        byte below = kind(x, y - drop, z);
                        if (below == GROUND || below == WATER || below == LADDER) return BlockPos.asLong(x, y - drop, z);
                        if (below != OPEN) return NO_POS;
                    }
                    return NO_POS;
                }
                default -> {
                    return NO_POS;
                }
            }
        }

        private byte kind(long pos) {
            return kind(BlockPos.getX(pos), BlockPos.getY(pos), BlockPos.getZ(pos));
        }

        private byte kind(int x, int y, int z) {
            long key = BlockPos.asLong(x, y, z);
            byte cached = this.kinds.get(key);
            if (cached != 0) return cached;
            byte kind = classify(x, y, z);
            this.kinds.put(key, kind);
            return kind;
        }

        private byte classify(int x, int y, int z) {
            if (this.context.getBlockState(this.cursor.set(x, y, z)).is(BlockTags.CLIMBABLE)) return isHeadClear(x, y, z) ? LADDER : BLOCKED;
            PathType type = WalkNodeEvaluator.getPathTypeStatic(this.context, this.cursor.set(x, y, z));
            return switch (type) {
                case OPEN -> OPEN;
                case WATER -> isHeadClear(x, y, z) ? WATER : BLOCKED;
                case LAVA, FIRE, DAMAGING, POWDER_SNOW -> DANGER;
                case WALKABLE, WALKABLE_DOOR, DOOR_OPEN, WATER_BORDER, TRAPDOOR, RAIL, STICKY_HONEY, COCOA, DAMAGE_CAUTIOUS, ON_TOP_OF_TRAPDOOR,
                     ON_TOP_OF_POWDER_SNOW, BIG_MOBS_CLOSE_TO_DANGER, FIRE_IN_NEIGHBOR, DAMAGING_IN_NEIGHBOR, BREACH ->
                        isHeadClear(x, y, z) && this.context.getPathTypeFromState(x, y - 1, z) != PathType.FENCE ? GROUND : BLOCKED;
                default -> BLOCKED;
            };
        }

        private boolean isHeadClear(int x, int y, int z) {
            PathType head = this.context.getPathTypeFromState(x, y + 1, z);
            return head == PathType.OPEN || head == PathType.WATER || head == PathType.DOOR_OPEN || head == PathType.RAIL;
        }
    }

    private record Start(long pos, double length) {
    }

    private record Node(long pos, double length) {
    }
}
