package de.teamlapen.vampirism.common.world.entity.hunter.trace;

import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.behavior.BlockPosTracker;
import net.minecraft.world.entity.ai.behavior.EntityTracker;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.Collection;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

final class TraceFormat {

    private static final int MAX_LENGTH = 160;

    private TraceFormat() {
    }

    static String vec(Vec3 vec) {
        return String.format(Locale.ROOT, "%.2f %.2f %.2f", vec.x, vec.y, vec.z);
    }

    static String entity(@Nullable Entity entity) {
        if (entity == null) return "-";
        String type = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).getPath();
        String name = entity.hasCustomName() ? " \"" + entity.getName().getString() + "\"" : "";
        String squad = entity instanceof Hunter hunter && hunter.getSquad() != null ? " squad " + hunter.getSquad().id().toString().substring(0, 4) : "";
        return type + "#" + entity.getId() + name + squad;
    }

    static String path(@Nullable Path path) {
        if (path == null) return "null";
        String end = path.getEndNode() != null ? path.getEndNode().asBlockPos().toShortString() : "-";
        return "nodes " + path.getNodeCount() + ", next " + path.getNextNodeIndex() + ", end " + end + ", target " + path.getTarget().toShortString() + (path.canReach() ? ", reaches" : ", partial")
                + String.format(Locale.ROOT, ", end %.1f from target", path.getDistToTarget());
    }

    static String value(@Nullable Object value) {
        String text = switch (value) {
            case null -> "-";
            case Optional<?> optional -> optional.map(TraceFormat::value).orElse("empty");
            case Vec3 vec -> vec(vec);
            case BlockPos pos -> pos.toShortString();
            case GlobalPos pos -> pos.pos().toShortString();
            case Entity entity -> entity(entity);
            case WalkTarget target -> "to " + target.getTarget().currentBlockPosition().toShortString() + " speed " + String.format(Locale.ROOT, "%.2f", target.getSpeedModifier()) + " reach " + target.getCloseEnoughDist();
            case EntityTracker tracker -> "entity " + entity(tracker.getEntity());
            case BlockPosTracker tracker -> "block " + tracker.currentBlockPosition().toShortString();
            case Path path -> path(path);
            case Collection<?> collection -> collection.size() + " items";
            case Map<?, ?> map -> map.size() + " entries";
            default -> value.toString();
        };
        return text.length() > MAX_LENGTH ? text.substring(0, MAX_LENGTH) + "…" : text;
    }
}
