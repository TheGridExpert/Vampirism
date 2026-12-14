package de.teamlapen.vampirism.client.models.entities;

import de.teamlapen.vampirism.client.renderer.entities.HunterRenderer;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;

public class HunterModel extends ClothedModel<HunterRenderer.HunterRenderState> {

    public HunterModel(ModelPart root, boolean slim) {
        super(root, slim);
    }

    @Override
    public void setupAnim(HunterRenderer.HunterRenderState state) {
        super.setupAnim(state);
        rollHead(this, state);
    }

    public static void rollHead(HumanoidModel<?> model, Object state) {
        if (state instanceof HunterRenderer.HunterRenderState hunter) model.head.zRot += hunter.headRoll * Mth.DEG_TO_RAD;
    }
}
