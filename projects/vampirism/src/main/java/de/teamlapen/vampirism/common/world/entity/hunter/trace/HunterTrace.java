package de.teamlapen.vampirism.common.world.entity.hunter.trace;

import de.teamlapen.vampirism.common.world.entity.hunter.expression.HunterExpression;
import com.mojang.logging.LogUtils;
import de.teamlapen.vampirism.common.world.entity.ai.navigation.HunterPathNavigation;
import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import de.teamlapen.vampirism.common.world.entity.hunter.HunterDebugInfo;
import de.teamlapen.vampirism.common.world.entity.hunter.HunterGazeDebugInfo;
import de.teamlapen.vampirism.common.world.entity.hunter.HunterPathDebugInfo;
import de.teamlapen.vampirism.common.world.entity.hunter.brain.HunterMoveControl;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.HunterSquad;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.HunterSquadDebugInfo;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.behavior.BehaviorControl;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.schedule.Activity;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Collectors;

public final class HunterTrace {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Map<UUID, HunterTrace> ACTIVE = new HashMap<>();
    private static final Map<Integer, TraceArea> WATCHERS = new TreeMap<>();
    private static final int WATCH_INTERVAL = 10;
    private static int nextWatchId = 1;
    private static final DateTimeFormatter FILE_TIME = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss", Locale.ROOT);
    private static final StackWalker WALKER = StackWalker.getInstance();
    private static final Set<String> NAVIGATION_CLASSES = Set.of(
            HunterPathNavigation.class.getName(),
            "net.minecraft.world.entity.ai.navigation.PathNavigation",
            "net.minecraft.world.entity.ai.navigation.GroundPathNavigation"
    );
    private static final Set<String> PLUMBING_METHODS = Set.of("createPath", "createPathAvoidingStrands", "createGroupPath", "moveTo", "moveToPath", "stop", "probe", "shouldRecomputePath");
    private static final int CALLER_FRAMES = 4;
    private static final int MAX_BEHAVIOR_NAME = 100;
    private static final int SNAPSHOT_INTERVAL = 20;
    private static final int FLAP_WINDOW = 20;
    private static final int FLAP_LIMIT = 4;
    private static final int FLAP_SUMMARY_INTERVAL = 100;
    private static final int MAX_FLAP_VALUES = 6;
    private static final int CHURN_WINDOW = 40;
    private static final int CHURN_LIMIT = 6;
    private static final int WARN_COOLDOWN = 100;
    private static final int DUMP_COOLDOWN = 400;
    private static final int STALL_TICKS = 60;
    private static final double STALL_DISTANCE = 0.3D;
    private static final Set<String> NOISY_MEMORY_PARTS = Set.of("nearest", "visible", "look_target", "see_time", "candidates", "hurt_by_entities", "interactable_doors", "doors_to_close", "gates_to_close");

    private final UUID id;
    private final java.nio.file.Path file;
    private final BufferedWriter writer;
    private final long started;
    private @Nullable Integer watcher;
    private Hunter hunter;
    private boolean detached;
    private final Map<String, Tracked> tracked = new HashMap<>();
    private final Map<String, String> memories = new TreeMap<>();
    private Set<String> behaviors = Set.of();
    private final Map<String, List<String>> snapshotLines = new HashMap<>();
    private final Deque<Long> pathCreations = new ArrayDeque<>();
    private @Nullable Path lastPath;
    private boolean lastPathDone = true;
    private Vec3 stallAnchor;
    private long stallSince;
    private long lastChurnWarning = Long.MIN_VALUE / 2;
    private long lastStallWarning = Long.MIN_VALUE / 2;
    private long lastDump = Long.MIN_VALUE / 2;

    private HunterTrace(Hunter hunter, java.nio.file.Path file, BufferedWriter writer) {
        this.id = hunter.getUUID();
        this.hunter = hunter;
        this.file = file;
        this.writer = writer;
        this.started = hunter.level().getGameTime();
        this.stallAnchor = hunter.position();
        this.stallSince = this.started;
    }

    public static java.nio.file.Path start(Hunter hunter, String startedBy) throws IOException {
        return open(hunter, startedBy).file;
    }

