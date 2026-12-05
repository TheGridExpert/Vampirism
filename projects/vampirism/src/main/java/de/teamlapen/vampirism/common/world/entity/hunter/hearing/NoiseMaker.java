package de.teamlapen.vampirism.common.world.entity.hunter.hearing;

import de.teamlapen.vampirism.common.util.Helper;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import org.jspecify.annotations.Nullable;

public enum NoiseMaker {
    UNKNOWN,
    ENEMY,
    PEACEFUL,
    VILLAGER,
    PLAYER,
    HUNTER,
    VAMPIRE;

    public static NoiseMaker of(@Nullable Entity entity) {
        if (entity instanceof Projectile projectile) entity = projectile.getOwner();
        if (entity == null) return UNKNOWN;
        if (Helper.isHunter(entity)) return HUNTER;
        if (Helper.isVampire(entity)) return VAMPIRE;
        if (entity instanceof Player) return PLAYER;
        if (entity instanceof Enemy) return ENEMY;
        if (entity instanceof AbstractVillager) return VILLAGER;
        return PEACEFUL;
    }

    public boolean isHostile() {
        return this == ENEMY || this == VAMPIRE;
    }

    public boolean isFriendly() {
        return this == HUNTER || this == PEACEFUL || this == VILLAGER;
    }
}
