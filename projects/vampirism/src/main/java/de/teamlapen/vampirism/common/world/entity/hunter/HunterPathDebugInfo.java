package de.teamlapen.vampirism.common.world.entity.hunter;

import de.teamlapen.vampirism.common.world.entity.ai.navigation.HunterNodeEvaluator;
import de.teamlapen.vampirism.common.world.entity.ai.navigation.HunterPathNavigation;
import de.teamlapen.vampirism.common.world.entity.ai.navigation.LeapAssessment;
import de.teamlapen.vampirism.common.world.entity.ai.navigation.LeapDanger;
import de.teamlapen.vampirism.common.world.entity.ai.navigation.LeapSimulator;
import de.teamlapen.vampirism.common.world.entity.ai.navigation.ThreatField;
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

public record HunterPathDebugInfo(List<BlockPos> nodes, List<Integer> kinds, int nextIndex, Optional<BlockPos> target, boolean reachable, Optional<Vec3> wanted, List<String> lines,
                                  List<Vec3> runUp, List<BlockPos> blockedLeaps, List<Integer> blockReasons, List<FieldMark> field) {

    public static final int KIND_WALK = 0;
    public static final int KIND_WATER = 1;
    public static final int KIND_LADDER = 2;
    public static final int KIND_DROP = 3;
    public static final int KIND_LEAP = 4;

    public static final StreamCodec<RegistryFriendlyByteBuf, HunterPathDebugInfo> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC.apply(ByteBufCodecs.list()), HunterPathDebugInfo::nodes,
            ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list()), HunterPathDebugInfo::kinds,
            ByteBufCodecs.VAR_INT, HunterPathDebugInfo::nextIndex,
            ByteBufCodecs.optional(BlockPos.STREAM_CODEC), HunterPathDebugInfo::target,
            ByteBufCodecs.BOOL, HunterPathDebugInfo::reachable,
            ByteBufCodecs.optional(Vec3.STREAM_CODEC), HunterPathDebugInfo::wanted,
            ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), HunterPathDebugInfo::lines,
            Vec3.STREAM_CODEC.apply(ByteBufCodecs.list()), HunterPathDebugInfo::runUp,
            BlockPos.STREAM_CODEC.apply(ByteBufCodecs.list()), HunterPathDebugInfo::blockedLeaps,
            ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list()), HunterPathDebugInfo::blockReasons,
            FieldMark.STREAM_CODEC.apply(ByteBufCodecs.list()), HunterPathDebugInfo::field,
            HunterPathDebugInfo::new
    );

    public record FieldMark(Vec3 position, float radius) {
        public static final StreamCodec<RegistryFriendlyByteBuf, FieldMark> STREAM_CODEC = StreamCodec.composite(
                Vec3.STREAM_CODEC, FieldMark::position,
                ByteBufCodecs.FLOAT, FieldMark::radius,
                FieldMark::new
        );
    }

    public static @Nullable HunterPathDebugInfo of(Hunter hunter) {
        if (!(hunter.getNavigation() instanceof HunterPathNavigation navigation)) return null;

        Path path = navigation.getPath();
        List<BlockPos> nodes = new ArrayList<>();
        List<Integer> kinds = new ArrayList<>();
        if (path != null) {
            for (int i = 0; i < path.getNodeCount(); i++) {
                Node node = path.getNode(i);
                nodes.add(node.asBlockPos());
                kinds.add(classify(hunter, i > 0 ? path.getNode(i - 1) : null, node));
            }
        }

        MoveControl moveControl = hunter.getMoveControl();
        Optional<Vec3> wanted = moveControl.hasWanted() ? Optional.of(new Vec3(moveControl.getWantedX(), moveControl.getWantedY(), moveControl.getWantedZ())) : Optional.empty();
        HunterMoveControl control = moveControl instanceof HunterMoveControl hunterControl ? hunterControl : null;

        List<String> lines = new ArrayList<>();
        String progress = path != null ? " | node " + path.getNextNodeIndex() + "/" + path.getNodeCount() + (path.canReach() ? "" : " partial") : " | no path";
        ThreatField threatField = navigation.getPathField();
        String type = (hunter.isWithdrawing() ? " | retreat" : "") + (threatField.isEmpty() ? "" : " | field " + threatField.sources().size());
        lines.add("Path: " + navigation.getFollowMode() + progress + type);
        lines.add(String.format(Locale.ROOT, "Move: %s | speed %.2f | yaw %.0f", control != null ? control.getOperationName() : "?", hunter.getSpeed(), hunter.getYRot()));
        if (control != null) lines.addAll(control.getLeaps().describe());
        if (control != null) lines.addAll(control.getPassages().describe());
        List<HunterNodeEvaluator.DoubtedPassage> doubted = navigation.getDoubtedPassages();
        if (!doubted.isEmpty()) {
            lines.add("Doubted: " + String.join(", ", doubted.stream().map(entry -> entry.pos().toShortString() + " " + entry.reason().name().toLowerCase(Locale.ROOT)).toList()));
        }

        List<BlockPos> blockedLeaps = new ArrayList<>();
        List<Integer> blockReasons = new ArrayList<>();
        for (HunterNodeEvaluator.BlockedLeapEntry entry : navigation.getBlockedLeaps()) {
            blockedLeaps.add(entry.from());
            blockedLeaps.add(entry.to());
            blockReasons.add(entry.reason().ordinal());
        }

        return new HunterPathDebugInfo(nodes, kinds, path != null ? path.getNextNodeIndex() : 0,
                path != null ? Optional.of(path.getTarget()) : Optional.empty(),
                path != null && path.canReach(), wanted, lines,
                control != null ? control.getLeaps().describeRunUp() : List.of(), blockedLeaps, blockReasons,
                threatField.sources().stream().map(source -> new FieldMark(source.position(), (float) source.radius())).toList());
    }

    private static int classify(Hunter hunter, @Nullable Node previous, Node node) {
        Level level = hunter.level();
        BlockPos pos = node.asBlockPos();
        if (previous != null && HunterNodeEvaluator.isLeap(previous, node)) {
            LeapSimulator.Jumper jumper = LeapSimulator.Jumper.of(hunter);
            LeapSimulator.Plan plan = LeapSimulator.plan(level, previous.asBlockPos(), pos, jumper, jumper::runSpeed);
            if (plan == null) return KIND_LEAP + LeapDanger.LETHAL.ordinal();
            LeapAssessment assessment = LeapAssessment.assess(level, previous.asBlockPos(), pos, plan, jumper.halfWidth(), hunter.getHealth(), null);
            return KIND_LEAP + assessment.danger().ordinal();
        }
        if (level.getBlockState(pos).getBlock() instanceof LadderBlock) return KIND_LADDER;
        if (level.getFluidState(pos).is(FluidTags.WATER)) return KIND_WATER;
        if (previous != null && node.y < previous.y) return KIND_DROP;
        return KIND_WALK;
    }
}
