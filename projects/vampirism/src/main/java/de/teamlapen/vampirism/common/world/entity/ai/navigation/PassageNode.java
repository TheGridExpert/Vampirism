package de.teamlapen.vampirism.common.world.entity.ai.navigation;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.PathType;

import java.util.List;

public class PassageNode extends Node {

    private final List<Flip> flips;

    public PassageNode(Node node, List<Flip> flips) {
        super(node.x, node.y, node.z);
        this.g = node.g;
        this.h = node.h;
        this.f = node.f;
        this.walkedDistance = node.walkedDistance;
        this.costMalus = node.costMalus;
        this.type = PathType.WALKABLE_DOOR;
        this.flips = List.copyOf(flips);
    }

    public List<Flip> flips() {
        return this.flips;
    }

    public static List<Flip> flipsOf(Node node) {
        return node instanceof PassageNode passage ? passage.flips : List.of();
    }

    public record Flip(BlockPos pos, boolean open) {}
}
