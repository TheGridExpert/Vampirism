package de.teamlapen.vampirism.common.world.entity.ai.behaviour;

import com.google.common.collect.ImmutableMap;
import de.teamlapen.vampirism.common.core.ModMemoryTypes;
import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.march.MarchFollower;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.march.SquadMarch;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.behavior.Behavior;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import org.jspecify.annotations.Nullable;

public class FollowMarch extends Behavior<Hunter> {

    private static final int DURATION = 1200;

    private @Nullable SquadMarch march;

    public FollowMarch() {
        super(ImmutableMap.of(
                ModMemoryTypes.SQUAD_MARCH.get(), MemoryStatus.VALUE_PRESENT,
                MemoryModuleType.WALK_TARGET, MemoryStatus.VALUE_ABSENT
        ), DURATION);
    }

    @Override
    protected boolean canStillUse(ServerLevel level, Hunter hunter, long gameTime) {
        Brain<Hunter> brain = hunter.getBrain();
        return brain.getMemory(ModMemoryTypes.SQUAD_MARCH.get()).orElse(null) == this.march && !brain.hasMemoryValue(MemoryModuleType.WALK_TARGET);
    }

    @Override
    protected boolean timedOut(long gameTime) {
        return false;
    }

    @Override
    protected void start(ServerLevel level, Hunter hunter, long gameTime) {
        this.march = SquadMarch.of(hunter);
        tick(level, hunter, gameTime);
    }

    @Override
    protected void tick(ServerLevel level, Hunter hunter, long gameTime) {
        if (this.march != null) MarchFollower.tick(level, hunter, this.march);
    }

    @Override
    protected void stop(ServerLevel level, Hunter hunter, long gameTime) {
        MarchFollower.release(hunter, this.march);
        this.march = null;
    }
}
