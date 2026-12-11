package de.teamlapen.vampirism.common.world.entity.ai.behaviour;

import com.google.common.collect.ImmutableMap;
import de.teamlapen.vampirism.common.core.ModMemoryTypes;
import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Unit;
import net.minecraft.world.entity.ai.behavior.Behavior;
import net.minecraft.world.entity.ai.behavior.EntityTracker;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import org.jspecify.annotations.Nullable;

public class AnswerHelpRequest extends Behavior<Hunter> {

    private static final int MAX_DURATION = 1200;
    private static final int RECHECK_INTERVAL = 20;
    private static final int CLOSE_ENOUGH = 2;

    private final float speedModifier;
    private @Nullable Hunter stranded;
    private long nextCheck;

    public AnswerHelpRequest(float speedModifier) {
        super(ImmutableMap.of(
                MemoryModuleType.WALK_TARGET, MemoryStatus.REGISTERED,
                ModMemoryTypes.PATROL_COOLDOWN.get(), MemoryStatus.REGISTERED,
                MemoryModuleType.ATTACK_TARGET, MemoryStatus.VALUE_ABSENT
        ), MAX_DURATION);
        this.speedModifier = speedModifier;
    }

    @Override
    protected boolean checkExtraStartConditions(ServerLevel level, Hunter hunter) {
        if (!hunter.isAlchemistClass() || hunter.isSneaking()) return false;
        Hunter request = hunter.getDescent().getHelpRequest();
        return request != null && UsePotions.findHelpThrowSpeed(hunter, request) <= 0.0F;
    }

    @Override
    protected void start(ServerLevel level, Hunter hunter, long gameTime) {
        this.stranded = hunter.getDescent().getHelpRequest();
        this.nextCheck = gameTime;
    }

    @Override
    protected boolean canStillUse(ServerLevel level, Hunter hunter, long gameTime) {
        return this.stranded != null && hunter.getDescent().getHelpRequest() == this.stranded;
    }

    @Override
    protected void tick(ServerLevel level, Hunter hunter, long gameTime) {
        Hunter target = this.stranded;
        if (target == null || gameTime < this.nextCheck) return;
        this.nextCheck = gameTime + RECHECK_INTERVAL;
        hunter.getBrain().setMemoryWithExpiry(ModMemoryTypes.PATROL_COOLDOWN.get(), Unit.INSTANCE, RECHECK_INTERVAL * 2);
        if (UsePotions.findHelpThrowSpeed(hunter, target) > 0.0F) {
            hunter.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
            hunter.getNavigation().stop();
            return;
        }
        hunter.getBrain().setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(new EntityTracker(target, false), this.speedModifier, CLOSE_ENOUGH));
    }

    @Override
    protected void stop(ServerLevel level, Hunter hunter, long gameTime) {
        this.stranded = null;
    }
}
