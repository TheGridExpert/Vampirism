package de.teamlapen.vampirism.common.world.entity.hunter;

import de.teamlapen.vampirism.common.world.entity.hunter.brain.HunterLookControl;
import de.teamlapen.vampirism.common.world.entity.hunter.gaze.CreatureAttention;
import de.teamlapen.vampirism.common.world.entity.hunter.gaze.GazeInterest;
import de.teamlapen.vampirism.common.world.entity.hunter.gaze.GazeKind;
import de.teamlapen.vampirism.common.world.entity.hunter.gaze.GroundGaze;
import de.teamlapen.vampirism.common.world.entity.hunter.gaze.HunterGaze;
import de.teamlapen.vampirism.common.world.entity.hunter.gaze.PathGaze;
import de.teamlapen.vampirism.common.world.entity.hunter.gaze.PathTerrain;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

public record HunterGazeDebugInfo(Optional<Vec3> look, int kind, List<Vec3> candidates, List<Integer> candidateKinds, Optional<Vec3> ahead, Optional<Vec3> key,
                                  Optional<Vec3> feet, List<TerrainSegment> segments, List<Float> sectors, Optional<Float> watch, List<CreatureMark> creatures, List<String> lines) {

    public static final int NO_KIND = -1;

    public static final StreamCodec<RegistryFriendlyByteBuf, HunterGazeDebugInfo> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.optional(Vec3.STREAM_CODEC), HunterGazeDebugInfo::look,
            ByteBufCodecs.VAR_INT, HunterGazeDebugInfo::kind,
            Vec3.STREAM_CODEC.apply(ByteBufCodecs.list()), HunterGazeDebugInfo::candidates,
            ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list()), HunterGazeDebugInfo::candidateKinds,
            ByteBufCodecs.optional(Vec3.STREAM_CODEC), HunterGazeDebugInfo::ahead,
            ByteBufCodecs.optional(Vec3.STREAM_CODEC), HunterGazeDebugInfo::key,
            ByteBufCodecs.optional(Vec3.STREAM_CODEC), HunterGazeDebugInfo::feet,
            TerrainSegment.STREAM_CODEC.apply(ByteBufCodecs.list()), HunterGazeDebugInfo::segments,
            ByteBufCodecs.FLOAT.apply(ByteBufCodecs.list()), HunterGazeDebugInfo::sectors,
            ByteBufCodecs.optional(ByteBufCodecs.FLOAT), HunterGazeDebugInfo::watch,
            CreatureMark.STREAM_CODEC.apply(ByteBufCodecs.list()), HunterGazeDebugInfo::creatures,
            ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), HunterGazeDebugInfo::lines,
            HunterGazeDebugInfo::new
    );

    public record CreatureMark(Vec3 position, String text) {

        public static final StreamCodec<RegistryFriendlyByteBuf, CreatureMark> STREAM_CODEC = StreamCodec.composite(
                Vec3.STREAM_CODEC, CreatureMark::position,
                ByteBufCodecs.STRING_UTF8, CreatureMark::text,
                CreatureMark::new
        );
    }

    public record TerrainSegment(int type, List<Vec3> points, Optional<Vec3> peak) {

        public static final StreamCodec<RegistryFriendlyByteBuf, TerrainSegment> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, TerrainSegment::type,
                Vec3.STREAM_CODEC.apply(ByteBufCodecs.list()), TerrainSegment::points,
                ByteBufCodecs.optional(Vec3.STREAM_CODEC), TerrainSegment::peak,
                TerrainSegment::new
        );
    }

    public static HunterGazeDebugInfo of(Hunter hunter) {
        HunterGaze gaze = hunter.getGaze();
        GroundGaze ground = gaze.ground();
        List<Vec3> candidates = new ArrayList<>();
        List<Integer> candidateKinds = new ArrayList<>();
        for (GazeInterest candidate : gaze.candidates()) {
            candidates.add(candidate.pointAt(0.0D));
            candidateKinds.add(candidate.kind().ordinal());
        }

        PathGaze.View view = gaze.pathView();
        PathGaze.KeyPoint keyPoint = view != null ? view.key() : null;
        GazeKind kind = gaze.currentKind();

        List<String> lines = new ArrayList<>();
        String fixation = kind == null ? "none" : String.format(Locale.ROOT, "%s, %d ticks left", kind == GazeKind.AIM ? "captured" : name(kind), gaze.remainingTicks());
        String expression = gaze.expression() == null ? "calm" : gaze.expression().identifier().getPath();
        lines.add("Gaze: " + gaze.mode().name().toLowerCase(Locale.ROOT) + " | mind " + gaze.mind().name().toLowerCase(Locale.ROOT) + " | " + fixation
                + " | mood " + expression + (gaze.hasPendingReaction() ? " | reacting" : ""));
        String eyes = hunter.getLookControl() instanceof HunterLookControl look ? String.format(Locale.ROOT, "Eyes %+.0f° %+.0f°", look.eyeYaw(), look.eyePitch()) : "Eyes ?";
        lines.add(eyes + (keyPoint != null ? String.format(Locale.ROOT, " | door in %.1f", keyPoint.distance()) : ""));
        lines.add(String.format(Locale.ROOT, "Ground: %s | last %s | feet %.1f%% of %.0f%%", name(ground.currentType()), ground.lastStage(),
                ground.feetShare() * 100.0D, ground.limit() * 100.0D));
        long lookBack = gaze.ticksUntilLookBack();
        Float watch = gaze.watchYaw();
        lines.add(String.format(Locale.ROOT, "Vigilance %.2f | look back %s | twist %+.0f° | watch %s | pursuer %s", gaze.vigilance(),
                lookBack < 0 ? "off" : "in " + lookBack + "t", gaze.twist(), watch == null ? "none" : String.format(Locale.ROOT, "%.0f°", watch),
                gaze.pursuer() == null ? "none" : gaze.pursuer().getType().getDescription().getString()));
        long now = hunter.level().getGameTime();
        CreatureAttention attention = gaze.attention();
        Player partner = attention.partner();
        lines.add("Attention: " + (partner == null ? "no partner" : "partner " + partner.getName().getString() + (attention.isAwkward(now) ? ", awkward" : "")
                + (attention.wantsToListen(now) ? ", listening" : "")) + (gaze.isHeadOnly() ? " | head only" : ""));
        if (gaze.alarm().isActive(now)) {
            lines.add("Alarm: " + (gaze.alarm().isFrozen(now) ? "frozen" : "watching") + " | openings " + gaze.alarm().openings().size());
        }
        List<CreatureMark> creatures = new ArrayList<>();
        for (CreatureAttention.Mark mark : attention.marks(now)) creatures.add(new CreatureMark(mark.position(), mark.text()));

        return new HunterGazeDebugInfo(
                Optional.ofNullable(gaze.gazePoint()),
                kind != null ? kind.ordinal() : NO_KIND,
                candidates,
                candidateKinds,
                Optional.ofNullable(view != null ? view.ahead() : null),
                Optional.ofNullable(keyPoint != null ? keyPoint.point() : null),
                Optional.ofNullable(view != null ? view.feet() : null),
                segments(ground.terrain()),
                gaze.sectorStaleness(),
                Optional.ofNullable(watch),
                creatures,
                lines
        );
    }

    private static List<TerrainSegment> segments(@Nullable PathTerrain terrain) {
        List<TerrainSegment> result = new ArrayList<>();
        if (terrain == null) return result;
        for (PathTerrain.Segment segment : terrain.segments()) {
            List<Vec3> points = new ArrayList<>();
            for (int i = segment.from(); i <= segment.to(); i++) {
                Vec3 point = segment.type() == PathTerrain.Type.EDGE ? terrain.edge(i) : terrain.floor(i);
                if (point != null) points.add(point);
            }
            boolean marked = segment.type() == PathTerrain.Type.ASCENT || segment.type() == PathTerrain.Type.DESCENT;
            result.add(new TerrainSegment(segment.type().ordinal(), points, marked ? Optional.of(terrain.floor(segment.peak())) : Optional.empty()));
        }
        return result;
    }

    private static String name(Enum<?> value) {
        return value.name().toLowerCase(Locale.ROOT).replace('_', ' ');
    }
}
