package de.teamlapen.vampirism.client.renderer.entities;

import de.teamlapen.vampirism.common.world.entity.hunter.HunterCrossbowPose;
import net.minecraft.client.model.AnimationUtils;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.neoforged.neoforge.client.IArmPoseTransformer;

public final class HunterCrossbowAnimation {

    private static final float HALF_PI = (float) (Math.PI / 2);
    private static final float CARRY_X = (float) (Math.PI / 10);
    private static final float HOLD_YAW = 0.3F;
    private static final float SUPPORT_YAW = 0.6F;
    private static final float HOLD_LIFT = 0.1F;
    private static final float SUPPORT_X = 1.5F;
    private static final float LOW_PITCH = 0.6F;
    private static final float LOW_SWAY = 0.15F;
    private static final float CHARGE_YAW = 0.8F;
    private static final float CHARGE_X = 0.97079635F;
    private static final float PULL_START_YAW = 0.4F;
    private static final float PULL_END_YAW = 0.85F;

    public static final IArmPoseTransformer TRANSFORMER = HunterCrossbowAnimation::apply;

    private HunterCrossbowAnimation() {
    }

    private static void apply(HumanoidModel<?> model, HumanoidRenderState state, HumanoidArm arm) {
        boolean right = arm == HumanoidArm.RIGHT;
        if (!(state instanceof HunterRenderer.HunterRenderState hunter)) {
            AnimationUtils.animateCrossbowHold(model.rightArm, model.leftArm, model.head, right);
            return;
        }
        ModelPart holding = right ? model.rightArm : model.leftArm;
        ModelPart support = right ? model.leftArm : model.rightArm;
        float side = right ? 1.0F : -1.0F;
        float holdingWalk = holding.xRot;
        float supportWalk = support.xRot;
        float headX = model.head.xRot;
        float headY = model.head.yRot;
        float[] w = hunter.crossbowWeights;
        float carry = w[HunterCrossbowPose.Stance.CARRY.ordinal()];
        float low = w[HunterCrossbowPose.Stance.LOW.ordinal()];
        float aim = w[HunterCrossbowPose.Stance.AIM.ordinal()];
        float charge = w[HunterCrossbowPose.Stance.CHARGE.ordinal()];
        float recoil = hunter.crossbowRecoil;
        float pull = hunter.crossbowCharge;

        holding.xRot = carry * (holdingWalk * 0.5F - CARRY_X)
                + low * (-HALF_PI + HOLD_LIFT + LOW_PITCH + holdingWalk * LOW_SWAY)
                + aim * (-HALF_PI + HOLD_LIFT + headX - recoil)
                + charge * -CHARGE_X;
        holding.yRot = low * (-HOLD_YAW * side)
                + aim * (-HOLD_YAW * side + headY)
                + charge * (-CHARGE_YAW * side);
        support.xRot = carry * supportWalk
                + low * (-SUPPORT_X + LOW_PITCH + supportWalk * LOW_SWAY)
                + aim * (-SUPPORT_X + headX - recoil)
                + charge * Mth.lerp(pull, -CHARGE_X, -HALF_PI);
        support.yRot = low * (SUPPORT_YAW * side)
                + aim * (SUPPORT_YAW * side + headY)
                + charge * (Mth.lerp(pull, PULL_START_YAW, PULL_END_YAW) * side);
        if (hunter.crucifixRaise > 0.0F && hunter.crucifixArm != arm) {
            HunterCrucifixAnimation.poseRaised(support, model.head, hunter.crucifixArm, supportWalk, hunter.crucifixRaise);
        } else if (hunter.lanternHeld && hunter.crucifixArm != arm) {
            support.xRot = supportWalk * 0.5F - CARRY_X;
            support.yRot = 0.0F;
        }
    }
}
