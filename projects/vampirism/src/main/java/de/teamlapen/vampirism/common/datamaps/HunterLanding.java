package de.teamlapen.vampirism.common.datamaps;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.util.ExtraCodecs;

public record HunterLanding(float fallDistanceMultiplier, float fallDamageMultiplier) {

    public static final HunterLanding DEFAULT = new HunterLanding(1.0F, 1.0F);

    public static final Codec<HunterLanding> CODEC = RecordCodecBuilder.create(inst ->
            inst.group(
                    ExtraCodecs.NON_NEGATIVE_FLOAT.optionalFieldOf("fall_distance_multiplier", 1.0F).forGetter(HunterLanding::fallDistanceMultiplier),
                    ExtraCodecs.NON_NEGATIVE_FLOAT.optionalFieldOf("fall_damage_multiplier", 1.0F).forGetter(HunterLanding::fallDamageMultiplier)
            ).apply(inst, HunterLanding::new)
    );
}
