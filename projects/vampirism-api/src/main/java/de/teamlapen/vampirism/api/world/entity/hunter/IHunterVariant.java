package de.teamlapen.vampirism.api.world.entity.hunter;

import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.HumanoidArm;

import java.util.Optional;

public interface IHunterVariant {

    Identifier texture();

    default Optional<HumanoidArm> mainArm() {
        return Optional.empty();
    }
}
