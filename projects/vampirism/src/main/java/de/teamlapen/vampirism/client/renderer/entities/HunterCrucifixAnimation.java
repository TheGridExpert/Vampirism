package de.teamlapen.vampirism.client.renderer.entities;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.neoforged.neoforge.client.IArmPoseTransformer;

public final class HunterCrucifixAnimation {

    private static final float HALF_PI = (float) (Math.PI / 2);
    private static final float CARRY_X = (float) (Math.PI / 10);
    private static final float RAISE_LIFT = 0.25F;
    private static final float HEAD_PITCH_SHARE = 0.5F;
    private static final float HEAD_YAW_SHARE = 0.6F;
    private static final float MAX_HEAD_PITCH = 0.6F;
    private static final float MAX_HEAD_YAW = 0.6F;
    private static final float INWARD_YAW = 0.15F;
    private static final float WALK_SWAY = 0.1F;

    public static final IArmPoseTransformer TRANSFORMER = HunterCrucifixAnimation::apply;

    private HunterCrucifixAnimation() {
    }

    private static void apply(HumanoidModel<?> model, HumanoidRenderState state, HumanoidArm arm) {
        ModelPart holding = arm == HumanoidArm.RIGHT ? model.rightArm : model.leftArm;
        float raise = state instanceof HunterRenderer.HunterRenderState hunter ? hunter.crucifixRaise : 1.0F;
        float walk = holding.xRot;
        holding.xRot = walk * 0.5F - CARRY_X;
        holding.yRot = 0.0F;
        poseRaised(holding, model.head, arm, walk, raise);
    }

    public static void poseRaised(ModelPart holding, ModelPart head, HumanoidArm arm, float walk, float raise) {
        if (raise <= 0.0F) return;
        float side = arm == HumanoidArm.RIGHT ? 1.0F : -1.0F;
        float x = -HALF_PI - RAISE_LIFT + Mth.clamp(head.xRot, -MAX_HEAD_PITCH, MAX_HEAD_PITCH) * HEAD_PITCH_SHARE + walk * WALK_SWAY;
        float y = -INWARD_YAW * side + Mth.clamp(head.yRot, -MAX_HEAD_YAW, MAX_HEAD_YAW) * HEAD_YAW_SHARE;
        holding.xRot = Mth.lerp(raise, holding.xRot, x);
        holding.yRot = Mth.lerp(raise, holding.yRot, y);
        holding.zRot = Mth.lerp(raise, holding.zRot, 0.0F);
    }
}
