package de.teamlapen.vampirism.common.world.entity.hunter.expression;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.util.Util;
import net.minecraft.world.phys.Vec2;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Optional;

public record HunterExpression(Kind kind, int priority, int fadeIn, int hold, int fadeOut, Eyes eyes, Optional<Float> pupilScale, Optional<Float> wide, Optional<Float> blinkRate, Optional<Float> saccades, Optional<Float> focus, Optional<Float> gazeGain, Optional<Vec2> gazeOffset, int blinks, Head head, Optional<Motion> motion) {

    private static final Codec<Float> SHARE = Codec.floatRange(0.0F, 1.0F);
    private static final Codec<Float> FACTOR = Codec.floatRange(0.0F, 4.0F);
    private static final Codec<Vec2> OFFSET = Codec.FLOAT.listOf().comapFlatMap(
            list -> Util.fixedSize(list, 2).map(values -> new Vec2(values.get(0), values.get(1))),
            vector -> List.of(vector.x, vector.y));

    public static final Codec<HunterExpression> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Kind.CODEC.optionalFieldOf("kind", Kind.MOOD).forGetter(HunterExpression::kind),
            Codec.INT.optionalFieldOf("priority", 0).forGetter(HunterExpression::priority),
            Codec.intRange(0, 200).optionalFieldOf("fade_in", 0).forGetter(HunterExpression::fadeIn),
            Codec.intRange(0, 1200).optionalFieldOf("hold", 0).forGetter(HunterExpression::hold),
            Codec.intRange(0, 200).optionalFieldOf("fade_out", 0).forGetter(HunterExpression::fadeOut),
            Eyes.CODEC.optionalFieldOf("eyes", Eyes.EMPTY).forGetter(HunterExpression::eyes),
            FACTOR.optionalFieldOf("pupil_scale").forGetter(HunterExpression::pupilScale),
            SHARE.optionalFieldOf("wide").forGetter(HunterExpression::wide),
            FACTOR.optionalFieldOf("blink_rate").forGetter(HunterExpression::blinkRate),
            FACTOR.optionalFieldOf("saccades").forGetter(HunterExpression::saccades),
            SHARE.optionalFieldOf("focus").forGetter(HunterExpression::focus),
            FACTOR.optionalFieldOf("gaze_gain").forGetter(HunterExpression::gazeGain),
            OFFSET.optionalFieldOf("gaze_offset").forGetter(HunterExpression::gazeOffset),
            Codec.intRange(0, 8).optionalFieldOf("blinks", 0).forGetter(HunterExpression::blinks),
            Head.CODEC.optionalFieldOf("head", Head.NONE).forGetter(HunterExpression::head),
            Motion.CODEC.optionalFieldOf("motion").forGetter(HunterExpression::motion)
    ).apply(instance, HunterExpression::new));

    public float envelope(float time) {
        if (time < 0.0F) return 0.0F;
        if (time < this.fadeIn) return time / this.fadeIn;
        float held = time - this.fadeIn - this.hold;
        if (held <= 0.0F) return 1.0F;
        return this.fadeOut <= 0 ? 0.0F : Math.max(0.0F, 1.0F - held / this.fadeOut);
    }

    public float rampIn(float time) {
        return this.fadeIn <= 0 ? 1.0F : Math.clamp(time / this.fadeIn, 0.0F, 1.0F);
    }

    public float rampOut(float time) {
        return this.fadeOut <= 0 ? 0.0F : Math.clamp(1.0F - time / this.fadeOut, 0.0F, 1.0F);
    }

    public int length() {
        return this.fadeIn + this.hold + this.fadeOut;
    }

    public int pickVariant(RandomSource random) {
        return this.motion.map(motion -> motion.pick(random)).orElse(-1);
    }

    public record Eyes(Lids both, Lids dominant, Lids other) {

        public static final Eyes EMPTY = new Eyes(Lids.EMPTY, Lids.EMPTY, Lids.EMPTY);
        public static final Codec<Eyes> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Lids.CODEC.optionalFieldOf("both", Lids.EMPTY).forGetter(Eyes::both),
                Lids.CODEC.optionalFieldOf("dominant", Lids.EMPTY).forGetter(Eyes::dominant),
                Lids.CODEC.optionalFieldOf("other", Lids.EMPTY).forGetter(Eyes::other)
        ).apply(instance, Eyes::new));

        public Lids side(boolean dominant) {
            return dominant ? this.dominant : this.other;
        }
    }

    public record Lids(Optional<Float> upper, Optional<Float> lower) {

        public static final Lids EMPTY = new Lids(Optional.empty(), Optional.empty());
        public static final Codec<Lids> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                SHARE.optionalFieldOf("upper_lid").forGetter(Lids::upper),
                SHARE.optionalFieldOf("lower_lid").forGetter(Lids::lower)
        ).apply(instance, Lids::new));

        public static Lids of(@Nullable Float upper, @Nullable Float lower) {
            return new Lids(Optional.ofNullable(upper), Optional.ofNullable(lower));
        }
    }

    public record Motion(float from, float to, float radius, int delay, int duration, boolean straight, List<Variant> variants) {

        private static final float HOURS = 12.0F;
        public static final Codec<Motion> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.floatRange(0.0F, HOURS).fieldOf("from").forGetter(Motion::from),
                Codec.floatRange(0.0F, HOURS).fieldOf("to").forGetter(Motion::to),
                SHARE.optionalFieldOf("radius", 1.0F).forGetter(Motion::radius),
                Codec.intRange(0, 200).optionalFieldOf("delay", 0).forGetter(Motion::delay),
                Codec.intRange(1, 200).fieldOf("duration").forGetter(Motion::duration),
                Codec.BOOL.optionalFieldOf("straight", false).forGetter(Motion::straight),
                Variant.CODEC.listOf().optionalFieldOf("variants", List.of()).forGetter(Motion::variants)
        ).apply(instance, Motion::new));

        int pick(RandomSource random) {
            int total = 0;
            for (Variant variant : this.variants) total += variant.weight();
            if (total <= 0) return -1;
            int roll = random.nextInt(total);
            for (int i = 0; i < this.variants.size(); i++) {
                roll -= this.variants.get(i).weight();
                if (roll < 0) return i;
            }
            return -1;
        }

        public Vec2 gaze(float time, int variantIndex) {
            @Nullable Variant variant = variantIndex >= 0 && variantIndex < this.variants.size() ? this.variants.get(variantIndex) : null;
            float start = variant != null ? variant.from().orElse(this.from) : this.from;
            float end = variant != null ? variant.to().orElse(this.to) : this.to;
            boolean line = variant != null ? variant.straight().orElse(this.straight) : this.straight;
            float progress = Mth.clamp((time - this.delay) / this.duration, 0.0F, 1.0F);
            progress = progress * progress * (3.0F - 2.0F * progress);
            Vec2 point;
            if (line) {
                Vec2 a = clock(start);
                Vec2 b = clock(end);
                point = new Vec2(Mth.lerp(progress, a.x, b.x), Mth.lerp(progress, a.y, b.y));
            } else {
                if (end <= start) end += HOURS;
                point = clock(Mth.lerp(progress, start, end));
            }
            float sign = variant != null && variant.mirror() ? -1.0F : 1.0F;
            return new Vec2(point.x * this.radius * sign, point.y * this.radius);
        }

        public float startSide(int variantIndex) {
            float x = gaze(0.0F, variantIndex).x;
            return x == 0.0F ? 1.0F : Math.signum(x);
        }

        private static Vec2 clock(float hour) {
            float angle = hour / HOURS * Mth.TWO_PI;
            return new Vec2(Mth.sin(angle), Mth.cos(angle));
        }
    }

    public record Head(float yaw, float pitch, float roll, int rise, int decay) {

        public static final Head NONE = new Head(0.0F, 0.0F, 0.0F, 0, 0);
        public static final Codec<Head> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.FLOAT.optionalFieldOf("yaw", 0.0F).forGetter(Head::yaw),
                Codec.FLOAT.optionalFieldOf("pitch", 0.0F).forGetter(Head::pitch),
                Codec.FLOAT.optionalFieldOf("roll", 0.0F).forGetter(Head::roll),
                ExtraCodecs.NON_NEGATIVE_INT.optionalFieldOf("rise", 0).forGetter(Head::rise),
                ExtraCodecs.NON_NEGATIVE_INT.optionalFieldOf("decay", 0).forGetter(Head::decay)
        ).apply(instance, Head::new));

        public float weight(float time) {
            if (this.decay <= 0) return 0.0F;
            float rise = this.rise <= 0 ? 1.0F : Mth.clamp(time / this.rise, 0.0F, 1.0F);
            float fall = Mth.clamp(1.0F - time / this.decay, 0.0F, 1.0F);
            return rise * fall;
        }
    }

    public record Variant(int weight, boolean mirror, Optional<Float> from, Optional<Float> to, Optional<Boolean> straight) {

        public static final Codec<Variant> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                ExtraCodecs.POSITIVE_INT.optionalFieldOf("weight", 1).forGetter(Variant::weight),
                Codec.BOOL.optionalFieldOf("mirror", false).forGetter(Variant::mirror),
                Codec.floatRange(0.0F, Motion.HOURS).optionalFieldOf("from").forGetter(Variant::from),
                Codec.floatRange(0.0F, Motion.HOURS).optionalFieldOf("to").forGetter(Variant::to),
                Codec.BOOL.optionalFieldOf("straight").forGetter(Variant::straight)
        ).apply(instance, Variant::new));
    }

    public static Builder builder(Kind kind, int priority) {
        return new Builder(kind, priority);
    }

    public enum Kind implements StringRepresentable {
        BASE("base"), MOOD("mood"), REACTION("reaction"), ACTION("action");

        public static final Codec<Kind> CODEC = StringRepresentable.fromEnum(Kind::values);

        private final String name;

        Kind(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return this.name;
        }
    }

    public static final class Builder {

        private final Kind kind;
        private final int priority;
        private int fadeIn;
        private int hold;
        private int fadeOut;
        private Lids both = Lids.EMPTY;
        private Lids dominant = Lids.EMPTY;
        private Lids other = Lids.EMPTY;
        private @Nullable Float pupil;
        private @Nullable Float wide;
        private @Nullable Float blink;
        private @Nullable Float saccades;
        private @Nullable Float focus;
        private @Nullable Float gain;
        private @Nullable Vec2 offset;
        private int blinks;
        private Head head = Head.NONE;
        private @Nullable Motion motion;

        private Builder(Kind kind, int priority) {
            this.kind = kind;
            this.priority = priority;
        }

        public Builder fade(int in, int out) {
            return fade(in, 0, out);
        }

        public Builder fade(int in, int hold, int out) {
            this.fadeIn = in;
            this.hold = hold;
            this.fadeOut = out;
            return this;
        }

        public Builder both(@Nullable Float upper, @Nullable Float lower) {
            this.both = Lids.of(upper, lower);
            return this;
        }

        public Builder dominant(@Nullable Float upper, @Nullable Float lower) {
            this.dominant = Lids.of(upper, lower);
            return this;
        }

        public Builder other(@Nullable Float upper, @Nullable Float lower) {
            this.other = Lids.of(upper, lower);
            return this;
        }

        public Builder pupil(float scale) {
            this.pupil = scale;
            return this;
        }

        public Builder wide(float wide) {
            this.wide = wide;
            return this;
        }

        public Builder blink(float rate) {
            this.blink = rate;
            return this;
        }

        public Builder saccades(float factor) {
            this.saccades = factor;
            return this;
        }

        public Builder focus(float focus) {
            this.focus = focus;
            return this;
        }

        public Builder gain(float gain) {
            this.gain = gain;
            return this;
        }

        public Builder offset(float x, float y) {
            this.offset = new Vec2(x, y);
            return this;
        }

        public Builder blinks(int blinks) {
            this.blinks = blinks;
            return this;
        }

        public Builder head(Head head) {
            this.head = head;
            return this;
        }

        public Builder motion(Motion motion) {
            this.motion = motion;
            return this;
        }

        public HunterExpression build() {
            return new HunterExpression(this.kind, this.priority, this.fadeIn, this.hold, this.fadeOut, new Eyes(this.both, this.dominant, this.other),
                    Optional.ofNullable(this.pupil), Optional.ofNullable(this.wide), Optional.ofNullable(this.blink), Optional.ofNullable(this.saccades),
                    Optional.ofNullable(this.focus), Optional.ofNullable(this.gain), Optional.ofNullable(this.offset), this.blinks, this.head, Optional.ofNullable(this.motion));
        }
    }
}
