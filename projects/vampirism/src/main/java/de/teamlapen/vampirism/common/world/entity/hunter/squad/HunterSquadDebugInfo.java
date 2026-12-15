package de.teamlapen.vampirism.common.world.entity.hunter.squad;

import de.teamlapen.faction.api.world.ICaptureAttributes;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.tactic.VillageCaptureTactic;
import de.teamlapen.vampirism.common.world.entity.hunter.village.HunterVillageCapture;
import de.teamlapen.vampirism.common.world.entity.hunter.village.RaidAlarm;
import de.teamlapen.vampirism.common.core.ModMemoryTypes;
import de.teamlapen.vampirism.common.world.entity.ai.goals.CreeperLanternFearGoal;
import de.teamlapen.vampirism.common.world.entity.hunter.AdvancedHunter;
import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import de.teamlapen.vampirism.common.world.entity.hunter.crucifix.CrucifixOrders;
import de.teamlapen.vampirism.common.world.entity.hunter.crucifix.HunterCrucifix;
import de.teamlapen.vampirism.common.world.entity.hunter.lantern.HunterLantern;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.firing.FiringPositions;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.march.MarchPath;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.march.SquadMarch;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.retreat.ForbiddenZones;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.retreat.RallyPlanner;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.retreat.SquadRetreat;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.schedule.Activity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

