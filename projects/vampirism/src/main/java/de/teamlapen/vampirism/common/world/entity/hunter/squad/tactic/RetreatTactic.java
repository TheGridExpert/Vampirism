package de.teamlapen.vampirism.common.world.entity.hunter.squad.tactic;

import de.teamlapen.vampirism.common.world.entity.hunter.squad.SquadContext;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.SquadTactic;

public class RetreatTactic implements SquadTactic {

    public static final RetreatTactic INSTANCE = new RetreatTactic();
    public static final SquadTactic HOLD_LINE = context -> context.squad().retreat().finishOrders(context);

    private RetreatTactic() {
    }

    @Override
    public void apply(SquadContext context) {
        context.squad().retreat().update(context);
        context.squad().retreat().issueOrders(context);
    }
}