    private static HunterTrace open(Hunter hunter, String startedBy) throws IOException {
        HunterTrace existing = ACTIVE.remove(hunter.getUUID());
        if (existing != null) existing.close("restarted by " + startedBy);
        ServerLevel level = (ServerLevel) hunter.level();
        java.nio.file.Path directory = level.getServer().getServerDirectory().resolve("logs").resolve("hunter-trace");
        Files.createDirectories(directory);
        java.nio.file.Path file = directory.resolve("hunter-" + hunter.getId() + "-" + hunter.getUUID().toString().substring(0, 8) + "-" + LocalDateTime.now().format(FILE_TIME) + ".log").toAbsolutePath();
        HunterTrace trace = new HunterTrace(hunter, file, Files.newBufferedWriter(file, StandardCharsets.UTF_8));
        ACTIVE.put(hunter.getUUID(), trace);
        trace.writeHeader(startedBy);
        LOGGER.info("Hunter trace for {} started, writing to {}", TraceFormat.entity(hunter), file);
        return trace;
    }

    public static java.nio.file.@Nullable Path stop(Entity hunter, String reason) {
        HunterTrace trace = ACTIVE.remove(hunter.getUUID());
        if (trace == null) return null;
        trace.close(reason);
        return trace.file;
    }

    public static List<java.nio.file.Path> stopAll(String reason) {
        WATCHERS.clear();
        List<java.nio.file.Path> files = new ArrayList<>();
        for (HunterTrace trace : List.copyOf(ACTIVE.values())) {
            trace.close(reason);
            files.add(trace.file);
        }
        ACTIVE.clear();
        return files;
    }

    public static int watch(TraceArea area) {
        int id = nextWatchId;
        nextWatchId++;
        WATCHERS.put(id, area);
        return id;
    }

    public static @Nullable List<java.nio.file.Path> unwatch(int id, String reason) {
        if (WATCHERS.remove(id) == null) return null;
        List<java.nio.file.Path> files = new ArrayList<>();
        ACTIVE.values().removeIf(trace -> {
            if (trace.watcher == null || trace.watcher != id) return false;
            trace.close(reason);
            files.add(trace.file);
            return true;
        });
        return files;
    }

    public static List<java.nio.file.Path> unwatchAll(String reason) {
        List<java.nio.file.Path> files = new ArrayList<>();
        for (int id : List.copyOf(WATCHERS.keySet())) {
            List<java.nio.file.Path> closed = unwatch(id, reason);
            if (closed != null) files.addAll(closed);
        }
        return files;
    }

    public static Map<Integer, TraceArea> watchers() {
        return Map.copyOf(WATCHERS);
    }

    private static void checkWatchers(Hunter hunter) {
        if (ACTIVE.containsKey(hunter.getUUID()) || !(hunter.level() instanceof ServerLevel)) return;
        for (Map.Entry<Integer, TraceArea> entry : WATCHERS.entrySet()) {
            if (!entry.getValue().contains(hunter)) continue;
            try {
                open(hunter, "area watch #" + entry.getKey()).watcher = entry.getKey();
            } catch (IOException e) {
                LOGGER.warn("Could not start the hunter trace for {}", TraceFormat.entity(hunter), e);
            }
            return;
        }
    }

    public static int mark(String text) {
        for (HunterTrace trace : ACTIVE.values()) {
            trace.write("MARK", text.isEmpty() ? "(no text)" : text);
            if (!trace.detached) trace.dump("marked", trace.hunter.level().getGameTime(), true);
        }
        return ACTIVE.size();
    }

    public static Collection<java.nio.file.Path> activeFiles() {
        return ACTIVE.values().stream().map(trace -> trace.file).toList();
    }

    public static @Nullable HunterTrace of(Entity entity) {
        if (ACTIVE.isEmpty() || !(entity instanceof Hunter) || entity.level().isClientSide()) return null;
        HunterTrace trace = ACTIVE.get(entity.getUUID());
        return trace != null && trace.hunter == entity ? trace : null;
    }

    public static void tick(Hunter hunter) {
        if (!WATCHERS.isEmpty() && (hunter.tickCount + hunter.getId()) % WATCH_INTERVAL == 0) checkWatchers(hunter);
        if (ACTIVE.isEmpty()) return;
        HunterTrace trace = ACTIVE.get(hunter.getUUID());
        if (trace == null) return;
        if (trace.hunter != hunter || trace.detached) {
            trace.hunter = hunter;
            trace.detached = false;
            trace.write("TRACE", "reattached to the reloaded hunter " + TraceFormat.entity(hunter) + " at " + TraceFormat.vec(hunter.position()));
        }
        trace.tick();
    }

