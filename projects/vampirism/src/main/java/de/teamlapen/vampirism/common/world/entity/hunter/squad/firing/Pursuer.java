package de.teamlapen.vampirism.common.world.entity.hunter.squad.firing;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.navigation.AmphibiousPathNavigation;
import net.minecraft.world.entity.ai.navigation.FlyingPathNavigation;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.ai.navigation.WallClimberNavigation;
import net.minecraft.world.entity.ai.navigation.WaterBoundPathNavigation;
import net.minecraft.world.entity.animal.FlyingAnimal;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.monster.Phantom;
import net.minecraft.world.entity.monster.Vex;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

public record Pursuer(LivingEntity entity, Mode mode, double speed, Vec3 position) {

    private static final double MIN_SPEED = 0.05D;
    private static final double GROUND_DRAG = 0.454D;
    private static final double PLAYER_INPUT = 0.98D;
    private static final double SPRINT_FACTOR = 1.3D;
    private static final double PLAYER_DETOUR = 1.3D;

    public enum Mode {
        WALKER, SWIMMER, CLIMBER, FLIER, PLAYER;

        public boolean usesGraph() {
            return this == WALKER || this == SWIMMER;
        }
    }

    public static Pursuer of(LivingEntity entity, double observedSpeed) {
        return new Pursuer(entity, modeOf(entity), Math.max(MIN_SPEED, Math.max(observedSpeed, nominalSpeed(entity))), entity.position());
    }

    public static Mode modeOf(LivingEntity entity) {
        if (entity instanceof Player) return Mode.PLAYER;
        if (entity instanceof EnderMan || entity instanceof Phantom || entity instanceof Vex || entity instanceof FlyingAnimal || entity.isNoGravity()) return Mode.FLIER;
        if (entity instanceof Mob mob) {
            PathNavigation navigation = mob.getNavigation();
            if (navigation instanceof FlyingPathNavigation) return Mode.FLIER;
            if (navigation instanceof WallClimberNavigation) return Mode.CLIMBER;
            if (navigation instanceof AmphibiousPathNavigation || navigation instanceof WaterBoundPathNavigation) return Mode.SWIMMER;
        }
        return Mode.WALKER;
    }

    private static double nominalSpeed(LivingEntity entity) {
        if (!entity.getAttributes().hasAttribute(Attributes.MOVEMENT_SPEED)) return MIN_SPEED;
        double speed = entity.getAttributeValue(Attributes.MOVEMENT_SPEED);
        if (entity instanceof Player) return PLAYER_INPUT * Math.max(speed, entity.getAttributeBaseValue(Attributes.MOVEMENT_SPEED) * SPRINT_FACTOR) / GROUND_DRAG;
        return speed * speed / GROUND_DRAG;
    }

    public int straightTime(Vec3 to) {
        double distance = this.position.distanceTo(to);
        if (this.mode == Mode.PLAYER) distance *= PLAYER_DETOUR;
        return (int) Math.max(0.0D, (distance - ApproachField.MELEE_REACH) / this.speed);
    }
}
