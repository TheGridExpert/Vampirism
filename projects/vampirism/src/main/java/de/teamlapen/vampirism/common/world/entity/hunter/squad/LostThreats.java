package de.teamlapen.vampirism.common.world.entity.hunter.squad;

import de.teamlapen.vampirism.common.world.entity.hunter.brain.HunterThreats;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class LostThreats {

    private static final long LOST_AFTER = 60L;
    private static final long SEARCH_WINDOW = 1200L;
    private static final long IMPORTANT_SEARCH_WINDOW = 3600L;
    private static final double SEARCH_RADIUS = 32.0D;
    private static final double IMPORTANT_SEARCH_RADIUS = 64.0D;
    private static final int MAX_SEARCHES = 2;

    private final Map<LivingEntity, Sighting> sightings = new HashMap<>();

    public void observe(List<LivingEntity> seen, long now) {
        for (LivingEntity threat : seen) {
            Sighting previous = this.sightings.get(threat);
            this.sightings.put(threat, new Sighting(threat.position(), now, false, previous != null ? previous.searches() : 0));
        }
        this.sightings.entrySet().removeIf(entry -> !entry.getKey().isAlive() || entry.getKey().isRemoved() || now - entry.getValue().seen() > window(entry.getKey()));
    }

    public @Nullable LivingEntity pick(SquadContext context, long now) {
        LivingEntity best = null;
        Sighting bestSighting = null;
        for (Map.Entry<LivingEntity, Sighting> entry : this.sightings.entrySet()) {
            LivingEntity threat = entry.getKey();
            Sighting sighting = entry.getValue();
            if (!isSearchable(context, threat, sighting, now)) continue;
            if (best == null || isBetter(threat, sighting, best, bestSighting)) {
                best = threat;
                bestSighting = sighting;
            }
        }
        return best;
    }

    private static boolean isBetter(LivingEntity threat, Sighting sighting, LivingEntity best, Sighting bestSighting) {
        boolean important = HunterThreats.isImportant(threat);
        if (important != HunterThreats.isImportant(best)) return important;
        return sighting.seen() > bestSighting.seen();
    }

    private boolean isSearchable(SquadContext context, LivingEntity threat, Sighting sighting, long now) {
        if (sighting.searched() || sighting.searches() >= MAX_SEARCHES) return false;
        if (now - sighting.seen() < LOST_AFTER || now - sighting.seen() > window(threat)) return false;
        if (!threat.isAlive() || threat.isRemoved() || threat.level() != context.level()) return false;
        if (HunterThreats.isAvoided(threat) || context.squad().unreachable().contains(threat) || context.squad().isHeldBack(threat, now)) return false;
        double radius = HunterThreats.isImportant(threat) ? IMPORTANT_SEARCH_RADIUS : SEARCH_RADIUS;
        return sighting.position().distanceToSqr(context.squadCenter()) <= radius * radius;
    }

    private static long window(LivingEntity threat) {
        return HunterThreats.isImportant(threat) ? IMPORTANT_SEARCH_WINDOW : SEARCH_WINDOW;
    }

    public @Nullable Sighting get(LivingEntity threat) {
        return this.sightings.get(threat);
    }

    public void markSearched(LivingEntity threat) {
        this.sightings.computeIfPresent(threat, (_, sighting) -> new Sighting(sighting.position(), sighting.seen(), true, sighting.searches() + 1));
    }

    public void absorb(LostThreats other) {
        other.sightings.forEach((threat, sighting) -> this.sightings.merge(threat, sighting, (own, theirs) -> own.seen() >= theirs.seen() ? own : theirs));
        other.sightings.clear();
    }

    public Map<LivingEntity, Sighting> sightings() {
        return Collections.unmodifiableMap(this.sightings);
    }

    public record Sighting(Vec3 position, long seen, boolean searched, int searches) {
    }
}
