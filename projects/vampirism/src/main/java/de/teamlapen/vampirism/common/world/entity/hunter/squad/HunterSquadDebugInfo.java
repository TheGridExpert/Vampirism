package de.teamlapen.vampirism.common.world.entity.hunter.squad;

import de.teamlapen.vampirism.common.core.ModMemoryTypes;
import de.teamlapen.vampirism.common.world.entity.hunter.AdvancedHunter;
import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import de.teamlapen.vampirism.common.world.entity.hunter.crucifix.CrucifixOrders;
import de.teamlapen.vampirism.common.world.entity.hunter.crucifix.HunterCrucifix;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.firing.FiringPositions;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.schedule.Activity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

public record HunterSquadDebugInfo(UUID squadId, int leaderId, Optional<Integer> targetId, Optional<Vec3> position, int role, List<UnreachableMark> unreachable,
                                   List<FieldCell> field, List<CandidateMark> candidates, float crucifixRadius, List<String> lines) {

    public static final int NO_ROLE = -1;

    public static final StreamCodec<RegistryFriendlyByteBuf, HunterSquadDebugInfo> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, HunterSquadDebugInfo::squadId,
            ByteBufCodecs.VAR_INT, HunterSquadDebugInfo::leaderId,
            ByteBufCodecs.optional(ByteBufCodecs.VAR_INT), HunterSquadDebugInfo::targetId,
            ByteBufCodecs.optional(Vec3.STREAM_CODEC), HunterSquadDebugInfo::position,
            ByteBufCodecs.VAR_INT, HunterSquadDebugInfo::role,
            UnreachableMark.STREAM_CODEC.apply(ByteBufCodecs.list()), HunterSquadDebugInfo::unreachable,
            FieldCell.STREAM_CODEC.apply(ByteBufCodecs.list()), HunterSquadDebugInfo::field,
            CandidateMark.STREAM_CODEC.apply(ByteBufCodecs.list()), HunterSquadDebugInfo::candidates,
            ByteBufCodecs.FLOAT, HunterSquadDebugInfo::crucifixRadius,
            ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), HunterSquadDebugInfo::lines,
            HunterSquadDebugInfo::new
    );

    public record FieldCell(BlockPos pos, int ticks) {

        public static final StreamCodec<RegistryFriendlyByteBuf, FieldCell> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, FieldCell::pos,
                ByteBufCodecs.VAR_INT, FieldCell::ticks,
                FieldCell::new
        );
    }

    public record CandidateMark(Vec3 position, float score, int flags) {

        public static final StreamCodec<RegistryFriendlyByteBuf, CandidateMark> STREAM_CODEC = StreamCodec.composite(
                Vec3.STREAM_CODEC, CandidateMark::position,
                ByteBufCodecs.FLOAT, CandidateMark::score,
                ByteBufCodecs.VAR_INT, CandidateMark::flags,
                CandidateMark::new
        );
    }

    public record UnreachableMark(int enemyId, int response, String label, Optional<Vec3> point, Vec3 checkedFrom) {

        public static final StreamCodec<RegistryFriendlyByteBuf, UnreachableMark> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, UnreachableMark::enemyId,
                ByteBufCodecs.VAR_INT, UnreachableMark::response,
                ByteBufCodecs.STRING_UTF8, UnreachableMark::label,
                ByteBufCodecs.optional(Vec3.STREAM_CODEC), UnreachableMark::point,
                Vec3.STREAM_CODEC, UnreachableMark::checkedFrom,
                UnreachableMark::new
        );
    }

    public static @Nullable HunterSquadDebugInfo of(Hunter hunter) {
        HunterSquad squad = hunter.getSquad();
        if (squad == null) return null;

        Hunter leader = squad.leader();
        Brain<Hunter> brain = hunter.getBrain();
        Optional<LivingEntity> order = brain.getMemory(ModMemoryTypes.SQUAD_TARGET.get());
        Optional<LivingEntity> target = order.isPresent() ? order : brain.getMemory(MemoryModuleType.ATTACK_TARGET);
        UnreachableThreats.Entry roleEntry = squad.unreachable().findRole(hunter);
        UnreachableThreats.Role role = roleEntry != null ? roleEntry.roles().get(hunter) : null;

        List<String> lines = new ArrayList<>();
        List<UnreachableMark> marks = new ArrayList<>();
        List<FieldCell> field = new ArrayList<>();
        if (hunter == leader) {
            long[] cells = squad.firing().debugCells();
            int[] ticks = squad.firing().debugTicks();
            for (int i = 0; i < cells.length; i++) {
                field.add(new FieldCell(BlockPos.of(cells[i]), ticks[i]));
            }
            String mode = squad.isOnGuard(hunter.level().getGameTime()) ? "on guard, threats " + squad.threatCount() : "relaxed";
            String post = squad.post() != null ? " | post r" + squad.post().radius() : "";
            String unreachable = squad.unreachable().isEmpty() ? "" : " | unreachable " + squad.unreachable().entries().size();
            String header = "Leader | " + squad.id().toString().substring(0, 4) + " | " + squad.members().size() + "/" + squad.maxSize() + " | " + mode + post + unreachable + describeCrucifixes(squad) + describeBanner(hunter, squad);
            lines.add(squad.isRetreating() ? header + " | RETREAT" : header);
            for (UnreachableThreats.Entry entry : squad.unreachable().entries()) {
                marks.add(describeEntry(hunter.level().getGameTime(), entry));
            }
        }
        String activity = brain.getActiveNonCoreActivity().map(Activity::getName).orElse("none");
        lines.add(hunter.getHunterClass().getSerializedName() + " L" + hunter.getFactionLevel() + (hunter instanceof AdvancedHunter advanced ? " (lord " + advanced.getLordLevel() + ")" : "") + " | " + activity + " | " + Math.round(hunter.getHealth()) + "/" + Math.round(hunter.getMaxHealth()) + " HP");
        lines.add(role != null ? "Order: " + role.name().toLowerCase(Locale.ROOT).replace('_', ' ') + " " + nameOf(roleEntry.enemy()) : describeOrder(brain, order, target));

        List<CandidateMark> candidates = new ArrayList<>();
        FiringPositions.ShooterState firing = hunter.isRangedClass() && brain.hasMemoryValue(ModMemoryTypes.SQUAD_POSITION.get()) ? squad.firing().state(hunter) : null;
        if (firing != null) {
            lines.add(String.format(Locale.ROOT, "Firing: margin %dt | %s%s", Math.round(firing.margin()), firing.reason(), firing.isEmergency() ? " | EMERGENCY" : ""));
            for (FiringPositions.Candidate candidate : firing.candidates()) {
                candidates.add(new CandidateMark(candidate.feet(), (float) candidate.total(), candidate.flags()));
            }
        }

        long now = hunter.level().getGameTime();
        HunterCrucifix crucifix = hunter.getCrucifix();
        CrucifixOrders.Order crucifixOrder = squad.crucifixOrders().get(hunter, now);
        if (crucifix.isRaised() || crucifixOrder != null) {
            String raised = crucifix.isRaised() ? "raised " + crucifix.heldTicks(now) + "/" + crucifix.holdLimit() + "t r" + Math.round(crucifix.radius()) : HunterCrucifix.isReady(hunter) ? "ready" : "not ready";
            lines.add("Crucifix: " + raised + (crucifixOrder != null ? " | order " + crucifixOrder.describe() : ""));
        }

        return new HunterSquadDebugInfo(squad.id(), leader != null ? leader.getId() : hunter.getId(), target.map(LivingEntity::getId), brain.getMemory(ModMemoryTypes.SQUAD_POSITION.get()), role != null ? role.ordinal() : NO_ROLE, marks, field, candidates, (float) crucifix.radius(), lines);
    }

    private static String describeCrucifixes(HunterSquad squad) {
        long ready = squad.members().stream().filter(HunterCrucifix::isReady).count();
        long raised = squad.members().stream().filter(member -> member.getCrucifix().isRaised()).count();
        if (ready == 0 && raised == 0) return "";
        return " | crucifixes " + ready + " ready" + (raised > 0 ? ", " + raised + " raised" : "");
    }

    private static UnreachableMark describeEntry(long gameTime, UnreachableThreats.Entry entry) {
        String response = entry.response().name().toLowerCase(Locale.ROOT);
        String reason = entry.reason().name().toLowerCase(Locale.ROOT).replace('_', ' ');
        String timing = entry.isDormant() ? "dormant" : "recheck " + String.format(Locale.ROOT, "%.1fs", Math.max(0L, entry.nextCheck() - gameTime) / 20.0D);
        String roles = entry.roles().isEmpty() ? "" : " | " + entry.roles().size() + " assigned";
        String shoots = entry.shoots() ? ", shoots" : "";
        BlockPos point = entry.descent() != null ? entry.descent() : entry.converge();
        Optional<Vec3> marker = point != null ? Optional.of(Vec3.atBottomCenterOf(point)) : Optional.ofNullable(entry.rally());
        return new UnreachableMark(entry.enemy().getId(), entry.response().ordinal(), response + " (" + reason + shoots + ") | " + timing + roles, marker, entry.checkedFrom());
    }

    private static String nameOf(LivingEntity entity) {
        return entity.getType().getDescription().getString().toLowerCase(Locale.ROOT);
    }

    private static String describeBanner(Hunter leader, HunterSquad squad) {
        long cooldown = squad.bannerCooldownUntil() - leader.level().getGameTime();
        String cooldownText = cooldown > 0 ? " " + cooldown / 20 + "s" : "";
        if (leader.hasOminousBanner()) return " | ominous banner";
        if (leader.hasBanner()) return " | banner" + cooldownText;
        return cooldown > 0 ? " | banner cooldown" + cooldownText : "";
    }

    private static String describeOrder(Brain<Hunter> brain, Optional<LivingEntity> order, Optional<LivingEntity> target) {
        if (brain.hasMemoryValue(ModMemoryTypes.SQUAD_RETREAT.get())) return "Order: group retreat";
        if (brain.hasMemoryValue(ModMemoryTypes.SHOULD_RETREAT.get())) return "Retreating";
        String targetName = target.map(HunterSquadDebugInfo::nameOf).orElse(null);
        if (order.isPresent()) return "Order: attack " + targetName;
        if (brain.hasMemoryValue(ModMemoryTypes.SQUAD_POSITION.get())) return targetName != null ? "Order: move | own target " + targetName : "Order: move";
        return targetName != null ? "Own target " + targetName : "No order";
    }
}
