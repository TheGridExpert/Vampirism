package de.teamlapen.vampirism.common.world.entity.hunter.squad.retreat;

import net.minecraft.util.Mth;

public class Morale {

    private static final double MIN = 0.6D;
    private static final double MAX = 1.2D;
    private static final double NEUTRAL = 1.0D;
    private static final double MEMBER_LOSS = 0.2D;
    private static final double LEADER_LOSS = 0.3D;
    private static final double WOUNDED = 0.1D;
    private static final double KILL = 0.1D;
    private static final double RECOVERY = 0.05D;
    private static final long RECOVERY_INTERVAL = 100L;

    private double value = NEUTRAL;
    private long lastRecovery = Long.MIN_VALUE;

    public void tick(long now) {
        if (this.lastRecovery == Long.MIN_VALUE) this.lastRecovery = now;
        long steps = (now - this.lastRecovery) / RECOVERY_INTERVAL;
        if (steps <= 0) return;
        this.lastRecovery += steps * RECOVERY_INTERVAL;
        double recovery = steps * RECOVERY;
        this.value = this.value > NEUTRAL ? Math.max(NEUTRAL, this.value - recovery) : Math.min(NEUTRAL, this.value + recovery);
    }

    public void onMemberLost(boolean leader) {
        shift(-(leader ? LEADER_LOSS : MEMBER_LOSS));
    }

    public void onWounded() {
        shift(-WOUNDED);
    }

    public void onThreatsKilled(int count) {
        shift(KILL * count);
    }

    private void shift(double delta) {
        this.value = Mth.clamp(this.value + delta, MIN, MAX);
    }

    public double value() {
        return this.value;
    }
}
