package de.teamlapen.vampirism.common.world.entity.hunter;

import de.teamlapen.vampirism.common.world.entity.hunter.gaze.HunterGaze;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;

public class HunterCrossbowPose {

    public enum Stance {
        CARRY(0.1F), LOW(0.15F), AIM(0.2F), CHARGE(0.25F);

        private final float rate;

        Stance(float rate) {
            this.rate = rate;
        }
    }

    private static final int RECOIL_TICKS = 6;
    private static final float RECOIL = 0.35F;
    private static final int NO_SHOT = Integer.MAX_VALUE;
    private static final float AIM_STIFFNESS = 0.12F;
    private static final float AIM_DAMPING = 0.69F;
    private static final int STANCE_HOLD = 8;

    private final Hunter hunter;
    private final float[] weights = new float[Stance.values().length];
    private final float[] previousWeights = new float[Stance.values().length];
    private boolean initialized;
    private byte seenShots;
    private int sinceShot = NO_SHOT;
    private float charge;
    private float previousCharge;
    private float aimPitch;
    private float previousAimPitch;
    private float aimVelocity;
    private Stance stance = Stance.CARRY;
    private int pendingTicks;

    public HunterCrossbowPose(Hunter hunter) {
        this.hunter = hunter;
        this.weights[Stance.CARRY.ordinal()] = 1.0F;
        this.previousWeights[Stance.CARRY.ordinal()] = 1.0F;
    }

    public void tick() {
        System.arraycopy(this.weights, 0, this.previousWeights, 0, this.weights.length);
        this.previousCharge = this.charge;
        this.previousAimPitch = this.aimPitch;
        float pitch = this.hunter.getXRot() * Mth.DEG_TO_RAD;
        byte shots = this.hunter.getEntityData().get(Hunter.DATA_CROSSBOW_SHOTS);
        if (!this.initialized) {
            this.seenShots = shots;
            this.aimPitch = pitch;
            this.previousAimPitch = pitch;
            this.initialized = true;
        }
        this.aimVelocity += (pitch - this.aimPitch) * AIM_STIFFNESS - this.aimVelocity * AIM_DAMPING;
        this.aimPitch += this.aimVelocity;
        if (shots != this.seenShots) {
            this.seenShots = shots;
            this.sinceShot = 0;
        } else if (this.sinceShot < NO_SHOT) {
            this.sinceShot++;
        }

        boolean charging = this.hunter.isUsingItem() && this.hunter.getUseItem().getItem() instanceof CrossbowItem;
        if (charging) {
            ItemStack used = this.hunter.getUseItem();
            this.charge = Mth.clamp(this.hunter.getTicksUsingItem() / (float) CrossbowItem.getChargeDuration(used, this.hunter), 0.0F, 1.0F);
            if (this.charge < this.previousCharge) this.previousCharge = this.charge;
        }

        Stance target = settle(target(charging));
        for (Stance stance : Stance.values()) {
            int i = stance.ordinal();
            this.weights[i] = Mth.approach(this.weights[i], stance == target ? 1.0F : 0.0F, target.rate);
        }
    }

    private Stance settle(Stance wanted) {
        boolean aimSwap = (wanted == Stance.AIM && this.stance == Stance.LOW || wanted == Stance.LOW && this.stance == Stance.AIM) && this.sinceShot >= RECOIL_TICKS;
        if (wanted == this.stance || !aimSwap) {
            this.stance = wanted;
            this.pendingTicks = 0;
            return wanted;
        }
        this.pendingTicks++;
        if (this.pendingTicks >= STANCE_HOLD) {
            this.stance = wanted;
            this.pendingTicks = 0;
        }
        return this.stance;
    }

    private Stance target(boolean charging) {
        if (this.sinceShot < RECOIL_TICKS) return Stance.AIM;
        if (charging) return Stance.CHARGE;
        ItemStack crossbow = this.hunter.getItemInHand(ProjectileUtil.getWeaponHoldingHand(this.hunter, item -> item instanceof CrossbowItem));
        if (!CrossbowItem.isCharged(crossbow)) return Stance.CARRY;
        return (this.hunter.getEntityData().get(Hunter.DATA_GAZE_FLAGS) & HunterGaze.FLAG_CAPTURED) != 0 ? Stance.AIM : Stance.LOW;
    }

    public void weights(float partialTick, float[] out) {
        float total = 0.0F;
        for (int i = 0; i < this.weights.length; i++) {
            out[i] = Mth.lerp(partialTick, this.previousWeights[i], this.weights[i]);
            total += out[i];
        }
        if (total <= 0.0F) return;
        for (int i = 0; i < out.length; i++) out[i] /= total;
    }

    public float recoil(float partialTick) {
        if (this.sinceShot == NO_SHOT) return 0.0F;
        float age = this.sinceShot + partialTick;
        if (age >= RECOIL_TICKS) return 0.0F;
        float left = 1.0F - age / RECOIL_TICKS;
        return RECOIL * left * left;
    }

    public float aimPitch(float partialTick) {
        return Mth.lerp(partialTick, this.previousAimPitch, this.aimPitch);
    }

    public float charge(float partialTick) {
        return Mth.lerp(partialTick, this.previousCharge, this.charge);
    }

    public boolean isAiming() {
        return this.stance == Stance.AIM;
    }
}
