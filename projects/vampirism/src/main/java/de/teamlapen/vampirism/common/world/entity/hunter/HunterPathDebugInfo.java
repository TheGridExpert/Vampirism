package de.teamlapen.vampirism.common.world.entity.hunter;

import de.teamlapen.vampirism.common.world.entity.ai.navigation.HunterNodeEvaluator;
import de.teamlapen.vampirism.common.world.entity.ai.navigation.HunterPathNavigation;
import de.teamlapen.vampirism.common.world.entity.hunter.brain.HunterMoveControl;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.ai.control.MoveControl;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

public record HunterPathDebugInfo(List<BlockPos> nodes, List<Integer> kinds, int nextIndex, Optional<BlockPos> target, boolean reachable, Optional<Vec3> wanted, List<String> lines) {

    public static final int KIND_WALK = 0;
    public static final int KIND_WATER = 1;
    public static final int KIND_LADDER = 2;
    public static final int KIND_LEAP = 3;
    public static final int KIND_DROP = 4;

    public static final StreamCodec<RegistryFriendlyByteBuf, HunterPathDebugInfo> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC.apply(ByteBufCodecs.list()), HunterPathDebugInfo::nodes,
            ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list()), HunterPathDebugInfo::kinds,
            ByteBufCodecs.VAR_INT, HunterPathDebugInfo::nextIndex,
            ByteBufCodecs.optional(BlockPos.STREAM_CODEC), HunterPathDebugInfo::target,
            ByteBufCodecs.BOOL, HunterPathDebugInfo::reachable,
            ByteBufCodecs.optional(Vec3.STREAM_CODEC), HunterPathDebugInfo::wanted,
            ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), HunterPathDebugInfo::lines,
            HunterPathDebugInfo::new
    );

    public static @Nullable HunterPathDebugInfo of(Hunter hunter) {
        if (!(hunter.getNavigation() instanceof HunterPathNavigation navigation)) return null;

        Path path = navigation.getPath();
        Level level = hunter.level();
        List<BlockPos> nodes = new ArrayList<>();
        List<Integer> kinds = new ArrayList<>();
        if (path != null) {
            for (int i = 0; i < path.getNodeCount(); i++) {
                Node node = path.getNode(i);
                nodes.add(node.asBlockPos());
                kinds.add(classify(level, i > 0 ? path.getNode(i - 1) : null, node));
            }
        }

        MoveControl moveControl = hunter.getMoveControl();
        Optional<Vec3> wanted = moveControl.hasWanted() ? Optional.of(new Vec3(moveControl.getWantedX(), moveControl.getWantedY(), moveControl.getWantedZ())) : Optional.empty();
        String operation = moveControl instanceof HunterMoveControl control ? control.getOperationName() : "?";

        List<String> lines = new ArrayList<>();
        String progress = path != null ? " | node " + path.getNextNodeIndex() + "/" + path.getNodeCount() + (path.canReach() ? "" : " partial") : " | no path";
        lines.add("Path: " + navigation.getFollowMode() + progress);
        lines.add(String.format(Locale.ROOT, "Move: %s | speed %.2f | yaw %.0f", operation, hunter.getSpeed(), hunter.getYRot()));

        return new HunterPathDebugInfo(nodes, kinds, path != null ? path.getNextNodeIndex() : 0,
                path != null ? Optional.of(path.getTarget()) : Optional.empty(),
                path != null && path.canReach(), wanted, lines);
    }

    private static int classify(Level level, @Nullable Node previous, Node node) {
        BlockPos pos = node.asBlockPos();
        if (level.getBlockState(pos).getBlock() instanceof LadderBlock) return KIND_LADDER;
        if (previous != null && HunterNodeEvaluator.isLeap(previous, node)) return KIND_LEAP;
        if (level.getFluidState(pos).is(FluidTags.WATER)) return KIND_WATER;
        if (previous != null && node.y < previous.y) return KIND_DROP;
        return KIND_WALK;
    }
}
