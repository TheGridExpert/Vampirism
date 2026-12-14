package de.teamlapen.vampirism.client.renderer.entities.face;

import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import de.teamlapen.vampirism.common.world.entity.hunter.expression.ExpressionPose;
import de.teamlapen.vampirism.common.world.entity.hunter.gaze.HunterEyes;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

import java.util.List;

public final class HunterFaceAnimator {

    private static final float PIXELS_PER_BLOCK = 16.0F;
    private static final float HEAD_CENTER = HunterFace.FACE_SIZE * 0.5F;
    private static final float MIN_FORWARD = 0.001F;
    private static final float LID_FOLLOWS_GAZE = 2.0F / 9.0F;
    private static final float UPPER_LID_SHARE = 0.8F;
    private static final float FOCUS_DISTANCE_SHARE = 0.5F;

    private static final List<Source> SOURCES = List.of(
            (hunter, eyes, state) -> {
                state.yaw = eyes.yaw();
                state.pitch = eyes.pitch();
                state.distance = eyes.distance();
            },
            (hunter, eyes, state) -> state.blink = Math.max(state.blink, eyes.blink())
    );

    public static void update(Hunter hunter, HunterFace face, HunterEyes.State eyes, ExpressionPose expression, HunterFaceState state) {
        state.reset();
        for (Source source : SOURCES) {
            source.apply(hunter, eyes, state);
        }
        state.pupilScale = expression.pupilScale;
        int dominant = hunter.getMainArm() == HumanoidArm.RIGHT ? HunterFace.RIGHT : HunterFace.LEFT;
        if (face.eye(dominant) == null) dominant = HunterFace.LEFT - dominant;
        float yaw = state.yaw * Mth.DEG_TO_RAD;
        float pitch = state.pitch * Mth.DEG_TO_RAD;
        Vector3f direction = new Vector3f(-Mth.sin(yaw) * Mth.cos(pitch), Mth.sin(pitch), -Mth.cos(yaw) * Mth.cos(pitch));
        @Nullable Vector3f target = Float.isFinite(state.distance) ? new Vector3f(direction).mul(state.distance * FOCUS_DISTANCE_SHARE * PIXELS_PER_BLOCK).add(HEAD_CENTER, HEAD_CENTER, HEAD_CENTER) : null;
        for (int side = HunterFace.RIGHT; side <= HunterFace.LEFT; side++) {
            HunterFace.Eye eye = face.eye(side);
            if (eye != null) updateEye(eye, side, side == dominant ? ExpressionPose.DOMINANT : ExpressionPose.OTHER, direction, target, expression, state);
        }
    }

    private static void updateEye(HunterFace.Eye eye, int side, int slot, Vector3f direction, @Nullable Vector3f target, ExpressionPose expression, HunterFaceState state) {
        float centerX = eye.centerX();
        float centerY = eye.centerY();
        Vector3f line = target == null ? direction : new Vector3f(target).sub(centerX, centerY, eye.depth());
        if (line.z > -MIN_FORWARD) line = direction;
        if (line != direction && expression.focus < 1.0F) line = new Vector3f(direction).lerp(line.normalize(), expression.focus);
        if (line.z > -MIN_FORWARD) line = direction;
        float reach = eye.depth() / -line.z * expression.gazeGain;
        float offsetX = line.x * reach + expression.gazeX * eye.rect().width() * 0.5F;
        float offsetY = line.y * reach - expression.gazeY * eye.rect().height() * 0.5F;
        state.pupilX[side] = Mth.clamp(centerX + offsetX, eye.rect().x(), eye.rect().x() + eye.rect().width());
        state.pupilY[side] = Mth.clamp(centerY + offsetY, eye.rect().y(), eye.rect().y() + eye.rect().height());

        int height = eye.rect().height();
        float follow = Math.max(0.0F, state.pitch / HunterEyes.MAX_DOWN) * height * LID_FOLLOWS_GAZE * (1.0F - expression.wide);
        float upper = Math.max(state.blink * height * UPPER_LID_SHARE, Math.max(follow, expression.upperLid[slot] * height));
        float lower = Math.min(height, Math.max(state.blink * height * (1.0F - UPPER_LID_SHARE), expression.lowerLid[slot] * height));
        state.lowerLid[side] = lower;
        state.upperLid[side] = Math.min(upper, height - lower);
    }

    @FunctionalInterface
    public interface Source {
        void apply(Hunter hunter, HunterEyes.State eyes, HunterFaceState state);
    }
}
