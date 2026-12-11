package de.teamlapen.vampirism.common.server.commands.test;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import de.teamlapen.faction.common.server.commands.BasicCommand;
import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import de.teamlapen.vampirism.common.world.entity.hunter.trace.HunterTrace;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Collection;
import java.util.List;

public class HunterTraceCommand extends BasicCommand {

    private static final double REACH = 64.0D;

    public static ArgumentBuilder<CommandSourceStack, ?> register() {
        return Commands.literal("hunterTrace")
                .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                .executes(context -> startLookedAt(context.getSource()))
                .then(Commands.literal("start")
                        .executes(context -> startLookedAt(context.getSource()))
                        .then(Commands.argument("hunter", EntityArgument.entity())
                                .executes(context -> start(context.getSource(), EntityArgument.getEntity(context, "hunter")))))
                .then(Commands.literal("stop")
                        .executes(context -> stopAll(context.getSource()))
                        .then(Commands.argument("hunter", EntityArgument.entity())
                                .executes(context -> stop(context.getSource(), EntityArgument.getEntity(context, "hunter")))))
                .then(Commands.literal("mark")
                        .executes(context -> mark(context.getSource(), ""))
                        .then(Commands.argument("text", StringArgumentType.greedyString())
                                .executes(context -> mark(context.getSource(), StringArgumentType.getString(context, "text")))))
                .then(Commands.literal("list")
                        .executes(context -> list(context.getSource())));
    }

    private static int startLookedAt(CommandSourceStack source) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        Entity entity = lookedAt(player);
        if (entity == null) {
            source.sendFailure(Component.literal("Look at a hunter within " + (int) REACH + " blocks"));
            return 0;
        }
        return start(source, entity);
    }

    private static int start(CommandSourceStack source, Entity entity) {
        if (!(entity instanceof Hunter hunter)) {
            source.sendFailure(Component.literal(entity.getName().getString() + " is not a hunter"));
            return 0;
        }
        try {
            Path file = HunterTrace.start(hunter, source.getTextName());
            source.sendSuccess(() -> Component.literal("Tracing " + hunter.getName().getString() + " #" + hunter.getId() + " to " + file), true);
            return 1;
        } catch (IOException e) {
            source.sendFailure(Component.literal("Could not open the trace file: " + e.getMessage()));
            return 0;
        }
    }

    private static int stop(CommandSourceStack source, Entity entity) {
        Path file = HunterTrace.stop(entity, "stopped by " + source.getTextName());
        if (file == null) {
            source.sendFailure(Component.literal(entity.getName().getString() + " is not being traced"));
            return 0;
        }
        source.sendSuccess(() -> Component.literal("Stopped, trace saved to " + file), true);
        return 1;
    }

    private static int stopAll(CommandSourceStack source) {
        List<Path> files = HunterTrace.stopAll("stopped by " + source.getTextName());
        if (files.isEmpty()) {
            source.sendFailure(Component.literal("No hunter is being traced"));
            return 0;
        }
        source.sendSuccess(() -> Component.literal("Stopped " + files.size() + " trace(s)"), true);
        files.forEach(file -> source.sendSystemMessage(Component.literal("  " + file)));
        return files.size();
    }

    private static int mark(CommandSourceStack source, String text) {
        int count = HunterTrace.mark(text);
        if (count == 0) {
            source.sendFailure(Component.literal("No hunter is being traced"));
            return 0;
        }
        source.sendSuccess(() -> Component.literal("Marked " + count + " trace(s)"), false);
        return count;
    }

    private static int list(CommandSourceStack source) {
        Collection<Path> files = HunterTrace.activeFiles();
        source.sendSystemMessage(Component.literal(files.isEmpty() ? "No hunter is being traced" : files.size() + " active trace(s):"));
        files.forEach(file -> source.sendSystemMessage(Component.literal("  " + file)));
        return files.size();
    }

    private static @Nullable Entity lookedAt(ServerPlayer player) {
        Vec3 eye = player.getEyePosition(1.0F);
        Vec3 view = player.getViewVector(1.0F);
        Vec3 end = eye.add(view.scale(REACH));
        AABB box = player.getBoundingBox().expandTowards(view.scale(REACH)).inflate(1.0D);
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(player.level(), player, eye, end, box, entity -> entity instanceof Hunter && !entity.isSpectator(), 0.3F);
        return hit != null ? hit.getEntity() : null;
    }
}