public record HunterSquadDebugInfo(UUID squadId, int leaderId, Optional<Integer> targetId, Optional<Vec3> position, int role, List<UnreachableMark> unreachable,
                                   List<FieldCell> field, List<CandidateMark> candidates, float crucifixRadius, List<String> lines, Movement movement, Lanterns lanterns) {

    public static final int NO_ROLE = -1;
    private static final double CREEPER_MARK_RANGE = 16.0D;
    public static final int MARCH_MELEE = 0;
    public static final int MARCH_RANGED = 1;
    public static final int MARCH_ALCHEMIST = 2;
    public static final int MARCH_LEADER = 3;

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
            Movement.STREAM_CODEC, HunterSquadDebugInfo::movement,
            Lanterns.STREAM_CODEC, HunterSquadDebugInfo::lanterns,
            HunterSquadDebugInfo::new
    );

    public record Lanterns(float radius, List<Integer> creeperIds, List<String> creeperLabels) {

        public static final StreamCodec<RegistryFriendlyByteBuf, Lanterns> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.FLOAT, Lanterns::radius,
                ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list()), Lanterns::creeperIds,
                ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), Lanterns::creeperLabels,
                Lanterns::new
        );

        static Lanterns of(Hunter hunter, HunterSquad squad, boolean leader) {
            float radius = hunter.getLantern().isRaised() ? (float) HunterLantern.RADIUS : 0.0F;
            List<Integer> ids = new ArrayList<>();
            List<String> labels = new ArrayList<>();
            if (leader && hunter.level() instanceof ServerLevel level) {
                long now = level.getGameTime();
                Set<LivingEntity> seen = new HashSet<>();
                for (Hunter member : squad.members()) {
                    for (LivingEntity entity : member.getBrain().getMemory(MemoryModuleType.NEAREST_LIVING_ENTITIES).orElse(List.of())) {
                        if (!(entity instanceof Creeper creeper) || !HunterLantern.isRepelled(creeper) || !seen.add(creeper) || creeper.distanceTo(member) > CREEPER_MARK_RANGE) continue;
                        CreeperLanternFearGoal fear = CreeperLanternFearGoal.of(creeper);
                        String state = fear != null && fear.isAfraid(now) ? "afraid " + fear.fearLeft(now) + "t" : "calm";
                        String swell = creeper.isIgnited() ? " | ignited" : creeper.getSwellDir() > 0 ? " | swelling" : "";
                        ids.add(creeper.getId());
                        labels.add(state + swell);
                    }
                }
            }
            return new Lanterns(radius, ids, labels);
        }
    }

    public Optional<RetreatMark> retreat() {
        return this.movement.retreat();
    }

    public Optional<Vec3> withdraw() {
        return this.movement.withdraw();
    }

    public List<MarchMark> marches() {
        return this.movement.marches();
    }

    public record Movement(Optional<RetreatMark> retreat, Optional<Vec3> withdraw, List<MarchMark> marches) {

        public static final StreamCodec<RegistryFriendlyByteBuf, Movement> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.optional(RetreatMark.STREAM_CODEC), Movement::retreat,
                ByteBufCodecs.optional(Vec3.STREAM_CODEC), Movement::withdraw,
                MarchMark.STREAM_CODEC.apply(ByteBufCodecs.list()), Movement::marches,
                Movement::new
        );
    }

    public record MarchMark(List<Vec3> path, Vec3 anchor, List<Vec3> slots, List<Vec3> directions, List<Integer> roles, Optional<Vec3> hold, boolean gathering) {

        public static final StreamCodec<RegistryFriendlyByteBuf, MarchMark> STREAM_CODEC = StreamCodec.composite(
                Vec3.STREAM_CODEC.apply(ByteBufCodecs.list()), MarchMark::path,
                Vec3.STREAM_CODEC, MarchMark::anchor,
                Vec3.STREAM_CODEC.apply(ByteBufCodecs.list()), MarchMark::slots,
                Vec3.STREAM_CODEC.apply(ByteBufCodecs.list()), MarchMark::directions,
                ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list()), MarchMark::roles,
                ByteBufCodecs.optional(Vec3.STREAM_CODEC), MarchMark::hold,
                ByteBufCodecs.BOOL, MarchMark::gathering,
                MarchMark::new
        );

        static @Nullable MarchMark of(SquadMarch march, @Nullable Hunter leader, long now) {
            MarchPath path = march.path();
            if (path == null) return null;
            List<Vec3> slots = new ArrayList<>();
            List<Vec3> directions = new ArrayList<>();
            List<Integer> roles = new ArrayList<>();
            for (SquadMarch.SlotMark slot : march.slotMarks(now)) {
                slots.add(slot.position());
                directions.add(slot.direction());
                Hunter hunter = slot.hunter();
                roles.add(hunter == leader ? MARCH_LEADER : hunter.isRangedClass() ? MARCH_RANGED : hunter.isAlchemistClass() ? MARCH_ALCHEMIST : MARCH_MELEE);
            }
            MarchPath.Range holding = march.holding();
            Optional<Vec3> hold = holding != null ? Optional.of(path.pointAt(holding.end())) : Optional.empty();
            return new MarchMark(path.points(), path.pointAt(march.anchor()), slots, directions, roles, hold, march.isGathering());
        }
    }

    public record RetreatMark(Optional<Vec3> rally, Vec3 axis, List<Vec3> slots, List<Vec3> lines, List<Integer> wingA, List<Integer> wingB, boolean holdingA,
                              List<Vec3> trail, List<Vec3> zoneCenters, List<Float> zoneRadii, List<Vec3> candidates) {

        public static final StreamCodec<RegistryFriendlyByteBuf, RetreatMark> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.optional(Vec3.STREAM_CODEC), RetreatMark::rally,
                Vec3.STREAM_CODEC, RetreatMark::axis,
                Vec3.STREAM_CODEC.apply(ByteBufCodecs.list()), RetreatMark::slots,
                Vec3.STREAM_CODEC.apply(ByteBufCodecs.list()), RetreatMark::lines,
                ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list()), RetreatMark::wingA,
                ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list()), RetreatMark::wingB,
                ByteBufCodecs.BOOL, RetreatMark::holdingA,
                Vec3.STREAM_CODEC.apply(ByteBufCodecs.list()), RetreatMark::trail,
                Vec3.STREAM_CODEC.apply(ByteBufCodecs.list()), RetreatMark::zoneCenters,
                ByteBufCodecs.FLOAT.apply(ByteBufCodecs.list()), RetreatMark::zoneRadii,
                Vec3.STREAM_CODEC.apply(ByteBufCodecs.list()), RetreatMark::candidates,
                RetreatMark::new
        );

        static RetreatMark of(SquadRetreat.Debug debug) {
            return new RetreatMark(debug.rally(), debug.axis(), List.copyOf(debug.slots().values()), debug.lines(), debug.wingA(), debug.wingB(), debug.holdingA(), debug.trail(),
                    debug.zones().stream().map(ForbiddenZones.Zone::center).toList(), debug.zones().stream().map(zone -> (float) zone.radius()).toList(),
                    debug.candidates().stream().map(RallyPlanner.Candidate::position).toList());
        }
    }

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

    private static @Nullable String describeRaidAlarm(Hunter hunter, HunterSquad squad) {
        if (!(hunter.level() instanceof ServerLevel level)) return null;
        HunterVillageCapture village = VillageCaptureTactic.findVillage(squad);
        ICaptureAttributes attributes = village != null ? village.attributes() : null;
        if (attributes == null) return null;
        RaidAlarm alarm = RaidAlarm.peek(level, attributes.getPosition());
        return alarm != null ? alarm.describe(level.getGameTime()) : null;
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
        List<MarchMark> marches = new ArrayList<>();
        Optional<RetreatMark> retreat = Optional.empty();
        if (hunter == leader) {
            long[] cells = squad.firing().debugCells();
            int[] ticks = squad.firing().debugTicks();
            for (int i = 0; i < cells.length; i++) {
                field.add(new FieldCell(BlockPos.of(cells[i]), ticks[i]));
            }
            SquadRetreat.Debug debug = squad.retreat().debug();
            String mode = debug.state() + (squad.threatCount() > 0 ? ", threats " + squad.threatCount() : "");
            String post = squad.post() != null ? " | post r" + squad.post().radius() : "";
            String unreachable = squad.unreachable().isEmpty() ? "" : " | unreachable " + squad.unreachable().entries().size();
            lines.add("Leader | " + squad.id().toString().substring(0, 4) + " | " + squad.members().size() + "/" + squad.maxSize() + " | " + mode + post + unreachable + describeCrucifixes(squad) + describeBanner(hunter, squad));
            lines.add(describeRetreat(debug));
            if (!debug.event().isEmpty()) lines.add("Last: " + debug.event());
            String alarm = describeRaidAlarm(hunter, squad);
            if (alarm != null) lines.add(alarm);
            retreat = Optional.of(RetreatMark.of(debug));
            for (UnreachableThreats.Entry entry : squad.unreachable().entries()) {
                marks.add(describeEntry(hunter.level().getGameTime(), entry));
            }
            long time = hunter.level().getGameTime();
            describeMarch(lines, "March", squad.march(), time);
            for (SquadMarch pair : squad.pairs()) {
                describeMarch(lines, "Pair", pair, time);
            }
            MarchMark main = MarchMark.of(squad.march(), leader, time);
            if (main != null) marches.add(main);
            for (SquadMarch pair : squad.pairs()) {
                MarchMark mark = MarchMark.of(pair, leader, time);
                if (mark != null) marches.add(mark);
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
        SquadMarch march = SquadMarch.of(hunter);
        SquadMarch.Member member = march != null ? march.member(hunter) : null;
        if (member != null) {
            String ignored = march.isIgnored(hunter) ? " | ignored" : "";
            lines.add(String.format(Locale.ROOT, "%s: %s | e %+.1f | tempo %.3f%s%s", march.isPair() ? "Pair" : "March", member.mode().name().toLowerCase(Locale.ROOT), member.error(), member.tempo(), member.isRunning() ? " | run" : "", ignored));
        }

        HunterCrucifix crucifix = hunter.getCrucifix();
        CrucifixOrders.Order crucifixOrder = squad.crucifixOrders().get(hunter, now);
        if (crucifix.isRaised() || crucifixOrder != null) {
            String raised = crucifix.isRaised() ? "raised " + crucifix.heldTicks(now) + "/" + crucifix.holdLimit() + "t r" + Math.round(crucifix.radius()) : HunterCrucifix.isReady(hunter) ? "ready" : "not ready";
            lines.add("Crucifix: " + raised + (crucifixOrder != null ? " | order " + crucifixOrder.describe() : ""));
        }

        return new HunterSquadDebugInfo(squad.id(), leader != null ? leader.getId() : hunter.getId(), target.map(LivingEntity::getId), brain.getMemory(ModMemoryTypes.SQUAD_POSITION.get()), role != null ? role.ordinal() : NO_ROLE, marks, field, candidates, (float) crucifix.radius(), lines,
                new Movement(retreat, brain.getMemory(ModMemoryTypes.SQUAD_WITHDRAW.get()).map(WithdrawOrder::target), marches), Lanterns.of(hunter, squad, hunter == leader));
    }

    private static void describeMarch(List<String> lines, String label, SquadMarch march, long now) {
        if (march.path() == null && march.state() == SquadMarch.State.IDLE) return;
        String state = march.state().name().toLowerCase(Locale.ROOT);
        String pause = march.isPaused() ? " " + march.pauseLeft(now) + "t" + (march.isGathering() ? " circle" : "") : "";
        String tempo = String.format(Locale.ROOT, " | v %.3f/%.3f", march.tempo(), march.baseTempo());
        String flags = (march.isGuard() ? " | guard" : "") + (march.tether() != null ? " | near busy" : "") + (march.isHeld() ? " | held" : "");
        long lag = march.lagWaitTicks(now);
        String lagText = lag > 0 ? " | lag wait " + lag + "t" : "";
        MarchPath.Range holding = march.holding();
        String hold = holding != null ? " | hold " + holding.kind().name().toLowerCase(Locale.ROOT) + " " + march.holdTicks(now) + "t" : "";
        lines.add(String.format(Locale.ROOT, "%s: %s%s | %s w%d%s%s%s%s", label, state, pause, march.form().name().toLowerCase(Locale.ROOT), march.width(), tempo, flags, lagText, hold));
        if (!march.event().isEmpty()) lines.add(label + " last: " + march.event());
    }

    private static String describeRetreat(SquadRetreat.Debug debug) {
        String ratio = Double.isInfinite(debug.ratio()) ? "-" : String.format(Locale.ROOT, "%.2f", debug.ratio());
        String variant = debug.cornered() != null ? "cornered, " + debug.cornered() : debug.variant().name().toLowerCase(Locale.ROOT);
        String rally = debug.rally().map(point -> String.format(Locale.ROOT, " | rally %d %d %d", Mth.floor(point.x), Mth.floor(point.y), Mth.floor(point.z))).orElse("");
        return String.format(Locale.ROOT, "Retreat: %s | R %s | morale %.2f%s", variant, ratio, debug.morale(), rally);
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
        String wounded = brain.hasMemoryValue(ModMemoryTypes.WOUNDED.get()) ? " | wounded" : "";
        Optional<WithdrawOrder> withdraw = brain.getMemory(ModMemoryTypes.SQUAD_WITHDRAW.get());
        if (withdraw.isPresent()) return "Order: withdraw (" + (withdraw.get().run() ? "run" : "walk") + ")" + wounded;
        if (!wounded.isEmpty() && order.isEmpty()) return "Wounded";
        String targetName = target.map(HunterSquadDebugInfo::nameOf).orElse(null);
        if (order.isPresent()) return "Order: attack " + targetName;
        if (brain.hasMemoryValue(ModMemoryTypes.SQUAD_POSITION.get())) return targetName != null ? "Order: move | own target " + targetName : "Order: move";
        return targetName != null ? "Own target " + targetName : "No order";
    }
}
