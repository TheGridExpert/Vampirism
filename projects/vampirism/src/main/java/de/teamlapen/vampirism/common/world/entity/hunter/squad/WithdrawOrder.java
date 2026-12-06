package de.teamlapen.vampirism.common.world.entity.hunter.squad;

import net.minecraft.world.phys.Vec3;

public record WithdrawOrder(Vec3 target, boolean run) {
}
