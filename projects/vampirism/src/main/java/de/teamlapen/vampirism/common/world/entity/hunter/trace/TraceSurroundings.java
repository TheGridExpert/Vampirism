package de.teamlapen.vampirism.common.world.entity.hunter.trace;

import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

final class TraceSurroundings {

    private static final int RADIUS = 5;
    private static final int BELOW = 2;
    private static final int ABOVE = 3;
    private static final double ENTITY_RANGE = 12.0D;
    private static final String SYMBOLS = "abcdefghijklmnopqrstuvwxyzABCDEFGIJKLMNOPQRSTUVWXYZ0123456789";

    private TraceSurroundings() {
    }

    static List<String> describe(Hunter hunter) {
        Level level = hunter.level();
        BlockPos feet = hunter.blockPosition();
        Map<BlockState, Character> legend = new LinkedHashMap<>();
        List<String> lines = new ArrayList<>();
        lines.add("Blocks around feet " + feet.toShortString() + " (x grows right, z grows down; @ = hunter feet, . = air, # = full solid, ~ = water, ! = lava, ? = unloaded):");
        for (int dy = ABOVE; dy >= -BELOW; dy--) {
            lines.add("  y " + (feet.getY() + dy) + (dy == 0 ? " (feet)" : String.format(Locale.ROOT, " (%+d)", dy)) + "   x " + (feet.getX() - RADIUS) + ".." + (feet.getX() + RADIUS));
            for (int dz = -RADIUS; dz <= RADIUS; dz++) {
                StringBuilder row = new StringBuilder(String.format(Locale.ROOT, "  z %6d ", feet.getZ() + dz));
                for (int dx = -RADIUS; dx <= RADIUS; dx++) {
                    BlockPos pos = feet.offset(dx, dy, dz);
                    row.append(dx == 0 && dy == 0 && dz == 0 ? '@' : symbol(level, pos, legend));
                }
                lines.add(row.toString());
            }
        }
        if (!legend.isEmpty()) {
            lines.add("  legend:");
            legend.forEach((state, symbol) -> lines.add("    " + symbol + " = " + describe(state)));
        }
        lines.add("Standing on: " + describe(level.getBlockState(feet.below())) + " | in: " + describe(level.getBlockState(feet)) + " | head: " + describe(level.getBlockState(feet.above())));
        lines.add("Entities within " + (int) ENTITY_RANGE + ":");
        List<Entity> entities = level.getEntities(hunter, hunter.getBoundingBox().inflate(ENTITY_RANGE), Entity::isAlive);
        entities.sort(Comparator.comparingDouble(hunter::distanceToSqr));
        for (Entity entity : entities) {
            lines.add(String.format(Locale.ROOT, "  %s %.1f blocks at %s", TraceFormat.entity(entity), entity.distanceTo(hunter), TraceFormat.vec(entity.position())));
        }
        return lines;
    }

    static List<String> describePath(@Nullable Path path, Level level) {
        if (path == null) return List.of("Path: none");
        List<String> lines = new ArrayList<>();
        lines.add("Path nodes (next " + path.getNextNodeIndex() + "/" + path.getNodeCount() + ", reaches " + path.canReach() + ", target " + path.getTarget().toShortString() + "):");
        for (int i = 0; i < path.getNodeCount(); i++) {
            Node node = path.getNode(i);
            lines.add(String.format(Locale.ROOT, "  %s%2d %s %s | %s", i == path.getNextNodeIndex() ? ">" : " ", i, node.asBlockPos().toShortString(), node.type.name().toLowerCase(Locale.ROOT),
                    describe(level.getBlockState(node.asBlockPos().below()))));
        }
        return lines;
    }

    private static char symbol(Level level, BlockPos pos, Map<BlockState, Character> legend) {
        if (!level.isLoaded(pos)) return '?';
        BlockState state = level.getBlockState(pos);
        if (state.isAir()) return '.';
        if (state.getFluidState().is(FluidTags.WATER) && state.getCollisionShape(level, pos).isEmpty()) return '~';
        if (state.getFluidState().is(FluidTags.LAVA)) return '!';
        if (state.isCollisionShapeFullBlock(level, pos) && state.getProperties().isEmpty()) return '#';
        Character symbol = legend.get(state);
        if (symbol != null) return symbol;
        if (legend.size() >= SYMBOLS.length()) return '*';
        symbol = SYMBOLS.charAt(legend.size());
        legend.put(state, symbol);
        return symbol;
    }

    static String describe(BlockState state) {
        String id = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
        if (state.getProperties().isEmpty()) return id;
        return id + state.getValues().map(Object::toString).collect(Collectors.joining(",", "[", "]"));
    }

    static String describe(Vec3 vec) {
        return TraceFormat.vec(vec);
    }
}