    public static void onRemoved(Hunter hunter, Entity.RemovalReason reason) {
        HunterTrace trace = of(hunter);
        if (trace == null) return;
        trace.write("TRACE", "hunter removed: " + reason.name().toLowerCase(Locale.ROOT) + " at " + TraceFormat.vec(hunter.position()));
        if (reason.shouldDestroy()) {
            ACTIVE.remove(hunter.getUUID());
            trace.close("hunter is gone");
        } else {
            trace.detached = true;
        }
    }

    public void pathCreated(Set<BlockPos> targets, int reachRange, @Nullable Path path, String kind) {
        long now = this.hunter.level().getGameTime();
        String targetText = targets.size() == 1 ? targets.iterator().next().toShortString() : targets.size() + " targets";
        write("PATH", kind + " to " + targetText + " reach " + reachRange + " -> " + TraceFormat.path(path) + " | by " + caller());
        if (!kind.startsWith("probe")) {
            this.pathCreations.addLast(now);
            while (!this.pathCreations.isEmpty() && this.pathCreations.peekFirst() < now - CHURN_WINDOW) this.pathCreations.removeFirst();
        }
    }

    public void pathAccepted(@Nullable Path path, boolean accepted) {
        if (accepted) {
            write("PATH", "follows " + TraceFormat.path(path) + " | by " + caller());
            this.lastPath = path;
            this.lastPathDone = path == null || path.isDone();
        } else {
            write("PATH", "refused to follow " + TraceFormat.path(path) + " | by " + caller());
        }
    }

    public void pathStopped(@Nullable Path path) {
        if (path == null || path.isDone()) return;
        write("PATH", "stopped at node " + path.getNextNodeIndex() + "/" + path.getNodeCount() + " | by " + caller());
        this.lastPath = null;
        this.lastPathDone = true;
    }

    public void note(String category, String text) {
        write(category, text + " | by " + caller());
    }

    private void tick() {
        long now = this.hunter.level().getGameTime();
        Brain<Hunter> brain = this.hunter.getBrain();
        update("activity", brain.getActiveNonCoreActivity().map(Activity::getName).orElse("none"), now);
        updateBehaviors(brain, now);
        updateMemories(brain, now);
        if (this.hunter.getNavigation() instanceof HunterPathNavigation navigation) {
            update("follow", navigation.getFollowMode(), now);
            Path path = navigation.getPath();
            if (path != this.lastPath) {
                if (path != null) write("PATH", "replaced by " + TraceFormat.path(path));
                else if (!this.lastPathDone) write("PATH", "cleared before it was finished");
                this.lastPath = path;
                this.lastPathDone = path == null || path.isDone();
            } else if (path != null && path.isDone() && !this.lastPathDone) {
                this.lastPathDone = true;
                write("PATH", "finished at " + TraceFormat.vec(this.hunter.position()) + (path.canReach() ? "" : " (partial path, target not reached)"));
            }
        }
        if (this.hunter.getMoveControl() instanceof HunterMoveControl control) {
            update("move", control.getOperationName(), now);
            List<String> leap = control.getLeaps().describe();
            update("leap", leap.isEmpty() ? "none" : leap.getFirst().replaceAll(" \\d+t", ""), now);
            List<String> passage = control.getPassages().describe();
            update("passage", passage.isEmpty() ? "none" : passage.getFirst(), now);
        }
        update("gaze", this.hunter.getGaze().mode().name().toLowerCase(Locale.ROOT) + ", mind " + this.hunter.getGaze().mind().name().toLowerCase(Locale.ROOT), now);
        ResourceKey<HunterExpression> expression = this.hunter.getGaze().expression();
        update("expression", expression == null ? "calm" : expression.identifier().getPath(), now);
        update("shot", this.hunter.getShotStatus(), now);
        update("sidearm", this.hunter.getSidearm().status(), now);
        String hazard = this.hunter.getHazards().describe();
        update("hazard", hazard != null ? hazard.replaceAll(" \\d+t", "") : "none", now);
        String descent = this.hunter.getDescent().describe();
        update("descent", descent != null ? descent.replaceAll(" -?\\d+t", "").replaceAll("budget [\\d.]+, drop \\d+", "budget").replaceAll(" \\d+ blocks away", "") : "none", now);
        writeMotion();
        HunterSquad squad = this.hunter.getSquad();
        update("squad", squad == null ? "none" : squad.id().toString().substring(0, 4) + (squad.leader() == this.hunter ? " leader" : " member") + ", " + squad.members().size() + " members, "
                + squad.strategy().getClass().getSimpleName() + (squad.isOnGuard(now) ? ", on guard" : ""), now);
        flushFlaps(now);
        checkChurn(now);
        checkStall(now);
        if ((now - this.started) % SNAPSHOT_INTERVAL == 0) snapshot(now, false);
        flush();
    }

