package de.teamlapen.vampirism.client.models.entities;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;

public class HeadwearModel<T extends HumanoidRenderState> extends HumanoidModel<T> {

    public HeadwearModel(ModelPart root) {
        super(root);
    }

    @Override
    public void setupAnim(T state) {
        super.setupAnim(state);
        HunterModel.rollHead(this, state);
    }
}
