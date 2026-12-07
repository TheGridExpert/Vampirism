package de.teamlapen.vampirism.client.renderer.entities.face;

import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.util.Unit;
import net.minecraft.util.Util;

import java.util.List;
import java.util.Optional;

public record HunterFaceDefinition(Optional<Either<Unit, EyeDefinition>> right, Optional<Either<Unit, EyeDefinition>> left) {

    public static final String MIRROR = "mirror";

    private static final Codec<Unit> MIRROR_CODEC = Codec.STRING.comapFlatMap(
            value -> MIRROR.equals(value) ? DataResult.success(Unit.INSTANCE) : DataResult.error(() -> "Expected \"" + MIRROR + "\" or an eye, got \"" + value + "\""),
            unit -> MIRROR);
    private static final Codec<Either<Unit, EyeDefinition>> EYE_OR_MIRROR = Codec.either(MIRROR_CODEC, EyeDefinition.CODEC);

    private static final Codec<Eyes> EYES_CODEC = RecordCodecBuilder.create(instance -> instance.group(
            EYE_OR_MIRROR.optionalFieldOf("right").forGetter(Eyes::right),
            EYE_OR_MIRROR.optionalFieldOf("left").forGetter(Eyes::left)
    ).apply(instance, Eyes::new));

    public static final Codec<HunterFaceDefinition> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            EYES_CODEC.fieldOf("eyes").forGetter(definition -> new Eyes(definition.right(), definition.left()))
    ).apply(instance, eyes -> new HunterFaceDefinition(eyes.right(), eyes.left())));

    private record Eyes(Optional<Either<Unit, EyeDefinition>> right, Optional<Either<Unit, EyeDefinition>> left) {
    }

    public record EyeDefinition(PixelRect rect, Pixel anchor, Optional<Float> depth, PupilDefinition pupil) {

        public static final Codec<EyeDefinition> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                PixelRect.CODEC.fieldOf("rect").forGetter(EyeDefinition::rect),
                Pixel.CODEC.optionalFieldOf("anchor", Pixel.ORIGIN).forGetter(EyeDefinition::anchor),
                Codec.FLOAT.optionalFieldOf("depth").forGetter(EyeDefinition::depth),
                PupilDefinition.CODEC.fieldOf("pupil").forGetter(EyeDefinition::pupil)
        ).apply(instance, EyeDefinition::new));
    }

    public record PupilDefinition(Pixel uv, Pixel size, float scale) {

        public static final float DEFAULT_SCALE = 1.0F;
        public static final Codec<PupilDefinition> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Pixel.CODEC.fieldOf("uv").forGetter(PupilDefinition::uv),
                Pixel.CODEC.fieldOf("size").forGetter(PupilDefinition::size),
                Codec.FLOAT.optionalFieldOf("scale", DEFAULT_SCALE).forGetter(PupilDefinition::scale)
        ).apply(instance, PupilDefinition::new));
    }

    public record Pixel(int x, int y) {

        public static final Pixel ORIGIN = new Pixel(0, 0);
        public static final Codec<Pixel> CODEC = Codec.INT.listOf().comapFlatMap(
                list -> Util.fixedSize(list, 2).map(values -> new Pixel(values.get(0), values.get(1))),
                pixel -> List.of(pixel.x(), pixel.y()));
    }

    public record PixelRect(int x, int y, int width, int height) {

        public static final Codec<PixelRect> CODEC = Codec.INT.listOf().comapFlatMap(
                list -> Util.fixedSize(list, 4).map(values -> new PixelRect(values.get(0), values.get(1), values.get(2), values.get(3))),
                rect -> List.of(rect.x(), rect.y(), rect.width(), rect.height()));
    }
}
