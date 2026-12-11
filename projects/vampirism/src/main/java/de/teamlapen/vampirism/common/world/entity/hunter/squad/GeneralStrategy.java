package de.teamlapen.vampirism.common.world.entity.hunter.squad;

import de.teamlapen.vampirism.common.world.entity.hunter.squad.tactic.*;

import java.util.List;

public class GeneralStrategy implements SquadStrategy {

    public static final GeneralStrategy INSTANCE = new GeneralStrategy();

    private final List<SquadTactic> tactics = List.of(
            RetreatTactic.INSTANCE,
            WoundedTactic.INSTANCE,
            CrucifixTactic.INSTANCE,
            new SupportTactic(),
            FocusFireTactic.INSTANCE,
            UnreachableTactic.INSTANCE,
            NoiseCheckTactic.INSTANCE,
            new MeleeTokenTactic(),
            new HoldEngagementTactic(),
            new ScreenTactic(),
            new ReserveTactic(),
            VillageCaptureTactic.INSTANCE,
            new RelaxedPatrolTactic(),
            MarchTactic.INSTANCE,
            RetreatTactic.HOLD_LINE
    );

    private GeneralStrategy() {
    }

    @Override
    public List<SquadTactic> tactics() {
        return this.tactics;
    }
}
