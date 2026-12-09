package de.teamlapen.vampirism.common.world.entity.hunter.gaze;

import de.teamlapen.vampirism.common.core.ModMemoryTypes;
import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.HunterSquad;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.WithdrawOrder;
import net.minecraft.world.entity.LivingEntity;

import java.util.Optional;

public class Vigilance {

    private static final float FLEEING = 1.0F;
    private static final float INVINCIBLE_NEAR = 0.9F;
    private static final float HURT = 0.8F;
    private static final float FIGHTING = 0.7F;
    private static final float ON_GUARD = 0.5F;
    private static final float HEARD = 0.5F;
    private static final float RELAXED = 0.1F;
    private static final float WOUNDED_BONUS = 0.2F;
    private static final float WOUNDED_HEALTH = 0.5F;
    private static final int HURT_TICKS = 100;
    private static final float HURT_DECAY = 0.01F;
    private static final float HEARD_DECAY = 0.005F;

    private final Hunter hunter;
    private long lastHostileSound = Long.MIN_VALUE;
    private long raisedUntil = Long.MIN_VALUE;
    private float raisedTo;
    private float value = RELAXED;

    public Vigilance(Hunter hunter) {
        this.hunter = hunter;
    }

    public void onHostileSound(long now) {
        this.lastHostileSound = now;
    }

    public void raise(float value, long until) {
        this.raisedTo = value;
        this.raisedUntil = until;
    }

    public float update(long now) {
        float result = RELAXED;
        Optional<WithdrawOrder> withdraw = this.hunter.getBrain().getMemory(ModMemoryTypes.SQUAD_WITHDRAW.get());
        if (this.hunter.isEvading() || withdraw.map(WithdrawOrder::run).orElse(false)) result = FLEEING;
        HunterSquad squad = this.hunter.getSquad();
        if (squad != null) {
            for (LivingEntity threat : squad.retreat().invincibleThreats()) {
                if (threat.isAlive() && threat.distanceTo(this.hunter) < squad.retreat().safeRadius(threat)) {
                    result = Math.max(result, INVINCIBLE_NEAR);
                    break;
                }
            }
            if (squad.isOnGuard(now)) result = Math.max(result, ON_GUARD);
        }
        if (this.hunter.isFighting()) result = Math.max(result, FIGHTING);
        if (withdraw.isPresent()) result = Math.max(result, ON_GUARD);
        int hurtAge = this.hunter.tickCount - this.hunter.getLastHurtByMobTimestamp();
        if (this.hunter.getLastHurtByMobTimestamp() > 0 && hurtAge >= 0) {
            result = Math.max(result, HURT - HURT_DECAY * Math.max(0, hurtAge - HURT_TICKS));
        }
        if (this.lastHostileSound != Long.MIN_VALUE) {
            result = Math.max(result, HEARD - HEARD_DECAY * (now - this.lastHostileSound));
        }
        if (now < this.raisedUntil) result = Math.max(result, this.raisedTo);
        if (this.hunter.getHealth() < this.hunter.getMaxHealth() * WOUNDED_HEALTH) result += WOUNDED_BONUS;
        this.value = Math.min(1.0F, result);
        return this.value;
    }

    public float value() {
        return this.value;
    }
}
