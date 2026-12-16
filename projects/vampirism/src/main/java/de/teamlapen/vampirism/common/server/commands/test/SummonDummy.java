package de.teamlapen.vampirism.common.server.commands.test;

import com.mojang.brigadier.builder.ArgumentBuilder;
import de.teamlapen.faction.common.server.commands.BasicCommand;
import de.teamlapen.vampirism.common.core.ModEntities;
import de.teamlapen.vampirism.common.world.entity.hunter.TrainingDummyHunterEntity;
import de.teamlapen.vampirism.common.world.entity.vampire.TrainingDummyVampireEntity;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import org.jetbrains.annotations.NotNull;


public class SummonDummy extends BasicCommand {

    public static ArgumentBuilder<CommandSourceStack, ?> register() {
        return Commands.literal("summonDummy")
                .requires(Commands.hasPermission(Commands.LEVEL_ADMINS))
                .then(Commands.literal("vampire").executes(context -> summon(context.getSource().getPlayerOrException(), true)))
                .then(Commands.literal("hunter").executes(context -> summon(context.getSource().getPlayerOrException(), false)));
    }

    @SuppressWarnings("SameReturnValue")
    private static int summon(@NotNull ServerPlayer p, boolean b) {
        Mob t = b ? new TrainingDummyVampireEntity(ModEntities.VAMPIRE.get(), p.level()) : new TrainingDummyHunterEntity(ModEntities.HUNTER.get(), p.level());
        t.copyPosition(p);
        p.level().addFreshEntity(t);
        return 0;
    }
}
