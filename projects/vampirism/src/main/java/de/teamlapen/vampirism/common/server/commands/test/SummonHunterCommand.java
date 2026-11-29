package de.teamlapen.vampirism.common.server.commands.test;

import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import de.teamlapen.faction.common.server.commands.BasicCommand;
import de.teamlapen.vampirism.REFERENCE;
import de.teamlapen.vampirism.common.core.ModEntities;
import de.teamlapen.vampirism.common.server.commands.arguments.HunterSpec;
import de.teamlapen.vampirism.common.server.commands.arguments.HunterSpecArgument;
import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import de.teamlapen.vampirism.common.world.entity.hunter.HunterSpawnOverrides;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.Vec3Argument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

public class SummonHunterCommand extends BasicCommand {

    private static final SimpleCommandExceptionType ERROR_FAILED = new SimpleCommandExceptionType(Component.translatable("commands.summon.failed"));
    private static final SimpleCommandExceptionType INVALID_POSITION = new SimpleCommandExceptionType(Component.translatable("commands.summon.invalidPosition"));

    public static ArgumentBuilder<CommandSourceStack, ?> register() {
        return Commands.literal("summonHunter")
                .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                .executes(context -> summon(context.getSource(), HunterSpawnOverrides.NONE, context.getSource().getPosition()))
                .then(Commands.argument("properties", HunterSpecArgument.hunterSpec())
                        .executes(context -> summon(context.getSource(), HunterSpecArgument.getHunterSpec(context, "properties"), context.getSource().getPosition()))
                        .then(Commands.argument("pos", Vec3Argument.vec3())
                                .executes(context -> summon(context.getSource(), HunterSpecArgument.getHunterSpec(context, "properties"), Vec3Argument.getVec3(context, "pos")))));
    }

    private static int summon(CommandSourceStack source, HunterSpec spec, Vec3 pos) throws CommandSyntaxException {
        return summon(source, spec.roll(source.getLevel().getRandom()), pos);
    }

    private static int summon(CommandSourceStack source, HunterSpawnOverrides overrides, Vec3 pos) throws CommandSyntaxException {
        if (!Level.isInSpawnableBounds(BlockPos.containing(pos))) throw INVALID_POSITION.create();

        ServerLevel level = source.getLevel();
        boolean lord = overrides.factionLevel().orElse(0) > REFERENCE.HIGHEST_HUNTER_LEVEL;
        EntityType<? extends Hunter> type = lord ? ModEntities.ADVANCED_HUNTER_NEW.get() : ModEntities.NEW_HUNTER.get();
        Hunter hunter = type.create(level, EntitySpawnReason.COMMAND);
        if (hunter == null) throw ERROR_FAILED.create();

        hunter.snapTo(pos.x, pos.y, pos.z, level.getRandom().nextFloat() * 360.0F, 0.0F);
        hunter.finalizeSpawn(level, level.getCurrentDifficultyAt(hunter.blockPosition()), EntitySpawnReason.COMMAND, null, overrides);
        level.addFreshEntityWithPassengers(hunter);
        source.sendSuccess(() -> Component.translatable("commands.summon.success", hunter.getDisplayName()), true);
        return 1;
    }
}
