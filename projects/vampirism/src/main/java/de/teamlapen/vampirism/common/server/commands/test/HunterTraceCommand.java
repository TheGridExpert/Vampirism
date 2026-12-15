package de.teamlapen.vampirism.common.server.commands.test;

import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import de.teamlapen.faction.common.server.commands.BasicCommand;
import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import de.teamlapen.vampirism.common.world.entity.hunter.trace.HunterTrace;
import de.teamlapen.vampirism.common.world.entity.hunter.trace.TraceArea;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.commands.arguments.coordinates.Vec3Argument;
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
    private static final double DEFAULT_AREA_RADIUS = 32.0D;
    private static final double DEFAULT_AROUND_RADIUS = 16.0D;
    private static final double MAX_AREA_RADIUS = 256.0D;

    public static ArgumentBuilder<CommandSourceStack, ?> register() {
        return Commands.literal("trace")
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
                .then(Commands.literal("area")
                        .executes(context -> watchAroundSelf(context.getSource(), DEFAULT_AREA_RADIUS))
                        .then(Commands.argument("radius", DoubleArgumentType.doubleArg(1.0D, MAX_AREA_RADIUS))
                                .executes(context -> watchAroundSelf(context.getSource(), DoubleArgumentType.getDouble(context, "radius"))))
                        .then(Commands.literal("player")
                                .executes(context -> watchAroundSelf(context.getSource(), DEFAULT_AROUND_RADIUS))
                                .then(Commands.argument("player", EntityArgument.player())
                                        .executes(context -> watchAround(context.getSource(), EntityArgument.getPlayer(context, "player"), DEFAULT_AROUND_RADIUS))
                                        .then(Commands.argument("radius", DoubleArgumentType.doubleArg(1.0D, MAX_AREA_RADIUS))
                                                .executes(context -> watchAround(context.getSource(), EntityArgument.getPlayer(context, "player"), DoubleArgumentType.getDouble(context, "radius"))))))
                        .then(Commands.literal("at")
                                .then(Commands.argument("center", Vec3Argument.vec3())
                                        .executes(context -> watch(context.getSource(), new TraceArea.Sphere(context.getSource().getLevel().dimension(), Vec3Argument.getVec3(context, "center"), DEFAULT_AREA_RADIUS)))
                                        .then(Commands.argument("radius", DoubleArgumentType.doubleArg(1.0D, MAX_AREA_RADIUS))
                                                .executes(context -> watch(context.getSource(), new TraceArea.Sphere(context.getSource().getLevel().dimension(), Vec3Argument.getVec3(context, "center"), DoubleArgumentType.getDouble(context, "radius")))))))
                        .then(Commands.literal("box")
                                .then(Commands.argument("from", BlockPosArgument.blockPos())
                                        .then(Commands.argument("to", BlockPosArgument.blockPos())
                                                .executes(context -> watch(context.getSource(), new TraceArea.Box(context.getSource().getLevel().dimension(), AABB.encapsulatingFullBlocks(BlockPosArgument.getBlockPos(context, "from"), BlockPosArgument.getBlockPos(context, "to"))))))))
                        .then(Commands.literal("stop")
                                .executes(context -> unwatchAll(context.getSource()))
                                .then(Commands.argument("id", IntegerArgumentType.integer(1))
                                        .executes(context -> unwatch(context.getSource(), IntegerArgumentType.getInteger(context, "id"))))))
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

    private static int watchAroundSelf(CommandSourceStack source, double radius) throws CommandSyntaxException {
        return watchAround(source, source.getPlayerOrException(), radius);
    }

    private static int watchAround(CommandSourceStack source, ServerPlayer player, double radius) {
        return watch(source, new TraceArea.AroundPlayer(player.getUUID(), radius));
    }

    private static int watch(CommandSourceStack source, TraceArea area) {
        int id = HunterTrace.watch(area);
        source.sendSuccess(() -> Component.literal("Area watch #" + id + ": tracing every hunter " + area.describe(source.getServer())), true);
        return id;
    }

    private static int unwatch(CommandSourceStack source, int id) {
        List<Path> files = HunterTrace.unwatch(id, "area watch stopped by " + source.getTextName());
        if (files == null) {
            source.sendFailure(Component.literal("No area watch #" + id));
            return 0;
        }
        reportStopped(source, "Area watch #" + id + " stopped", files);
        return 1;
    }

    private static int unwatchAll(CommandSourceStack source) {
        if (HunterTrace.watchers().isEmpty()) {
            source.sendFailure(Component.literal("No area watch is running"));
            return 0;
        }
        reportStopped(source, "All area watches stopped", HunterTrace.unwatchAll("area watch stopped by " + source.getTextName()));
        return 1;
    }

    private static void reportStopped(CommandSourceStack source, String message, List<Path> files) {
        source.sendSuccess(() -> Component.literal(message + ", " + files.size() + " trace(s) saved"), true);
        files.forEach(file -> source.sendSystemMessage(Component.literal("  " + file)));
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
        HunterTrace.watchers().forEach((id, area) -> source.sendSystemMessage(Component.literal("Area watch #" + id + ": " + area.describe(source.getServer()))));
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
