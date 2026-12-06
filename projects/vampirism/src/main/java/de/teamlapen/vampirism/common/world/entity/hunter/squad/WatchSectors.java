package de.teamlapen.vampirism.common.world.entity.hunter.squad;

import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class WatchSectors {

    private static final int REASSIGN_INTERVAL = 40;
    private static final float FRONT_CHANGE = 45.0F;
    private static final float FRONT_ARC = 135.0F;
    private static final double MIN_DIRECTION_SQR = 1.0E-4D;

    private final HunterSquad squad;
    private final Map<Hunter, Float> assigned = new HashMap<>();
    private @Nullable Float frontYaw;
    private long nextAssign;

    public WatchSectors(HunterSquad squad) {
        this.squad = squad;
    }

    public void tick(long now) {
        List<Hunter> members = this.squad.members();
        Set<LivingEntity> threats = this.squad.getRememberedThreats(now);
        boolean active = members.size() >= 2 && (!threats.isEmpty() || this.squad.isOnGuard(now));
        if (!active) {
            this.assigned.clear();
            this.frontYaw = null;
            return;
        }

        Vec3 center = Vec3.ZERO;
        for (Hunter member : members) center = center.add(member.position());
        center = center.scale(1.0D / members.size());
        float front = yawOf(frontDirection(center, threats));
        boolean sameRoster = this.assigned.size() == members.size() && this.assigned.keySet().containsAll(members);
        boolean frontKept = this.frontYaw != null && Math.abs(Mth.wrapDegrees(front - this.frontYaw)) <= FRONT_CHANGE;
        if (sameRoster && frontKept && now < this.nextAssign) return;

        assign(members, center, front, threats);
        this.frontYaw = front;
        this.nextAssign = now + REASSIGN_INTERVAL;
    }

    private Vec3 frontDirection(Vec3 center, Set<LivingEntity> threats) {
        if (!threats.isEmpty()) {
            Vec3 sum = Vec3.ZERO;
            for (LivingEntity threat : threats) sum = sum.add(threat.position());
            Vec3 direction = sum.scale(1.0D / threats.size()).subtract(center);
            if (direction.horizontalDistanceSqr() > MIN_DIRECTION_SQR) return direction;
        }
        return this.squad.heading();
    }

    private void assign(List<Hunter> members, Vec3 center, float front, Set<LivingEntity> threats) {
        this.assigned.clear();
        Vec3 frontVector = Vec3.directionFromRotation(0.0F, front);
        Hunter rear = members.stream().max(Comparator.comparingDouble(member -> distanceFromThreats(member, threats, center, frontVector))).orElseThrow();
        this.assigned.put(rear, Mth.wrapDegrees(front + 180.0F));

        List<Hunter> others = new ArrayList<>(members);
        others.remove(rear);
        others.sort(Comparator.comparingDouble(member -> bearing(member, center, front)));
        int count = others.size();
        for (int i = 0; i < count; i++) {
            float offset = -FRONT_ARC + 2.0F * FRONT_ARC * (i + 0.5F) / count;
            this.assigned.put(others.get(i), Mth.wrapDegrees(front + offset));
        }
    }

    private static double distanceFromThreats(Hunter member, Set<LivingEntity> threats, Vec3 center, Vec3 frontVector) {
        if (threats.isEmpty()) return -member.position().subtract(center).dot(frontVector);
        double nearest = Double.MAX_VALUE;
        for (LivingEntity threat : threats) nearest = Math.min(nearest, member.distanceToSqr(threat));
        return nearest;
    }

    private static float bearing(Hunter member, Vec3 center, float front) {
        Vec3 offset = member.position().subtract(center);
        if (offset.horizontalDistanceSqr() < MIN_DIRECTION_SQR) return 0.0F;
        return Mth.wrapDegrees(yawOf(offset) - front);
    }

    private static float yawOf(Vec3 direction) {
        return (float) (Mth.atan2(direction.z, direction.x) * Mth.RAD_TO_DEG) - 90.0F;
    }

    public @Nullable Float yawFor(Hunter hunter) {
        return this.assigned.get(hunter);
    }
}
