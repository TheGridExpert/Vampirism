package de.teamlapen.vampirism.common.datamaps;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.util.ExtraCodecs;

import java.util.Optional;

public record HunterThreat(Optional<Float> attackRange, Optional<Float> dangerRadius, Optional<Float> safeRadius, boolean neverFight) {

    public static final HunterThreat DEFAULT = new HunterThreat(Optional.empty(), Optional.empty(), Optional.empty(), false);

    public static final Codec<HunterThreat> CODEC = RecordCodecBuilder.create(inst ->
            inst.group(
                    ExtraCodecs.POSITIVE_FLOAT.optionalFieldOf("attack_range").forGetter(HunterThreat::attackRange),
                    ExtraCodecs.POSITIVE_FLOAT.optionalFieldOf("danger_radius").forGetter(HunterThreat::dangerRadius),
                    ExtraCodecs.POSITIVE_FLOAT.optionalFieldOf("safe_radius").forGetter(HunterThreat::safeRadius),
                    Codec.BOOL.optionalFieldOf("never_fight", false).forGetter(HunterThreat::neverFight)
            ).apply(inst, HunterThreat::new)
    );

    public static HunterThreat of(float attackRange, float dangerRadius, float safeRadius, boolean neverFight) {
        return new HunterThreat(Optional.of(attackRange), Optional.of(dangerRadius), Optional.of(safeRadius), neverFight);
    }
}
