package de.teamlapen.vampirism.common.world.entity.hunter.trace;

import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

public sealed interface TraceArea {

    boolean contains(Hunter hunter);

    String describe(MinecraftServer server);

    record AroundPlayer(UUID player, double radius) implements TraceArea {

        @Override
        public boolean contains(Hunter hunter) {
            ServerPlayer player = hunter.level().getServer().getPlayerList().getPlayer(this.player);
            return player != null && player.level() == hunter.level() && hunter.distanceToSqr(player) <= this.radius * this.radius;
        }

        @Override
        public String describe(MinecraftServer server) {
            ServerPlayer player = server.getPlayerList().getPlayer(this.player);
            return "within " + this.radius + " blocks of " + (player != null ? player.getScoreboardName() : this.player);
        }
    }

    record Sphere(ResourceKey<Level> dimension, Vec3 center, double radius) implements TraceArea {

        @Override
        public boolean contains(Hunter hunter) {
            return hunter.level().dimension() == this.dimension && hunter.position().distanceToSqr(this.center) <= this.radius * this.radius;
        }

        @Override
        public String describe(MinecraftServer server) {
            return "within " + this.radius + " blocks of " + TraceFormat.vec(this.center) + " in " + this.dimension.identifier();
        }
    }

    record Box(ResourceKey<Level> dimension, AABB box) implements TraceArea {

        @Override
        public boolean contains(Hunter hunter) {
            return hunter.level().dimension() == this.dimension && this.box.contains(hunter.position());
        }

        @Override
        public String describe(MinecraftServer server) {
            return "inside " + TraceFormat.vec(this.box.getMinPosition()) + " .. " + TraceFormat.vec(this.box.getMaxPosition()) + " in " + this.dimension.identifier();
        }
    }
}
