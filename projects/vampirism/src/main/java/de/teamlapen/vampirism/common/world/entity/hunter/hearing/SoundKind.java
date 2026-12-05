package de.teamlapen.vampirism.common.world.entity.hunter.hearing;

import com.mojang.serialization.Codec;
import net.minecraft.util.StringRepresentable;

import java.util.Locale;

public enum SoundKind implements StringRepresentable {
    STEPS(1, false),
    WATER(0, false),
    FIGHT(4, false),
    DEATH(5, false),
    SHOT(4, false),
    PROJECTILE_HIT(5, true),
    EXPLOSION(8, true),
    HISS(7, true),
    BUILD(2, false),
    DOOR(2, false),
    ROAR(8, true),
    VOICE(3, false);

    public static final Codec<SoundKind> CODEC = StringRepresentable.fromEnum(SoundKind::values);

    private final int priority;
    private final boolean urgent;
    private final String name;

    SoundKind(int priority, boolean urgent) {
        this.priority = priority;
        this.urgent = urgent;
        this.name = name().toLowerCase(Locale.ROOT);
    }

    public int priority() {
        return this.priority;
    }

    public boolean isUrgent() {
        return this.urgent;
    }

    @Override
    public String getSerializedName() {
        return this.name;
    }
}
