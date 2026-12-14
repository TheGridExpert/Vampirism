package de.teamlapen.vampirism.common.server.commands.test;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.DynamicCommandExceptionType;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import de.teamlapen.faction.common.server.commands.BasicCommand;
import de.teamlapen.vampirism.api.world.entity.hunter.IHunterVariant;
import de.teamlapen.vampirism.common.core.ModEntities;
import de.teamlapen.vampirism.common.core.ModRegistries;
import de.teamlapen.vampirism.common.server.commands.arguments.HunterSpecArgument;
import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import de.teamlapen.vampirism.common.world.entity.hunter.expression.HunterExpression;
import de.teamlapen.vampirism.common.world.entity.hunter.expression.HunterExpressions;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.IdentifierArgument;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import org.jspecify.annotations.Nullable;

import java.util.Collection;

public class HunterExpressionCommand extends BasicCommand {

    private static final SimpleCommandExceptionType UNKNOWN_VARIANT = new SimpleCommandExceptionType(Component.literal("Unknown hunter variant"));
    private static final DynamicCommandExceptionType UNKNOWN_EXPRESSION = new DynamicCommandExceptionType(id -> Component.literal("Unknown hunter expression '" + id + "'"));
    private static final SimpleCommandExceptionType FAILED = new SimpleCommandExceptionType(Component.translatable("commands.summon.failed"));
    private static final int DEFAULT_SECONDS = 15;
    private static final int TICKS_PER_SECOND = 20;

    public static ArgumentBuilder<CommandSourceStack, ?> register() {
        return Commands.literal("expression")
                .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                .then(Commands.literal("spawn")
                        .then(Commands.argument("expression", IdentifierArgument.id())
                                .suggests((context, builder) -> SharedSuggestionProvider.suggestResource(HunterExpressions.keys().stream().map(ResourceKey::identifier), builder))
                                .executes(context -> spawn(context.getSource(), expression(context), null))
                                .then(Commands.argument("variant", IdentifierArgument.id())
                                        .suggests((context, builder) -> HunterSpecArgument.suggestSkins(builder))
                                        .executes(context -> spawn(context.getSource(), expression(context), IdentifierArgument.getId(context, "variant"))))))
                .then(Commands.argument("hunters", EntityArgument.entities())
                        .then(Commands.literal("play")
                                .then(Commands.argument("expression", IdentifierArgument.id())
                                        .suggests((context, builder) -> SharedSuggestionProvider.suggestResource(HunterExpressions.keys().stream().map(ResourceKey::identifier), builder))
                                        .executes(context -> play(context.getSource(), EntityArgument.getEntities(context, "hunters"), expression(context)))))
                        .then(Commands.literal("mood")
                                .then(Commands.literal("clear")
                                        .executes(context -> mood(context.getSource(), EntityArgument.getEntities(context, "hunters"), null, 0)))
                                .then(Commands.argument("expression", IdentifierArgument.id())
                                        .suggests((context, builder) -> SharedSuggestionProvider.suggestResource(HunterExpressions.keys().stream().map(ResourceKey::identifier), builder))
                                        .executes(context -> mood(context.getSource(), EntityArgument.getEntities(context, "hunters"), expression(context), DEFAULT_SECONDS))
                                        .then(Commands.argument("seconds", IntegerArgumentType.integer(1, 3600))
                                                .executes(context -> mood(context.getSource(), EntityArgument.getEntities(context, "hunters"),
                                                        expression(context), IntegerArgumentType.getInteger(context, "seconds")))))));
    }

    private static ResourceKey<HunterExpression> expression(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        Identifier id = IdentifierArgument.getId(context, "expression");
        ResourceKey<HunterExpression> key = ResourceKey.create(HunterExpressions.REGISTRY_KEY, id);
        if (!HunterExpressions.keys().contains(key)) throw UNKNOWN_EXPRESSION.create(id);
        return key;
    }

    private static int spawn(CommandSourceStack source, ResourceKey<HunterExpression> expression, @Nullable Identifier variantId) throws CommandSyntaxException {
        Holder<IHunterVariant> variant = variantId == null
                ? ModRegistries.HUNTER_VARIANT.getRandom(source.getLevel().getRandom()).<Holder<IHunterVariant>>map(holder -> holder).orElseThrow(UNKNOWN_VARIANT::create)
                : ModRegistries.HUNTER_VARIANT.get(variantId).<Holder<IHunterVariant>>map(holder -> holder).orElseThrow(UNKNOWN_VARIANT::create);
        Hunter hunter = ModEntities.NEW_HUNTER.get().create(source.getLevel(), EntitySpawnReason.COMMAND);
        if (hunter == null) throw FAILED.create();
        hunter.setVariant(variant);
        HunterFaceCommand.spawnPreview(source, hunter);
        hunter.previewExpression(expression);
        boolean reaction = HunterExpressions.isReaction(expression);
        source.sendSuccess(() -> Component.literal((reaction ? "Replaying " : "Showing ") + expression.identifier() + " on " + variant.getRegisteredName()), false);
        return 1;
    }

    private static int play(CommandSourceStack source, Collection<? extends Entity> entities, ResourceKey<HunterExpression> expression) throws CommandSyntaxException {
        int count = 0;
        for (Entity entity : entities) {
            if (entity instanceof Hunter hunter) {
                hunter.playExpression(expression);
                count++;
            }
        }
        int played = count;
        source.sendSuccess(() -> Component.literal("Playing " + expression.identifier() + " on " + played + " hunter(s)"), false);
        return count;
    }

    private static int mood(CommandSourceStack source, Collection<? extends Entity> entities, @Nullable ResourceKey<HunterExpression> expression, int seconds) {
        int count = 0;
        for (Entity entity : entities) {
            if (entity instanceof Hunter hunter) {
                hunter.getGaze().forceExpression(expression, hunter.level().getGameTime() + (long) seconds * TICKS_PER_SECOND);
                count++;
            }
        }
        int changed = count;
        source.sendSuccess(() -> Component.literal(expression == null ? "Cleared the forced mood of " + changed + " hunter(s)"
                : "Forcing " + expression.identifier() + " on " + changed + " hunter(s) for " + seconds + "s"), false);
        return count;
    }
}
