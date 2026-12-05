package de.teamlapen.vampirism.common.world.entity.hunter.squad.tactic;

import de.teamlapen.vampirism.common.world.entity.hunter.squad.SquadContext;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.SquadTactic;

public class NoiseCheckTactic implements SquadTactic {

    public static final NoiseCheckTactic INSTANCE = new NoiseCheckTactic();

    private NoiseCheckTactic() {
    }

    @Override
    public void apply(SquadContext context) {
        context.squad().noiseCheck().plan(context);
    }
}
