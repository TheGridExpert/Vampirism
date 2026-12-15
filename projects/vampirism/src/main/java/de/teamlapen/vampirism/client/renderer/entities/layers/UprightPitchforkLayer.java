package de.teamlapen.vampirism.client.renderer.entities.layers;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import de.teamlapen.vampirism.client.core.ModEntityRenderStates;
import net.minecraft.client.model.npc.VillagerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.VillagerRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;

public class UprightPitchforkLayer extends RenderLayer<VillagerRenderState, VillagerModel> {

    private static final float ARMS_TILT = 0.75F;
    private static final float GRIP_X = -0.25F / 16.0F;
    private static final float GRIP_Y = 3.0F / 16.0F;
    private static final float GRIP_Z = -4.25F / 16.0F;
    private static final float GRIP_TO_BOTTOM = 10.0F / 16.0F;
    private static final float ATTACK_TILT = 0.9F;

    public UprightPitchforkLayer(RenderLayerParent<VillagerRenderState, VillagerModel> renderer) {
        super(renderer);
    }

    @Override
    public void submit(PoseStack poseStack, SubmitNodeCollector submitNodeCollector, int lightCoords, VillagerRenderState state, float yRot, float xRot) {
        ItemStackRenderState pitchfork = state.getRenderData(ModEntityRenderStates.PITCHFORK);
        if (pitchfork == null || pitchfork.isEmpty()) return;
        poseStack.pushPose();
        getParentModel().translateToArms(state, poseStack);
        poseStack.mulPose(Axis.XP.rotation(ARMS_TILT));
        poseStack.translate(GRIP_X, GRIP_Y, GRIP_Z);
        float attackTime = state.getRenderDataOrDefault(ModEntityRenderStates.ATTACK_TIME, 0.0F);
        if (attackTime > 0.0F) poseStack.mulPose(Axis.XP.rotation(Mth.sin(attackTime * Mth.PI) * ATTACK_TILT));
        poseStack.translate(0.0F, GRIP_TO_BOTTOM, 0.0F);
        poseStack.mulPose(Axis.ZP.rotation(Mth.PI));
        poseStack.translate(0.0F, 0.5F, 0.0F);
        pitchfork.submit(poseStack, submitNodeCollector, lightCoords, OverlayTexture.NO_OVERLAY, state.outlineColor);
        poseStack.popPose();
    }
}
