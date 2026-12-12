package de.teamlapen.vampirism.common.world.entity.hunter.trace;

import de.teamlapen.vampirism.common.config.ModConfig;
import de.teamlapen.vampirism.common.world.entity.ai.navigation.HunterPathNavigation;
import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import de.teamlapen.vampirism.common.world.entity.hunter.brain.HunterMoveControl;
import net.minecraft.world.entity.schedule.Activity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;

public class TraceHistory {

    private static final int POSITION_INTERVAL = 5;
    private static final int MAX_POSITIONS = 120;
    private static final int MAX_EVENTS = 64;

    private final Deque<Sample> positions = new ArrayDeque<>();
    private final Deque<Entry> events = new ArrayDeque<>();
    private String activity = "";
    private String followMode = "";
    private String operation = "";

    public static boolean isEnabled() {
        return ModConfig.server().hunterTraceHistory.get();
    }

    public void tick(Hunter hunter) {
        if (!isEnabled()) {
            if (!this.positions.isEmpty() || !this.events.isEmpty()) clear();
            return;
        }
        long now = hunter.level().getGameTime();
        if (now % POSITION_INTERVAL == 0) {
            if (this.positions.size() >= MAX_POSITIONS) this.positions.removeFirst();
            this.positions.addLast(new Sample(now, hunter.position(), hunter.onGround()));
        }
        String activity = hunter.getBrain().getActiveNonCoreActivity().map(Activity::getName).orElse("none");
        if (!activity.equals(this.activity)) {
            this.activity = activity;
            add(now, "activity " + activity);
        }
        if (hunter.getNavigation() instanceof HunterPathNavigation navigation && !navigation.getFollowMode().equals(this.followMode)) {
            this.followMode = navigation.getFollowMode();
            add(now, "follow " + this.followMode);
        }
        if (hunter.getMoveControl() instanceof HunterMoveControl control && !control.getOperationName().equals(this.operation)) {
            this.operation = control.getOperationName();
            add(now, "move " + this.operation);
        }
    }

    private void clear() {
        this.positions.clear();
        this.events.clear();
        this.activity = "";
        this.followMode = "";
        this.operation = "";
    }

    public void add(long time, String text) {
        if (!isEnabled()) return;
        if (this.events.size() >= MAX_EVENTS) this.events.removeFirst();
        this.events.addLast(new Entry(time, text));
    }

    public List<String> describe(long now) {
        List<String> lines = new ArrayList<>();
        if (!isEnabled()) {
            lines.add("History disabled (serverConfig hunterAi.traceHistory)");
            return lines;
        }
        lines.add("Positions (every " + POSITION_INTERVAL + "t):");
        for (Sample sample : this.positions) {
            lines.add(String.format(Locale.ROOT, "  t-%-4d %.2f %.2f %.2f%s", now - sample.time, sample.position.x, sample.position.y, sample.position.z, sample.onGround ? "" : " air"));
        }
        lines.add("Events:");
        for (Entry entry : this.events) {
            lines.add(String.format(Locale.ROOT, "  t-%-4d %s", now - entry.time, entry.text));
        }
        return lines;
    }

    private record Sample(long time, Vec3 position, boolean onGround) {
    }

    private record Entry(long time, String text) {
    }
}