    private void updateBehaviors(Brain<Hunter> brain, long now) {
        Set<String> current = brain.getRunningBehaviors().stream().map(HunterTrace::behaviorName).collect(Collectors.toCollection(TreeSet::new));
        if (current.equals(this.behaviors)) return;
        for (String name : current) {
            if (!this.behaviors.contains(name)) update("behavior " + name, "running", now);
        }
        for (String name : this.behaviors) {
            if (!current.contains(name)) update("behavior " + name, "stopped", now);
        }
        this.behaviors = current;
    }

    private static String behaviorName(BehaviorControl<?> behavior) {
        String debug = behavior.debugString();
        if (debug.isEmpty() || debug.startsWith(":")) {
            String name = behavior.getClass().getName();
            debug = name.substring(name.lastIndexOf('.') + 1) + debug;
        }
        return debug.length() > MAX_BEHAVIOR_NAME ? debug.substring(0, MAX_BEHAVIOR_NAME) + "…" : debug;
    }

    private void updateMemories(Brain<Hunter> brain, long now) {
        Map<String, String> current = new TreeMap<>();
        brain.forEach(new Brain.Visitor() {
            @Override
            public <U> void acceptEmpty(MemoryModuleType<U> type) {
            }

            @Override
            public <U> void accept(MemoryModuleType<U> type, U value) {
                String name = memoryName(type);
                if (!isNoisy(name)) current.put(name, TraceFormat.value(value));
            }

            @Override
            public <U> void accept(MemoryModuleType<U> type, U value, long timeToLive) {
                accept(type, value);
            }
        });
        for (Map.Entry<String, String> entry : current.entrySet()) {
            if (!entry.getValue().equals(this.memories.get(entry.getKey()))) update("memory " + entry.getKey(), entry.getValue(), now);
        }
        for (String name : this.memories.keySet()) {
            if (!current.containsKey(name)) update("memory " + name, "(erased)", now);
        }
        this.memories.clear();
        this.memories.putAll(current);
    }

    private static String memoryName(MemoryModuleType<?> type) {
        Identifier key = BuiltInRegistries.MEMORY_MODULE_TYPE.getKey(type);
        return key == null ? type.toString() : key.getNamespace().equals("minecraft") ? key.getPath() : key.toString();
    }

    private static boolean isNoisy(String name) {
        if (name.equals("path")) return true;
        for (String part : NOISY_MEMORY_PARTS) {
            if (name.contains(part)) return true;
        }
        return false;
    }

    private void update(String key, String value, long now) {
        Tracked state = this.tracked.computeIfAbsent(key, _ -> new Tracked());
        if (value.equals(state.value)) return;
        String previous = state.value;
        state.value = value;
        state.lastChange = now;
        while (!state.changes.isEmpty() && state.changes.peekFirst() < now - FLAP_WINDOW) state.changes.removeFirst();
        state.changes.addLast(now);
        if (previous == null && value.equals("none")) return;
        if (state.changes.size() > FLAP_LIMIT) {
            if (state.suppressed == 0) state.flapStart = now;
            state.suppressed++;
            if (state.values.size() < MAX_FLAP_VALUES) state.values.add(value);
            return;
        }
        write(category(key), key + ": " + (previous == null ? "" : previous + " -> ") + value);
    }

