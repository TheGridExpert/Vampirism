package de.teamlapen.vampirism.client.renderer.entities;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import de.teamlapen.vampirism.client.VampirismModClient;
import de.teamlapen.vampirism.client.core.ModClientEnums;
import de.teamlapen.vampirism.client.models.entities.ClothedModel;
import de.teamlapen.vampirism.client.models.entities.HunterModel;
import de.teamlapen.vampirism.client.renderer.entities.face.HunterFace;
import de.teamlapen.vampirism.client.renderer.entities.face.HunterFaceAnimator;
import de.teamlapen.vampirism.client.renderer.entities.face.HunterFaceLayer;
import de.teamlapen.vampirism.client.renderer.entities.face.HunterFaceState;
import de.teamlapen.vampirism.client.renderer.entities.layers.HunterItemInHandLayer;
import de.teamlapen.vampirism.client.renderer.entities.state.AvatarLikeRenderState;
import de.teamlapen.vampirism.common.core.ModAttachments;
import de.teamlapen.vampirism.common.world.entity.hunter.AdvancedHunter;
import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import de.teamlapen.vampirism.common.world.entity.hunter.HunterCrossbowPose;
import de.teamlapen.vampirism.common.world.entity.hunter.expression.ExpressionPose;
import de.teamlapen.vampirism.common.world.entity.hunter.gaze.HunterEyes;
import de.teamlapen.vampirism.common.world.entity.hunter.lantern.HunterLantern;
import de.teamlapen.vampirism.common.world.items.CrucifixItem;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.ArmorModelSet;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.ClientAsset;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.ItemAbilities;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;

public class HunterRenderer extends DualBipedRenderer<Hunter, HunterRenderer.HunterRenderState, ClothedModel<HunterRenderer.HunterRenderState>> {

    private static final float TITLE_SCALE = 0.9F;
    private static final int TITLE_OFFSET = -11;
    private static final int TITLE_COLOR = 0xD4D4D4;
    private static final Vec3 TITLE_ATTACHMENT = new Vec3(0.0D, -0.5D, 0.0D);
    private static final float SWIM_TILT = -90.0F;
    private static final float SWIM_OFFSET_Y = -1.0F;
    private static final float SWIM_OFFSET_Z = 0.3F;
    private static final double CROUCH_OFFSET_Y = -2.0D / 16.0D;

    private final Map<Identifier, PlayerSkin> skins = new HashMap<>();
    private final Map<String, PlayerSkin> supporterSkins = VampirismModClient.services().playerSkinHelper().getSkins();

    public HunterRenderer(EntityRendererProvider.Context context) {
        super(context, new HunterModel(context.bakeLayer(ModelLayers.PLAYER), false), new HunterModel(context.bakeLayer(ModelLayers.PLAYER_SLIM), true), 0.5F);
        this.addLayer(new ArmorLayer<HumanoidModel<HunterRenderState>>(this,
                ArmorModelSet.bake(ModelLayers.PLAYER_SLIM_ARMOR, context.getModelSet(), x -> new HunterModel(x, true)),
                ArmorModelSet.bake(ModelLayers.PLAYER_ARMOR, context.getModelSet(), x -> new HunterModel(x, false)),
                context.getEquipmentRenderer()));
        this.layers.removeIf(layer -> layer instanceof ItemInHandLayer);
        this.addLayer(new HunterItemInHandLayer(this));
        this.addLayer(new HunterFaceLayer(this));
    }

    @Override
    public HunterRenderState createRenderState() {
        return new HunterRenderState();
    }

    @Override
    protected @Nullable Component getNameTag(Hunter hunter) {
        if (hunter instanceof AdvancedHunter advanced && !advanced.hasCustomName()) return advanced.getPersonalName();
        return super.getNameTag(hunter);
    }

    @Override
    public void extractRenderState(Hunter hunter, HunterRenderState state, float partialTick) {
        super.extractRenderState(hunter, state, partialTick);
        state.walkAnimationPos = hunter.getWalkPhase(partialTick);
        state.headEquipment = hunter.getVisibleHeadwear();
        state.skin = findSkin(hunter);
        extractBanner(hunter, state);
        extractHeldOnHead(hunter, state);
        Component title = hunter instanceof AdvancedHunter advanced && !advanced.hasCustomName() ? advanced.getTitle() : null;
        state.title = title == null ? null : title.copy().withColor(TITLE_COLOR);
        state.swimPitch = hunter.getSwimPitch(partialTick);
        HunterEyes.State eyes = hunter.getEyes().state(partialTick);
        state.eyeX = eyes.x();
        state.eyeY = eyes.y();
        state.eyesClosed = eyes.closed();
        state.face = findFace(state.skin);
        ExpressionPose expression = hunter.getExpressions().pose(partialTick);
        state.yRot += expression.headYaw;
        state.xRot += expression.headPitch;
        state.headRoll = expression.headRoll;
        if (state.face != null) HunterFaceAnimator.update(hunter, state.face, eyes, expression, state.faceState);
        HunterCrossbowPose crossbow = hunter.getCrossbowPose();
        crossbow.weights(partialTick, state.crossbowWeights);
        state.crossbowRecoil = crossbow.recoil(partialTick);
        state.crossbowCharge = crossbow.charge(partialTick);
        state.crossbowAimPitch = crossbow.aimPitch(partialTick);
        state.crucifixRaise = hunter.getCrucifix().raise(partialTick);
        state.crucifixArm = hunter.getMainArm().getOpposite();
        state.lanternHeld = HunterLantern.isLantern(hunter.getOffhandItem());
    }

