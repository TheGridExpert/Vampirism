package de.teamlapen.vampirism.common.world.entity.hunter.gaze;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

public enum GazeAnchor {
    EYES, BODY, FEET;

    private static final GazeAnchor[] VALUES = values();

    public static GazeAnchor of(Entity entity) {
        return entity instanceof LivingEntity ? EYES : BODY;
    }

    public static GazeAnchor byId(int id) {
        return id >= 0 && id < VALUES.length ? VALUES[id] : EYES;
    }

    public Vec3 resolve(Entity entity, float partialTick) {
        return switch (this) {
            case EYES -> entity.getEyePosition(partialTick);
            case BODY -> entity.getPosition(partialTick).add(0.0D, entity.getBbHeight() * 0.5D, 0.0D);
            case FEET -> entity.getPosition(partialTick);
        };
    }
}