    private void flushFlaps(long now) {
        for (Map.Entry<String, Tracked> entry : this.tracked.entrySet()) {
            Tracked state = entry.getValue();
            if (state.suppressed == 0) continue;
            boolean settled = now - state.lastChange >= FLAP_WINDOW;
            if (!settled && now - state.lastSummary < FLAP_SUMMARY_INTERVAL) continue;
            write("FLAP", entry.getKey() + " changed " + state.suppressed + " more times in " + (now - state.flapStart) + "t between " + state.values
                    + (settled ? ", settled on " + state.value : ", still changing, now " + state.value));
            state.suppressed = 0;
            state.values.clear();
            state.lastSummary = now;
        }
    }

    private static String category(String key) {
        int space = key.indexOf(' ');
        return (space > 0 ? key.substring(0, space) : key).toUpperCase(Locale.ROOT);
    }

    private void checkChurn(long now) {
        while (!this.pathCreations.isEmpty() && this.pathCreations.peekFirst() < now - CHURN_WINDOW) this.pathCreations.removeFirst();
        if (this.pathCreations.size() < CHURN_LIMIT || now - this.lastChurnWarning < WARN_COOLDOWN) return;
        this.lastChurnWarning = now;
        write("WARN", "path churn: " + this.pathCreations.size() + " paths built in the last " + CHURN_WINDOW + "t");
        dump("path churn", now, false);
    }

    private void checkStall(long now) {
        boolean following = !this.hunter.getNavigation().isDone();
        if (!following || this.hunter.position().distanceTo(this.stallAnchor) > STALL_DISTANCE) {
            this.stallAnchor = this.hunter.position();
            this.stallSince = now;
            return;
        }
        if (now - this.stallSince < STALL_TICKS || now - this.lastStallWarning < WARN_COOLDOWN) return;
        this.lastStallWarning = now;
        write("WARN", "stalled: has a path but moved less than " + STALL_DISTANCE + " blocks in " + (now - this.stallSince) + "t");
        dump("stall", now, false);
    }

    private void writeMotion() {
        if (!(this.hunter.getNavigation() instanceof HunterPathNavigation navigation) || !(this.hunter.getMoveControl() instanceof HunterMoveControl control)) return;
        String follow = navigation.getFollowMode();
        boolean watched = !this.hunter.onGround() || follow.contains("drop") || follow.startsWith("leap") || "jumping".equals(control.getOperationName());
        if (!watched) return;
        Vec3 motion = this.hunter.getDeltaMovement();
        write("MOTION", String.format(Locale.ROOT, "pos %s | motion %.3f %.3f %.3f | %s%s | yaw %.0f body %.0f | input %.2f %.2f | wanted %.2f %.2f %.2f | %s, %s | fall %.1f",
                TraceFormat.vec(this.hunter.position()), motion.x, motion.y, motion.z, this.hunter.onGround() ? "ground" : "air", this.hunter.horizontalCollision ? ", wall" : "",
                this.hunter.getYRot(), this.hunter.yBodyRot, this.hunter.zza, this.hunter.xxa, control.getWantedX(), control.getWantedY(), control.getWantedZ(),
                follow, control.getOperationName(), this.hunter.fallDistance));
    }

    private void snapshot(long now, boolean full) {
        Vec3 motion = this.hunter.getDeltaMovement();
        write("STATE", String.format(Locale.ROOT, "pos %s | motion %.3f %.3f %.3f | %s%s%s | yaw %.0f body %.0f head %.0f | speed %.3f | hp %.1f/%.1f | fall %.1f",
                TraceFormat.vec(this.hunter.position()), motion.x, motion.y, motion.z, this.hunter.onGround() ? "ground" : "air",
                this.hunter.horizontalCollision ? ", wall" : "", this.hunter.isInWater() ? ", water" : "", this.hunter.getYRot(), this.hunter.yBodyRot, this.hunter.getYHeadRot(),
                this.hunter.getSpeed(), this.hunter.getHealth(), this.hunter.getMaxHealth(), this.hunter.fallDistance));
        section("info", HunterDebugInfo.of(this.hunter).lines(), full);
        HunterPathDebugInfo path = HunterPathDebugInfo.of(this.hunter);
        section("path", path != null ? path.lines() : List.of(), full);
        section("gaze", HunterGazeDebugInfo.of(this.hunter).lines(), full);
        HunterSquadDebugInfo squad = HunterSquadDebugInfo.of(this.hunter);
        section("squad", squad != null ? squad.lines() : List.of(), full);
    }

