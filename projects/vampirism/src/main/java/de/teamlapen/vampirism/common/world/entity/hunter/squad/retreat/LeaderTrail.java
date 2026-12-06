package de.teamlapen.vampirism.common.world.entity.hunter.squad.retreat;

import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

public class LeaderTrail {

    private static final long INTERVAL = 40L;
    private static final double MIN_STEP = 3.0D;
    private static final int MAX_POINTS = 32;

    private final ArrayDeque<Vec3> points = new ArrayDeque<>();
    private long lastSample = Long.MIN_VALUE;

    public void update(Hunter leader, long now) {
        if (this.lastSample != Long.MIN_VALUE && now - this.lastSample < INTERVAL) return;
        this.lastSample = now;

        Vec3 position = leader.position();
        Vec3 last = this.points.peekLast();
        if (last != null && last.distanceTo(position) <= MIN_STEP) return;
        this.points.addLast(position);
        if (this.points.size() > MAX_POINTS) this.points.removeFirst();
    }

    public List<Vec3> newestFirst() {
        List<Vec3> result = new ArrayList<>(this.points.size());
        Iterator<Vec3> iterator = this.points.descendingIterator();
        while (iterator.hasNext()) {
            result.add(iterator.next());
        }
        return result;
    }
}
