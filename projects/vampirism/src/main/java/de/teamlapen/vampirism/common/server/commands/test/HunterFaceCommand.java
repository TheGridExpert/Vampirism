package de.teamlapen.vampirism.common.server.commands.test;

import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import de.teamlapen.faction.common.server.commands.BasicCommand;
import de.teamlapen.vampirism.api.world.entity.hunter.IHunterVariant;
import de.teamlapen.vampirism.common.core.ModEntities;
import de.teamlapen.vampirism.common.core.ModRegistries;
import de.teamlapen.vampirism.common.server.commands.arguments.HunterSpecArgument;
import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.IdentifierArgument;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.phys.Vec3;

public class HunterFaceCommand extends BasicCommand {

    private static final SimpleCommandExceptionType UNKNOWN_VARIANT = new SimpleCommandExceptionType(Component.literal("Unknown hunter variant"));
    private static final SimpleCommandExceptionType FAILED = new SimpleCommandExceptionType(Component.translatable("commands.summon.failed"));
    private static final double DISTANCE = 2.0D;

    public static ArgumentBuilder<CommandSourceStack, ?> register() {
        return Commands.literal("hunterFace")
                .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                .then(Commands.argument("variant", IdentifierArgument.id())
                        .suggests((context, builder) -> HunterSpecArgument.suggestSkins(builder))
                        .executes(context -> preview(context.getSource(), IdentifierArgument.getId(context, "variant"))));
    }

    private static int preview(CommandSourceStack source, Identifier id) throws CommandSyntaxException {
        Holder<IHunterVariant> variant = ModRegistries.HUNTER_VARIANT.get(id).<Holder<IHunterVariant>>map(holder -> holder).orElseThrow(UNKNOWN_VARIANT::create);
        ServerPlayer player = source.getPlayerOrException();
        ServerLevel level = source.getLevel();
        Hunter hunter = ModEntities.NEW_HUNTER.get().create(level, EntitySpawnReason.COMMAND);
        if (hunter == null) throw FAILED.create();

        Vec3 look = player.getLookAngle().multiply(1.0D, 0.0D, 1.0D);
        Vec3 forward = look.lengthSqr() < 1.0E-6D ? new Vec3(0.0D, 0.0D, 1.0D) : look.normalize();
        Vec3 position = player.position().add(forward.scale(DISTANCE));
        float yaw = player.getYRot() + 180.0F;
        hunter.snapTo(position.x, position.y, position.z, yaw, 0.0F);
        hunter.setYHeadRot(yaw);
        hunter.setYBodyRot(yaw);
        hunter.setVariant(variant);
        hunter.setPersistenceRequired();
        hunter.startFacePreview();
        level.addFreshEntity(hunter);
        source.sendSuccess(() -> Component.literal("Previewing the face of " + id), false);
        return 1;
    }
}
