package de.teamlapen.vampirism.common.world.entity.hunter;

import de.teamlapen.vampirism.common.util.supporter.Supporter;
import net.minecraft.world.item.Item;

import java.util.Optional;
import java.util.OptionalInt;

public record HunterSpawnOverrides(Optional<HunterClassType> hunterClass, OptionalInt factionLevel, Optional<Item> weapon, Optional<Item> quarrel, Optional<Supporter> supporter) {

    public static final HunterSpawnOverrides NONE = new HunterSpawnOverrides(Optional.empty(), OptionalInt.empty(), Optional.empty(), Optional.empty(), Optional.empty());
}
