package de.teamlapen.vampirism.common.server.commands.arguments;

import de.teamlapen.vampirism.api.world.entity.hunter.IHunterVariant;
import de.teamlapen.vampirism.common.util.supporter.Supporter;
import de.teamlapen.vampirism.common.world.entity.hunter.HunterClassType;
import de.teamlapen.vampirism.common.world.entity.hunter.HunterSpawnOverrides;
import net.minecraft.core.Holder;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;

import java.util.Optional;
import java.util.OptionalInt;

public record HunterSpec(Optional<HunterClassType> hunterClass, Optional<LevelRange> level, Optional<Item> weapon, Optional<Item> quarrel, Optional<Holder<IHunterVariant>> skin, Optional<Supporter> supporter) {

    public static final HunterSpec NONE = new HunterSpec(Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty());

    public HunterSpawnOverrides roll(RandomSource random) {
        OptionalInt factionLevel = this.level.map(range -> OptionalInt.of(range.roll(random))).orElse(OptionalInt.empty());
        return new HunterSpawnOverrides(this.hunterClass, factionLevel, this.weapon, this.quarrel, this.supporter);
    }

    public record LevelRange(int min, int max) {

        public int roll(RandomSource random) {
            return random.nextIntBetweenInclusive(this.min, this.max);
        }
    }
}
