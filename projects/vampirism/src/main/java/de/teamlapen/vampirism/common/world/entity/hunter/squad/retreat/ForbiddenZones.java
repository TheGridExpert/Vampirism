package de.teamlapen.vampirism.common.world.entity.hunter.squad.retreat;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

public class ForbiddenZones {

    private static final long DURATION = 2400L;
    private static final int MAX_ZONES = 4;

    private final List<Zone> zones = new ArrayList<>();

    public void mark(LivingEntity source, double radius, long now) {
        this.zones.removeIf(zone -> zone.source().equals(source.getUUID()));
        this.zones.add(new Zone(source.getUUID(), source.position(), radius, now + DURATION));
        while (this.zones.size() > MAX_ZONES) {
            this.zones.remove(this.zones.stream().min(Comparator.comparingLong(Zone::until)).orElseThrow());
        }
    }

    public boolean isMarked(LivingEntity source) {
        return this.zones.stream().anyMatch(zone -> zone.source().equals(source.getUUID()));
    }

    public List<Zone> active(long now) {
        this.zones.removeIf(zone -> zone.until() <= now);
        return this.zones;
    }

    public boolean contains(Vec3 pos, long now) {
        return covering(pos, now) != null;
    }

    public boolean contains(BlockPos pos, long now) {
        return contains(Vec3.atBottomCenterOf(pos), now);
    }

    public @Nullable Zone covering(Vec3 pos, long now) {
        for (Zone zone : active(now)) {
            if (zone.contains(pos)) return zone;
        }
        return null;
    }

    public void absorb(ForbiddenZones other, long now) {
        for (Zone zone : other.active(now)) {
            if (this.zones.stream().noneMatch(own -> own.source().equals(zone.source()))) this.zones.add(zone);
        }
        while (this.zones.size() > MAX_ZONES) {
            this.zones.remove(this.zones.stream().min(Comparator.comparingLong(Zone::until)).orElseThrow());
        }
    }

    public record Zone(UUID source, Vec3 center, double radius, long until) {

        public boolean contains(Vec3 pos) {
            double dx = pos.x - this.center.x;
            double dz = pos.z - this.center.z;
            return dx * dx + dz * dz <= this.radius * this.radius;
        }
    }
}
