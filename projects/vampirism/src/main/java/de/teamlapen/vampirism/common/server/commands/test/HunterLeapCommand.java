package de.teamlapen.vampirism.common.server.commands.test;

import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import de.teamlapen.faction.common.server.commands.BasicCommand;
import de.teamlapen.vampirism.common.world.entity.ai.navigation.BlockProfiles;
import de.teamlapen.vampirism.common.world.entity.ai.navigation.HunterNodeEvaluator;
import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.PathNavigationRegion;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import java.util.Comparator;
import java.util.List;

public class HunterLeapCommand extends BasicCommand {

    private static final double REACH = 32.0D;
    private static final double HUNTER_RANGE = 48.0D;
    private static final int REGION_RADIUS = 40;

    public static ArgumentBuilder<CommandSourceStack, ?> register() {
        return Commands.literal("hunterLeap")
                .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                .executes(context -> explain(context.getSource()));
    }

    private static int explain(CommandSourceStack source) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        ServerLevel level = player.level();
        if (!(player.pick(REACH, 1.0F, false) instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) {
            source.sendFailure(Component.literal("Look at the block a hunter should land on"));
            return 0;
        }
        List<Hunter> hunters = level.getEntitiesOfClass(Hunter.class, player.getBoundingBox().inflate(HUNTER_RANGE));
        Hunter hunter = hunters.stream().min(Comparator.comparingDouble(player::distanceToSqr)).orElse(null);
        if (hunter == null || !(hunter.getNavigation().getNodeEvaluator() instanceof HunterNodeEvaluator evaluator)) {
            source.sendFailure(Component.literal("No hunter within " + (int) HUNTER_RANGE + " blocks"));
            return 0;
        }

        BlockPos target = hit.getBlockPos();
        BlockPos landing = BlockProfiles.at(level, target).isLowFloor() ? target : target.above();
        BlockPos takeoff = BlockPos.containing(player.getX(), player.getY() + 0.5D, player.getZ());
        PathNavigationRegion region = new PathNavigationRegion(level, takeoff.offset(-REGION_RADIUS, -REGION_RADIUS, -REGION_RADIUS), takeoff.offset(REGION_RADIUS, REGION_RADIUS, REGION_RADIUS));
        source.sendSystemMessage(Component.literal("Leap check for " + hunter.getName().getString() + " (" + (hunter.isRelaxed() ? "relaxed" : "alert") + "), from where you stand to the block you look at:"));
        for (String line : evaluator.explainLeap(region, hunter, takeoff, landing)) {
            source.sendSystemMessage(Component.literal(line));
        }
        return 1;
    }
}
