package de.teamlapen.vampirism.common.server.commands.test;

import com.mojang.brigadier.builder.ArgumentBuilder;
import de.teamlapen.faction.common.server.commands.BasicCommand;
import de.teamlapen.vampirism.common.world.entity.ai.navigation.BlockProfiles;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

public class HunterBlockProfilesCommand extends BasicCommand {

    private static final String FILE = "debug/vampirism_hunter_block_profiles.csv";

    public static ArgumentBuilder<CommandSourceStack, ?> register() {
        return Commands.literal("hunterBlockProfiles")
                .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                .executes(context -> dump(context.getSource()));
    }

    private static int dump(CommandSourceStack source) {
        Path file = source.getServer().getServerDirectory().resolve(FILE);
        try {
            int count = BlockProfiles.dump(file);
            List<String> problems = BlockProfiles.selfCheck();
            problems.forEach(problem -> source.sendSystemMessage(Component.literal(problem)));
            source.sendSuccess(() -> Component.literal("Wrote " + count + " block state profiles to " + file.toAbsolutePath() + ", " + problems.size() + " self-check mismatches"), false);
            return count;
        } catch (IOException e) {
            source.sendFailure(Component.literal("Could not write " + file + ": " + e.getMessage()));
            return 0;
        }
    }
}
