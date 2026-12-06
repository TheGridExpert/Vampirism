package de.teamlapen.vampirism.common.world.entity.ai.behaviour;

import de.teamlapen.vampirism.common.core.ModMemoryTypes;
import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import de.teamlapen.vampirism.common.world.entity.hunter.brain.HunterMoveControl;
import de.teamlapen.vampirism.common.world.entity.hunter.gaze.GazeInterest;
import de.teamlapen.vampirism.common.world.entity.hunter.gaze.GazeKind;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.behavior.BehaviorControl;
import net.minecraft.world.entity.ai.behavior.declarative.BehaviorBuilder;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.phys.Vec3;
import org.apache.commons.lang3.mutable.MutableLong;

import java.util.List;

/**
 * Makes hunters step to the side a bit when bumped into another hunter while walking. Not a perfect solution, but makes it a bit better.
 * The one with lower UUID hash gives the way, while the other one steps aside and looks at him, just so that both don't step to the side.
 */
public class AvoidBumpingIntoOthers {

    private static final double BUMP_DISTANCE_SQR = 0.36D;
    private static final double MOVING_SPEED_SQR = 0.0025D;
    private static final double SAME_DIRECTION_COS = 0.5D;
    private static final long MAX_WAIT = 5L;
    private static final long EPISODE_GAP = 20L;

    public static BehaviorControl<Hunter> create(double speed) {
        MutableLong waitStart = new MutableLong(Long.MIN_VALUE);
        MutableLong lastBump = new MutableLong(Long.MIN_VALUE);
        return BehaviorBuilder.create(instance -> instance.group(
                instance.present(ModMemoryTypes.NEAREST_VISIBLE_HUNTERS.get()),
                instance.registered(MemoryModuleType.WALK_TARGET)
        ).apply(instance, (visibleHuntersAccessor, _) -> (ServerLevel level, Hunter hunter, long gameTime) -> {
            if (hunter.isWithdrawing() || hunter.getBrain().hasMemoryValue(ModMemoryTypes.SQUAD_MARCH.get())) return false;
            List<LivingEntity> visibleHunters = instance.get(visibleHuntersAccessor);
            Hunter closest = null;
            double closestDistSqr = Double.MAX_VALUE;

            for (LivingEntity entity : visibleHunters) {
                if (entity == hunter || !(entity instanceof Hunter other) || !other.isAlive()) continue;
                double distSqr = hunter.distanceToSqr(other);
                if (distSqr < BUMP_DISTANCE_SQR && distSqr < closestDistSqr) {
                    closest = other;
                    closestDistSqr = distSqr;
                }
            }

            if (closest == null || closest.isWithdrawing() || movesAlong(hunter, closest)) return false;
            if (hunter.getMoveControl() instanceof HunterMoveControl control && (control.isLeapInProgress() || control.isNearEdge())) return false;

            boolean thisHunterMoves = hunter.getUUID().hashCode() > closest.getUUID().hashCode();

            Vec3 diff = hunter.position().subtract(closest.position());
            if (diff.lengthSqr() < 0.025) {
                diff = new Vec3(level.getRandom().nextDouble() - 0.5, 0, level.getRandom().nextDouble() - 0.5);
            }
            Vec3 away = diff.normalize();

            if (thisHunterMoves) {
                Vec3 strafeDir = new Vec3(-away.z, 0, away.x).scale(0.4 + level.getRandom().nextDouble() * 0.4);
                Vec3 targetPos = hunter.position().add(strafeDir);
                hunter.getMoveControl().setWantedPosition(targetPos.x, targetPos.y, targetPos.z, speed);
            } else {
                if (gameTime - lastBump.longValue() > EPISODE_GAP) waitStart.setValue(gameTime);
                if (gameTime - waitStart.longValue() < MAX_WAIT) hunter.getMoveControl().setWantedPosition(hunter.getX(), hunter.getY(), hunter.getZ(), 0.0D);
            }
            lastBump.setValue(gameTime);
            hunter.getGaze().offerUrgent(GazeInterest.of(GazeKind.PASSERBY, closest));

            return true;
        }));
    }

    private static boolean movesAlong(Hunter hunter, Hunter other) {
        Vec3 own = horizontal(hunter.getDeltaMovement());
        Vec3 theirs = horizontal(other.getDeltaMovement());
        if (own.lengthSqr() <= MOVING_SPEED_SQR || theirs.lengthSqr() <= MOVING_SPEED_SQR) return false;
        return own.normalize().dot(theirs.normalize()) > SAME_DIRECTION_COS;
    }

    private static Vec3 horizontal(Vec3 movement) {
        return new Vec3(movement.x, 0.0D, movement.z);
    }
}
