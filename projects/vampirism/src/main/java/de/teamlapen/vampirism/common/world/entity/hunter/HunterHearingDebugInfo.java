package de.teamlapen.vampirism.common.world.entity.hunter;

import de.teamlapen.vampirism.common.world.entity.hunter.hearing.Concern;
import de.teamlapen.vampirism.common.world.entity.hunter.hearing.HeardSounds;
import de.teamlapen.vampirism.common.world.entity.hunter.hearing.HeardSource;
import de.teamlapen.vampirism.common.world.entity.hunter.hearing.HunterHearing;
import de.teamlapen.vampirism.common.world.entity.hunter.hearing.NoiseCheck;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.HunterSquad;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

public record HunterHearingDebugInfo(boolean leader, List<SourceMark> sources, Optional<CheckMark> check, List<Vec3> checked, List<String> lines) {

    public static final StreamCodec<RegistryFriendlyByteBuf, HunterHearingDebugInfo> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, HunterHearingDebugInfo::leader,
            SourceMark.STREAM_CODEC.apply(ByteBufCodecs.list()), HunterHearingDebugInfo::sources,
            ByteBufCodecs.optional(CheckMark.STREAM_CODEC), HunterHearingDebugInfo::check,
            Vec3.STREAM_CODEC.apply(ByteBufCodecs.list()), HunterHearingDebugInfo::checked,
            ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), HunterHearingDebugInfo::lines,
            HunterHearingDebugInfo::new
    );

    public record SourceMark(Vec3 position, float error, int kind, List<Integer> hearers, String label) {

        public static final StreamCodec<RegistryFriendlyByteBuf, SourceMark> STREAM_CODEC = StreamCodec.composite(
                Vec3.STREAM_CODEC, SourceMark::position,
                ByteBufCodecs.FLOAT, SourceMark::error,
                ByteBufCodecs.VAR_INT, SourceMark::kind,
                ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list()), SourceMark::hearers,
                ByteBufCodecs.STRING_UTF8, SourceMark::label,
                SourceMark::new
        );
    }

    public record CheckMark(Vec3 point, List<Integer> investigators, List<Vec3> spots, Optional<Vec3> searchSpot, String label) {

        public static final StreamCodec<RegistryFriendlyByteBuf, CheckMark> STREAM_CODEC = StreamCodec.composite(
                Vec3.STREAM_CODEC, CheckMark::point,
                ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list()), CheckMark::investigators,
                Vec3.STREAM_CODEC.apply(ByteBufCodecs.list()), CheckMark::spots,
                ByteBufCodecs.optional(Vec3.STREAM_CODEC), CheckMark::searchSpot,
                ByteBufCodecs.STRING_UTF8, CheckMark::label,
                CheckMark::new
        );
    }

    public static HunterHearingDebugInfo of(Hunter hunter) {
        HunterSquad squad = hunter.getSquad();
        HunterHearing hearing = hunter.getHearing();
        long now = hunter.level().getGameTime();
        boolean leader = squad != null && squad.leader() == hunter;
        List<String> lines = new ArrayList<>();
        String heard = hearing.lastHeard();
        lines.add("Hearing | pending " + hearing.pendingCount() + (heard != null ? " | last " + heard : ""));

        List<SourceMark> sources = new ArrayList<>();
        List<Vec3> checked = new ArrayList<>();
        Optional<CheckMark> check = Optional.empty();
        if (squad != null) {
            NoiseCheck.Check current = squad.noiseCheck().check();
            if (current != null) {
                String role = describeRole(hunter, current);
                if (role != null) lines.add("Noise check: " + role + " | " + current.phase().name().toLowerCase(Locale.ROOT));
            }
            if (leader) {
                HeardSounds heardSounds = squad.heardSounds();
                for (HeardSource source : heardSounds.sources()) {
                    sources.add(describeSource(source, now));
                }
                for (HeardSounds.CheckedPlace place : heardSounds.checkedPlaces()) {
                    checked.add(place.position());
                }
                if (current != null) check = Optional.of(describeCheck(current, now));
            }
        }
        return new HunterHearingDebugInfo(leader, sources, check, checked, lines);
    }

    private static SourceMark describeSource(HeardSource source, long now) {
        List<Integer> hearers = new ArrayList<>();
        for (Hunter hearer : source.hearers().keySet()) {
            hearers.add(hearer.getId());
        }
        String concern = source.concern() != Concern.NONE ? " | " + source.concern().name().toLowerCase(Locale.ROOT) + (source.isHandled() ? " (taken)" : "") : "";
        String label = String.format(Locale.ROOT, "%s (%s) x%d | %.1fs ago | ±%.1f%s",
                source.kind().getSerializedName(), source.who().name().toLowerCase(Locale.ROOT), source.hits(), (now - source.lastTime()) / 20.0D, source.error(), concern);
        return new SourceMark(source.position(), (float) source.error(), source.kind().ordinal(), hearers, label);
    }

    private static CheckMark describeCheck(NoiseCheck.Check check, long now) {
        List<Integer> investigators = new ArrayList<>();
        List<Vec3> spots = new ArrayList<>();
        investigators.add(check.lead().getId());
        spots.add(check.approach() != null ? check.approach() : check.point());
        if (check.cover() != null) {
            investigators.add(check.cover().getId());
            spots.add(check.coverSpot() != null ? check.coverSpot() : check.point());
        }
        for (Hunter follower : check.followers()) {
            investigators.add(follower.getId());
            spots.add(check.point());
        }
        Entity found = check.found();
        String subject = check.quarry() != null ? "hunt " + check.quarry().getName().getString() : "check " + check.concern().name().toLowerCase(Locale.ROOT);
        String label = String.format(Locale.ROOT, "%s | %s | %.1fs%s", subject, check.phase().name().toLowerCase(Locale.ROOT),
                Math.max(0L, check.phaseEnd() - now) / 20.0D, found != null ? " | found " + found.getName().getString() : "");
        return new CheckMark(check.point(), investigators, spots, Optional.ofNullable(check.searchSpot()), label);
    }

    private static @Nullable String describeRole(Hunter hunter, NoiseCheck.Check check) {
        if (check.lead() == hunter) return "lead";
        if (check.cover() == hunter) return "cover";
        if (check.followers().contains(hunter)) return "follower";
        return null;
    }
}
