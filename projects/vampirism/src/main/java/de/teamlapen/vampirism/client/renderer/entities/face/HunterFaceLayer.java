package de.teamlapen.vampirism.client.renderer.entities.face;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import de.teamlapen.vampirism.client.core.ModRenderPipelines;
import de.teamlapen.vampirism.client.models.entities.ClothedModel;
import de.teamlapen.vampirism.client.renderer.entities.HunterRenderer;
import de.teamlapen.vampirism.client.renderer.entities.face.HunterFaceDefinition.Pixel;
import de.teamlapen.vampirism.client.renderer.entities.face.HunterFaceDefinition.PixelRect;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;

public class HunterFaceLayer extends RenderLayer<HunterRenderer.HunterRenderState, ClothedModel<HunterRenderer.HunterRenderState>> {

    private static final int AFTER_MODEL = 1;
    private static final float PIXEL = 1.0F / 16.0F;
    private static final float FACE_LEFT = -4.0F;
    private static final float FACE_TOP = -8.0F;
    private static final float FACE_FRONT = -4.0F;

    public HunterFaceLayer(RenderLayerParent<HunterRenderer.HunterRenderState, ClothedModel<HunterRenderer.HunterRenderState>> renderer) {
        super(renderer);
    }

    @Override
    public void submit(PoseStack poseStack, SubmitNodeCollector nodeCollector, int packedLight, HunterRenderer.HunterRenderState state, float yRot, float xRot) {
        HunterFace face = state.face;
        if (face == null || state.isInvisible) return;
        ModelPart head = getParentModel().getHead();
        if (!head.visible) return;

        int overlay = LivingEntityRenderer.getOverlayCoords(state, 0.0F);
        float[] pupilX = state.faceState.pupilX.clone();
        float[] pupilY = state.faceState.pupilY.clone();
        float[] upperLid = state.faceState.upperLid.clone();
        float[] lowerLid = state.faceState.lowerLid.clone();
        float pupilScale = state.faceState.pupilScale;

        poseStack.pushPose();
        getParentModel().root().translateAndRotate(poseStack);
        head.translateAndRotate(poseStack);
        nodeCollector.order(AFTER_MODEL).submitCustomGeometry(poseStack, ModRenderPipelines.hunterEyes(face.texture()), (pose, buffer) -> {
            Quads quads = new Quads(face, pose, buffer, packedLight, overlay, pupilScale);
            for (int side = HunterFace.RIGHT; side <= HunterFace.LEFT; side++) {
                HunterFace.Eye eye = face.eye(side);
                if (eye != null) quads.eye(eye, pupilX[side], pupilY[side], upperLid[side], lowerLid[side]);
            }
        });
        poseStack.popPose();
    }

    private record Quads(HunterFace face, PoseStack.Pose pose, VertexConsumer buffer, int light, int overlay, float pupilScale) {

        void eye(HunterFace.Eye eye, float pupilX, float pupilY, float upperLid, float lowerLid) {
            PixelRect rect = eye.rect();
            Pixel anchor = eye.anchor();
            float left = rect.x();
            float top = rect.y();
            float right = left + rect.width();
            float bottom = top + rect.height();
            int height = rect.height();

            sprite(eye, left, top, right, bottom, anchor.x(), anchor.y() + height, anchor.x() + rect.width(), anchor.y() + 2 * height, left, top, right, bottom);
            pupil(eye, pupilX, pupilY);
            if (upperLid > 0.0F) {
                sprite(eye, left, top, right, top + upperLid, anchor.x(), anchor.y() + height - upperLid, anchor.x() + rect.width(), anchor.y() + height, left, top, right, bottom);
            }
            if (lowerLid > 0.0F) {
                sprite(eye, left, bottom - lowerLid, right, bottom, anchor.x(), anchor.y() + 2 * height, anchor.x() + rect.width(), anchor.y() + 2 * height + lowerLid, left, top, right, bottom);
            }
        }

        private void pupil(HunterFace.Eye eye, float centerX, float centerY) {
            PixelRect rect = eye.rect();
            Pixel uv = eye.pupilUv();
            Pixel size = eye.pupilSize();
            float scale = eye.pupilScale() * this.pupilScale;
            float halfWidth = size.x() * scale * 0.5F;
            float halfHeight = size.y() * scale * 0.5F;
            float x0 = centerX - halfWidth;
            float y0 = centerY - halfHeight;
            float x1 = centerX + halfWidth;
            float y1 = centerY + halfHeight;
            for (int row = 0; row < rect.height(); row++) {
                int column = 0;
                while (column < rect.width()) {
                    if (!eye.isWhite(column, row)) {
                        column++;
                        continue;
                    }
                    int start = column;
                    while (column < rect.width() && eye.isWhite(column, row)) {
                        column++;
                    }
                    sprite(eye, x0, y0, x1, y1, uv.x(), uv.y(), uv.x() + size.x(), uv.y() + size.y(),
                            rect.x() + start, rect.y() + row, rect.x() + column, rect.y() + row + 1);
                }
            }
        }

        private void sprite(HunterFace.Eye eye, float x0, float y0, float x1, float y1, float u0, float v0, float u1, float v1, float clipLeft, float clipTop, float clipRight, float clipBottom) {
            float clipX0 = Math.max(x0, clipLeft);
            float clipY0 = Math.max(y0, clipTop);
            float clipX1 = Math.min(x1, clipRight);
            float clipY1 = Math.min(y1, clipBottom);
            if (clipX0 >= clipX1 || clipY0 >= clipY1) return;

            float uAtLeft = eye.flipped() ? u1 : u0;
            float uAtRight = eye.flipped() ? u0 : u1;
            float uClip0 = lerp(clipX0, x0, x1, uAtLeft, uAtRight) / this.face.textureWidth();
            float uClip1 = lerp(clipX1, x0, x1, uAtLeft, uAtRight) / this.face.textureWidth();
            float vClip0 = lerp(clipY0, y0, y1, v0, v1) / this.face.textureHeight();
            float vClip1 = lerp(clipY1, y0, y1, v0, v1) / this.face.textureHeight();

            float left = (FACE_LEFT + clipX0) * PIXEL;
            float right = (FACE_LEFT + clipX1) * PIXEL;
            float top = (FACE_TOP + clipY0) * PIXEL;
            float bottom = (FACE_TOP + clipY1) * PIXEL;
            float z = FACE_FRONT * PIXEL;
            vertex(right, top, z, uClip1, vClip0);
            vertex(left, top, z, uClip0, vClip0);
            vertex(left, bottom, z, uClip0, vClip1);
            vertex(right, bottom, z, uClip1, vClip1);
        }

        private void vertex(float x, float y, float z, float u, float v) {
            this.buffer.addVertex(this.pose, x, y, z).setColor(-1).setUv(u, v).setOverlay(this.overlay).setLight(this.light).setNormal(this.pose, 0.0F, 0.0F, -1.0F);
        }

        private static float lerp(float value, float from, float to, float start, float end) {
            return start + (end - start) * (value - from) / (to - from);
        }
    }
}
