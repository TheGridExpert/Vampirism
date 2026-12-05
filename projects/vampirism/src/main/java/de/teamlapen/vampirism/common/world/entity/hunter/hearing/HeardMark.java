package de.teamlapen.vampirism.common.world.entity.hunter.hearing;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

public record HeardMark(SoundKind kind, Vec3 origin, Vec3 estimate, double error, NoiseMaker who, @Nullable Entity emitter, double distance, int walls) {
}