    @Override
    public void submit(HunterRenderState state, PoseStack poseStack, SubmitNodeCollector submitNodeCollector, CameraRenderState camera) {
        if (state.isInvisibleToPlayer) return;
        super.submit(state, poseStack, submitNodeCollector, camera);
    }

    @Override
    public Vec3 getRenderOffset(HunterRenderState state) {
        Vec3 offset = super.getRenderOffset(state);
        return state.isCrouching ? offset.add(0.0D, state.scale * CROUCH_OFFSET_Y, 0.0D) : offset;
    }

    @Override
    protected void setupRotations(HunterRenderState state, PoseStack poseStack, float bodyRot, float scale) {
        super.setupRotations(state, poseStack, bodyRot, scale);
        if (state.swimAmount <= 0.0F) return;

        poseStack.mulPose(Axis.XP.rotationDegrees(Mth.lerp(state.swimAmount, 0.0F, SWIM_TILT - state.swimPitch)));
        if (state.isVisuallySwimming) {
            poseStack.translate(0.0F, SWIM_OFFSET_Y, SWIM_OFFSET_Z);
        }
    }

    @Override
    protected HumanoidModel.ArmPose getArmPose(Hunter hunter, HumanoidArm arm) {
        InteractionHand hand = arm == hunter.getMainArm() ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
        if (hunter.isUsingItem() && hunter.getUsedItemHand() == hand && hunter.getItemInHand(hand).canPerformAction(ItemAbilities.SPYGLASS_SCOPE)) {
            return HumanoidModel.ArmPose.SPYGLASS;
        }
        if (hunter.getItemInHand(hand).getItem() instanceof CrossbowItem) return ModClientEnums.HUNTER_CROSSBOW.getValue();
        if (hand == InteractionHand.OFF_HAND && hunter.getItemInHand(hand).getItem() instanceof CrucifixItem) return ModClientEnums.HUNTER_CRUCIFIX.getValue();
        return super.getArmPose(hunter, arm);
    }

    private void extractHeldOnHead(Hunter hunter, HunterRenderState state) {
        state.heldOnHead.clear();
        if (!state.isUsingItem) return;

        ItemStack useItem = hunter.getItemInHand(state.useItemHand);
        if (useItem.canPerformAction(ItemAbilities.SPYGLASS_SCOPE)) {
            this.itemModelResolver.updateForLiving(state.heldOnHead, useItem, ItemDisplayContext.HEAD, hunter);
        }
    }

    private void extractBanner(Hunter hunter, HunterRenderState state) {
        ItemStack banner = hunter.getBanner();
        if (banner.isEmpty()) return;
        state.wornHeadType = null;
        this.itemModelResolver.updateForLiving(state.headItem, banner, ItemDisplayContext.HEAD, hunter);
    }

    private static @Nullable HunterFace findFace(PlayerSkin skin) {
        return VampirismModClient.services().hunterFaces().get(skin.body().texturePath());
    }

    private PlayerSkin findSkin(Hunter hunter) {
        if (hunter instanceof AdvancedHunter) {
            PlayerSkin supporterSkin = this.supporterSkins.get(hunter.getData(ModAttachments.SUPPORTER).player());
            if (supporterSkin != null) return supporterSkin;
        }
        return this.skins.computeIfAbsent(hunter.getVariant().value().texture(), HunterRenderer::createSkin);
    }

    @Override
    protected void submitNameDisplay(HunterRenderState state, PoseStack poseStack, SubmitNodeCollector submitNodeCollector, CameraRenderState camera) {
        super.submitNameDisplay(state, poseStack, submitNodeCollector, camera);
        if (state.title == null || state.nameTag == null || state.nameTagAttachment == null) return;

        poseStack.pushPose();
        poseStack.translate(state.nameTagAttachment.x, state.nameTagAttachment.y + 0.5D, state.nameTagAttachment.z);
        poseStack.scale(TITLE_SCALE, TITLE_SCALE, TITLE_SCALE);
        submitNodeCollector.submitNameTag(poseStack, TITLE_ATTACHMENT, TITLE_OFFSET, state.title, !state.isDiscrete, state.lightCoords, state.distanceToCameraSq, camera);
        poseStack.popPose();
    }

    private static PlayerSkin createSkin(Identifier texture) {
        PlayerModelType model = texture.getPath().endsWith("_slim.png") ? PlayerModelType.SLIM : PlayerModelType.WIDE;
        return new PlayerSkin(new ClientAsset.ResourceTexture(texture, texture), null, null, model, false);
    }

    public static class HunterRenderState extends AvatarLikeRenderState {
        public @Nullable Component title;
        public float swimPitch;
        public float eyeX;
        public float eyeY;
        public boolean eyesClosed;
        public final float[] crossbowWeights = new float[HunterCrossbowPose.Stance.values().length];
        public float crossbowRecoil;
        public float crossbowCharge;
        public float crossbowAimPitch;
        public float headRoll;
        public float crucifixRaise;
        public HumanoidArm crucifixArm = HumanoidArm.LEFT;
        public boolean lanternHeld;
        public @Nullable HunterFace face;
        public final HunterFaceState faceState = new HunterFaceState();
        public final ItemStackRenderState heldOnHead = new ItemStackRenderState();
    }
}
