package de.teamlapen.vampirism.common.world.entity.hunter.hearing;

import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class HeardSounds {

    public static final int FORGET_TICKS = 200;
    private static final int MERGE_TICKS = 40;
    private static final double MERGE_DISTANCE = 3.0D;
    private static final int MAX_SOURCES = 32;
    private static final int CHECKED_TICKS = 600;
    private static final double CHECKED_RADIUS_SQR = 5.0D * 5.0D;

    private final List<HeardSource> sources = new ArrayList<>();
    private final List<CheckedPlace> checked = new ArrayList<>();

    public void tick(long now) {
        this.sources.removeIf(source -> now - source.lastTime() > FORGET_TICKS);
        this.checked.removeIf(place -> place.until() <= now);
    }

    public HeardSource record(Hunter hearer, HeardMark mark, long now) {
        HeardSource source = match(mark.estimate(), mark.emitter(), now);
        if (source == null) {
            if (this.sources.size() >= MAX_SOURCES) this.sources.removeFirst();
            source = new HeardSource(mark, now);
            this.sources.add(source);
        } else {
            source.merge(mark, now);
        }
        source.heardBy(hearer, mark, now);
        return source;
    }

    public int knownWalls(Hunter hearer, Vec3 origin, @Nullable Entity emitter, long now) {
        HeardSource source = match(origin, emitter, now);
        return source != null ? source.wallsFor(hearer, origin, now) : HeardSource.NO_WALLS;
    }

    private @Nullable HeardSource match(Vec3 position, @Nullable Entity emitter, long now) {
        HeardSource best = null;
        double bestDistance = MERGE_DISTANCE;
        for (HeardSource source : this.sources) {
            if (now - source.lastTime() > FORGET_TICKS) continue;
            if (emitter != null && source.emitter() == emitter) return source;
            if (now - source.lastTime() > MERGE_TICKS) continue;
            double distance = source.position().distanceTo(position);
            if (distance < bestDistance) {
                best = source;
                bestDistance = distance;
            }
        }
        return best;
    }

    public boolean isChecked(Vec3 position, long now) {
        for (CheckedPlace place : this.checked) {
            if (place.until() > now && place.position().distanceToSqr(position) <= CHECKED_RADIUS_SQR) return true;
        }
        return false;
    }

    public void markChecked(Vec3 position, long now) {
        this.checked.add(new CheckedPlace(position, now + CHECKED_TICKS));
    }

    public boolean hasConcerns() {
        for (HeardSource source : this.sources) {
            if (source.concern() != Concern.NONE && !source.isHandled()) return true;
        }
        return false;
    }

    public void absorb(HeardSounds other) {
        for (HeardSource source : other.sources) {
            if (this.sources.size() >= MAX_SOURCES) break;
            this.sources.add(source);
        }
        this.checked.addAll(other.checked);
        other.sources.clear();
        other.checked.clear();
    }

    public List<HeardSource> sources() {
        return Collections.unmodifiableList(this.sources);
    }

    public List<CheckedPlace> checkedPlaces() {
        return Collections.unmodifiableList(this.checked);
    }

    public record CheckedPlace(Vec3 position, long until) {
    }
}
