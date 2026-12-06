package de.teamlapen.vampirism.common.world.entity.hunter.squad.retreat;

import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.*;

public class ThreatTracker {

    private static final double SPEED_SMOOTHING = 0.5D;
    private static final int MIN_OBSERVATIONS = 3;
    private static final double CHASE_FACTOR = 1.2D;
    private static final double GROUND_SPEED_FACTOR = 2.16D;
    public static final double CLOSING_RATE = 0.05D;
    private static final double SIGHT_RANGE = 48.0D;
    private static final long FORGET_TICKS = 1200L;

    private final Map<LivingEntity, Track> tracks = new HashMap<>();

    public Track observe(LivingEntity threat, List<Hunter> members, long now) {
        Track track = this.tracks.computeIfAbsent(threat, entity -> new Track(ThreatProfile.of(entity), entity.position(), now));
        track.update(threat, members, now);
        return track;
    }

    public @Nullable Track get(LivingEntity threat) {
        return this.tracks.get(threat);
    }

    public ThreatProfile profile(LivingEntity threat) {
        Track track = this.tracks.get(threat);
        return track != null ? track.profile : ThreatProfile.of(threat);
    }

    public double chaseSpeed(LivingEntity threat) {
        Track track = this.tracks.get(threat);
        if (track != null && track.observations >= MIN_OBSERVATIONS) return track.speed;
        double attribute = threat.getAttributes().hasAttribute(Attributes.MOVEMENT_SPEED) ? threat.getAttributeValue(Attributes.MOVEMENT_SPEED) : 0.0D;
        double chase = CHASE_FACTOR * attribute;
        return GROUND_SPEED_FACTOR * chase * chase;
    }

    public int countKilled(long now) {
        int killed = 0;
        Iterator<Map.Entry<LivingEntity, Track>> iterator = this.tracks.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<LivingEntity, Track> entry = iterator.next();
            LivingEntity threat = entry.getKey();
            if (threat.isDeadOrDying()) {
                if (entry.getValue().engaged) killed++;
                iterator.remove();
            } else if (threat.isRemoved() || now - entry.getValue().lastUpdate > FORGET_TICKS) {
                iterator.remove();
            }
        }
        return killed;
    }

    public void absorb(ThreatTracker other) {
        other.tracks.forEach(this.tracks::putIfAbsent);
    }

    public static class Track {

        private final ThreatProfile profile;
        private Vec3 lastPosition;
        private long lastUpdate;
        private double lastDistance = Double.MAX_VALUE;
        private double speed;
        private int observations;
        private long lastSeen;
        private Vec3 lastKnown;
        private long lastClosing = Long.MIN_VALUE;
        private double closingRate;
        private double nearestDistance = Double.MAX_VALUE;
        private boolean targetsMember;
        private boolean engaged;

        private Track(ThreatProfile profile, Vec3 position, long now) {
            this.profile = profile;
            this.lastPosition = position;
            this.lastKnown = position;
            this.lastUpdate = now;
            this.lastSeen = now;
        }

        private void update(LivingEntity threat, List<Hunter> members, long now) {
            double distance = Double.MAX_VALUE;
            boolean seen = false;
            for (Hunter member : members) {
                double d = member.distanceTo(threat);
                distance = Math.min(distance, d);
                if (!seen && d <= SIGHT_RANGE && member.getSensing().hasLineOfSight(threat)) seen = true;
            }
            Vec3 position = threat.position();
            if (seen) {
                this.lastSeen = now;
                this.lastKnown = position;
            }

            long elapsed = now - this.lastUpdate;
            if (elapsed > 0 && this.lastDistance < Double.MAX_VALUE) {
                this.closingRate = (this.lastDistance - distance) / elapsed;
                if (this.closingRate > CLOSING_RATE) this.lastClosing = now;
                if (this.closingRate > 0.0D) {
                    double moved = position.subtract(this.lastPosition).horizontalDistance() / elapsed;
                    this.speed = this.observations == 0 ? moved : Mth.lerp(SPEED_SMOOTHING, this.speed, moved);
                    this.observations++;
                }
            }
            this.lastPosition = position;
            this.lastUpdate = now;
            this.lastDistance = distance;
            this.nearestDistance = distance;
            this.targetsMember = threat instanceof Mob mob && mob.getTarget() instanceof Hunter victim && members.contains(victim);
            if (this.targetsMember || distance < this.profile.dangerRadius()) this.engaged = true;
        }

        public ThreatProfile profile() {
            return this.profile;
        }

        public boolean isPursuing() {
            return this.targetsMember || (this.nearestDistance < this.profile.dangerRadius() && this.closingRate > CLOSING_RATE);
        }

        public double nearestDistance() {
            return this.nearestDistance;
        }

        public long lastSeen() {
            return this.lastSeen;
        }

        public Vec3 lastKnown() {
            return this.lastKnown;
        }

        public long lastClosing() {
            return this.lastClosing;
        }
    }
}
