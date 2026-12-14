package de.teamlapen.vampirism.common.world.entity.hunter.expression;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec2;

import java.util.Optional;

public class ExpressionPose {

    public static final int DOMINANT = 0;
    public static final int OTHER = 1;

    public final float[] upperLid = new float[2];
    public final float[] lowerLid = new float[2];
    public float pupilScale;
    public float wide;
    public float blinkRate;
    public float saccades;
    public float focus;
    public float gazeGain;
    public float gazeX;
    public float gazeY;
    public float headYaw;
    public float headPitch;
    public float headRoll;

    void reset() {
        for (int slot = DOMINANT; slot <= OTHER; slot++) {
            this.upperLid[slot] = 0.0F;
            this.lowerLid[slot] = 0.0F;
        }
        this.pupilScale = 1.0F;
        this.wide = 0.0F;
        this.blinkRate = 1.0F;
        this.saccades = 1.0F;
        this.focus = 1.0F;
        this.gazeGain = 1.0F;
        this.gazeX = 0.0F;
        this.gazeY = 0.0F;
        this.headYaw = 0.0F;
        this.headPitch = 0.0F;
        this.headRoll = 0.0F;
    }

    void apply(HunterExpression expression, float weight, float time, int variant, float side) {
        if (weight <= 0.0F) return;
        float share = Math.min(weight, 1.0F);
        HunterExpression.Eyes eyes = expression.eyes();
        for (int slot = DOMINANT; slot <= OTHER; slot++) {
            HunterExpression.Lids own = eyes.side(slot == DOMINANT);
            this.upperLid[slot] = blend(this.upperLid[slot], own.upper().or(() -> eyes.both().upper()), share);
            this.lowerLid[slot] = blend(this.lowerLid[slot], own.lower().or(() -> eyes.both().lower()), share);
        }
        this.pupilScale *= expression.pupilScale().map(scale -> Mth.lerp(share, 1.0F, scale)).orElse(1.0F);
        this.wide = blend(this.wide, expression.wide(), share);
        this.blinkRate = blend(this.blinkRate, expression.blinkRate(), share);
        this.saccades = blend(this.saccades, expression.saccades(), share);
        this.focus = blend(this.focus, expression.focus(), share);
        this.gazeGain = blend(this.gazeGain, expression.gazeGain(), share);
        Optional<Vec2> offset = expression.gazeOffset();
        if (offset.isPresent()) {
            this.gazeX = Mth.lerp(share, this.gazeX, offset.get().x);
            this.gazeY = Mth.lerp(share, this.gazeY, offset.get().y);
        }
        expression.motion().ifPresent(motion -> {
            Vec2 gaze = motion.gaze(time, variant);
            this.gazeX = Mth.lerp(share, this.gazeX, gaze.x);
            this.gazeY = Mth.lerp(share, this.gazeY, gaze.y);
        });
        HunterExpression.Head head = expression.head();
        float headShare = head.weight(time) * share;
        if (headShare > 0.0F) {
            float headSide = expression.motion().map(motion -> motion.startSide(variant)).orElse(side);
            this.headYaw -= head.yaw() * headSide * headShare;
            this.headPitch -= head.pitch() * headShare;
            this.headRoll += head.roll() * side * headShare;
        }
    }

    private static float blend(float current, Optional<Float> value, float share) {
        return value.map(target -> Mth.lerp(share, current, target)).orElse(current);
    }
}
