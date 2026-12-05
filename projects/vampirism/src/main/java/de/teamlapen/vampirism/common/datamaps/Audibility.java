package de.teamlapen.vampirism.common.datamaps;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import de.teamlapen.vampirism.common.world.entity.hunter.hearing.SoundKind;
import net.minecraft.util.ExtraCodecs;

public record Audibility(SoundKind kind, float radius) {

    public static final Codec<Audibility> CODEC = RecordCodecBuilder.create(inst ->
            inst.group(
                    SoundKind.CODEC.fieldOf("kind").forGetter(Audibility::kind),
                    ExtraCodecs.NON_NEGATIVE_FLOAT.fieldOf("radius").forGetter(Audibility::radius)
            ).apply(inst, Audibility::new)
    );
}