    private void section(String name, List<String> lines, boolean full) {
        List<String> previous = this.snapshotLines.getOrDefault(name, List.of());
        this.snapshotLines.put(name, lines);
        if (full) {
            for (String line : lines) write("DEBUG", name + " | " + line);
            return;
        }
        Set<String> old = new HashSet<>(previous);
        for (String line : lines) {
            if (!old.contains(line)) write("DEBUG", name + " | " + line);
        }
    }

    private void dump(String reason, long now, boolean force) {
        if (!force && now - this.lastDump < DUMP_COOLDOWN) return;
        this.lastDump = now;
        write("DUMP", "--- " + reason + " ---");
        snapshot(now, true);
        for (String line : TraceSurroundings.describe(this.hunter)) write("DUMP", line);
        for (String line : TraceSurroundings.describePath(this.hunter.getNavigation().getPath(), this.hunter.level())) write("DUMP", line);
        write("DUMP", "Recent history:");
        for (String line : this.hunter.getTraceHistory().describe(now)) write("DUMP", line);
        write("DUMP", "--- end of " + reason + " ---");
    }

    private void writeHeader(String startedBy) {
        long now = this.hunter.level().getGameTime();
        write("TRACE", "started by " + startedBy + " for " + TraceFormat.entity(this.hunter) + " \"" + this.hunter.getName().getString() + "\" (" + this.hunter.getHunterClass().getSerializedName() + ", level " + this.hunter.getFactionLevel()
                + ") in " + this.hunter.level().dimension().identifier() + ", uuid " + this.hunter.getUUID());
        write("TRACE", "Lines: [t+ticks since start | game time] CATEGORY text. Repeated quick changes of one value are folded into FLAP lines.");
        Set<String> behaviors = new LinkedHashSet<>();
        this.hunter.getBrain().getRunningBehaviors().forEach(behavior -> behaviors.add(behaviorName(behavior)));
        write("TRACE", "running behaviors: " + behaviors);
        this.hunter.getBrain().forEach(new Brain.Visitor() {
            @Override
            public <U> void acceptEmpty(MemoryModuleType<U> type) {
            }

            @Override
            public <U> void accept(MemoryModuleType<U> type, U value) {
                write("TRACE", "memory " + memoryName(type) + " = " + TraceFormat.value(value));
            }

            @Override
            public <U> void accept(MemoryModuleType<U> type, U value, long timeToLive) {
                write("TRACE", "memory " + memoryName(type) + " = " + TraceFormat.value(value) + " (expires in " + timeToLive + "t)");
            }
        });
        dump("state at start", now, true);
        flush();
    }

    private static String caller() {
        return WALKER.walk(frames -> frames
                .filter(frame -> !frame.getClassName().equals(HunterTrace.class.getName())
                        && !(NAVIGATION_CLASSES.contains(frame.getClassName()) && PLUMBING_METHODS.contains(frame.getMethodName())))
                .limit(CALLER_FRAMES)
                .map(frame -> {
                    String name = frame.getClassName();
                    return name.substring(name.lastIndexOf('.') + 1) + "." + frame.getMethodName() + ":" + frame.getLineNumber();
                })
                .collect(Collectors.joining(" < ")));
    }

    private void write(String category, String text) {
        try {
            long now = this.hunter.level().getGameTime();
            this.writer.write(String.format(Locale.ROOT, "[t+%d | %d] %-8s %s", now - this.started, now, category, text));
            this.writer.newLine();
        } catch (IOException e) {
            LOGGER.warn("Hunter trace {} failed, stopping it", this.file, e);
            ACTIVE.remove(this.id);
            closeQuietly();
        }
    }

    private void flush() {
        try {
            this.writer.flush();
        } catch (IOException e) {
            LOGGER.warn("Hunter trace {} failed to flush", this.file, e);
        }
    }

    private void close(String reason) {
        write("TRACE", "stopped: " + reason);
        closeQuietly();
        LOGGER.info("Hunter trace {} stopped: {}", this.file, reason);
    }

    private void closeQuietly() {
        try {
            this.writer.close();
        } catch (IOException ignored) {
        }
    }

    private static final class Tracked {
        private @Nullable String value;
        private final Deque<Long> changes = new ArrayDeque<>();
        private final Set<String> values = new LinkedHashSet<>();
        private int suppressed;
        private long flapStart;
        private long lastChange;
        private long lastSummary;
    }
}
