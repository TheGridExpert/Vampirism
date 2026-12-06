package de.teamlapen.vampirism.common.world.entity.hunter.squad.tactic;

import de.teamlapen.vampirism.common.world.entity.hunter.squad.SquadContext;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.SquadTactic;

public class WoundedTactic implements SquadTactic {

    public static final WoundedTactic INSTANCE = new WoundedTactic();

    private WoundedTactic() {
    }

    @Override
    public void apply(SquadContext context) {
        context.squad().retreat().planWounded(context);
    }
}
