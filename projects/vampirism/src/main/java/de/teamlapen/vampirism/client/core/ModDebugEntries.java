package de.teamlapen.vampirism.client.core;

import de.teamlapen.vampirism.api.util.VIdentifier;
import de.teamlapen.vampirism.common.util.Helper;
import de.teamlapen.vampirism.common.world.entity.player.vampire.VampireLeveling;
import de.teamlapen.vampirism.common.world.entity.player.vampire.VampirePlayer;
import de.teamlapen.vampirism.client.renderer.HunterGazeDebugRenderer;
import de.teamlapen.vampirism.client.renderer.HunterHearingDebugRenderer;
import de.teamlapen.vampirism.client.renderer.HunterInfoDebugRenderer;
import de.teamlapen.vampirism.client.renderer.HunterLookoutDebugRenderer;
import de.teamlapen.vampirism.client.renderer.HunterPathDebugRenderer;
import de.teamlapen.vampirism.client.renderer.HunterSquadDebugRenderer;
import de.teamlapen.vampirism.common.core.ModDebugSubscriptions;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.debug.DebugEntryNoop;
import net.minecraft.client.gui.components.debug.DebugScreenDisplayer;
import net.minecraft.client.gui.components.debug.DebugScreenEntry;
import net.minecraft.client.gui.components.debug.DebugScreenEntryStatus;
import net.minecraft.client.gui.components.debug.DebugScreenProfile;
import de.teamlapen.vampirism.common.world.entity.ai.navigation.BlockProfile;
import de.teamlapen.vampirism.common.world.entity.ai.navigation.BlockProfiles;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.neoforge.client.event.AddDebugSubscriptionFlagsEvent;
import net.neoforged.neoforge.client.event.RegisterDebugEntriesEvent;
import net.neoforged.neoforge.client.event.RegisterDebugRenderersEvent;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Locale;

public class ModDebugEntries {

    public static final Identifier PASSIVE_LEVELING = VIdentifier.mod("passive_leveling");
    public static final Identifier HUNTER_SQUADS = VIdentifier.mod("hunter_squads");
    public static final Identifier HUNTER_LOOKOUTS = VIdentifier.mod("hunter_lookouts");
    public static final Identifier HUNTER_INFO = VIdentifier.mod("hunter_info");
    public static final Identifier HUNTER_PATHS = VIdentifier.mod("hunter_paths");
    public static final Identifier HUNTER_GAZE = VIdentifier.mod("hunter_gaze");
    public static final Identifier HUNTER_HEARING = VIdentifier.mod("hunter_hearing");
    public static final Identifier HUNTER_BLOCK = VIdentifier.mod("hunter_block");

    public static void registerDebugEntries(RegisterDebugEntriesEvent event) {
        event.register(PASSIVE_LEVELING, new PassiveLevelingEntry());
        event.includeInProfile(PASSIVE_LEVELING, DebugScreenProfile.DEFAULT, DebugScreenEntryStatus.NEVER);
        event.register(HUNTER_SQUADS, new DebugEntryNoop());
        event.register(HUNTER_LOOKOUTS, new DebugEntryNoop());
        event.register(HUNTER_INFO, new DebugEntryNoop());
        event.register(HUNTER_PATHS, new DebugEntryNoop());
        event.register(HUNTER_GAZE, new DebugEntryNoop());
        event.register(HUNTER_HEARING, new DebugEntryNoop());
        event.register(HUNTER_BLOCK, new HunterBlockEntry());
    }

    public static void registerDebugRenderers(RegisterDebugRenderersEvent event) {
        if (isEnabled(HUNTER_SQUADS)) {
            event.register(HunterSquadDebugRenderer::new);
        }
        if (isEnabled(HUNTER_LOOKOUTS)) {
            event.register(_ -> new HunterLookoutDebugRenderer());
        }
        if (isEnabled(HUNTER_INFO)) {
            event.register(_ -> new HunterInfoDebugRenderer());
        }
        if (isEnabled(HUNTER_PATHS)) {
            event.register(_ -> new HunterPathDebugRenderer());
        }
        if (isEnabled(HUNTER_GAZE)) {
            event.register(_ -> new HunterGazeDebugRenderer());
        }
        if (isEnabled(HUNTER_HEARING)) {
            event.register(HunterHearingDebugRenderer::new);
        }
    }

    public static void addDebugSubscriptionFlags(AddDebugSubscriptionFlagsEvent event) {
        event.addFlag(ModDebugSubscriptions.HUNTER_SQUADS, isEnabled(HUNTER_SQUADS));
        event.addFlag(ModDebugSubscriptions.HUNTER_LOOKOUTS, isEnabled(HUNTER_LOOKOUTS));
        event.addFlag(ModDebugSubscriptions.HUNTER_INFO, isEnabled(HUNTER_INFO));
        event.addFlag(ModDebugSubscriptions.HUNTER_PATHS, isEnabled(HUNTER_PATHS));
        event.addFlag(ModDebugSubscriptions.HUNTER_GAZE, isEnabled(HUNTER_GAZE));
        event.addFlag(ModDebugSubscriptions.HUNTER_HEARING, isEnabled(HUNTER_HEARING));
    }

    private static boolean isEnabled(Identifier entry) {
        return Minecraft.getInstance().debugEntries.isCurrentlyEnabled(entry);
    }

    private static class HunterBlockEntry implements DebugScreenEntry {

        @Override
        public void display(@NonNull DebugScreenDisplayer displayer, @Nullable Level serverOrClientLevel, @Nullable LevelChunk clientChunk, @Nullable LevelChunk serverChunk) {
            Minecraft minecraft = Minecraft.getInstance();
            Level level = serverOrClientLevel != null ? serverOrClientLevel : minecraft.level;
            if (level == null || !(minecraft.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) return;

            BlockPos pos = hit.getBlockPos();
            BlockProfile profile = BlockProfiles.at(level, pos);
            List<String> flags = profile.flagNames();
            displayer.addLine(String.format(Locale.ROOT, "Hunter block: %s | floor %.3f, bottom %.3f | support %.0f%%, cover %.0f%%",
                    profile.shapeName(), profile.floor(), profile.bottom(), profile.support() * 100.0F, profile.coverage() * 100.0F));
            displayer.addLine(String.format(Locale.ROOT, "Flags: %s | hazard %s | fall x%.2f, damage x%.2f",
                    flags.isEmpty() ? "none" : String.join(", ", flags), BlockProfiles.hazardOf(level, pos).name().toLowerCase(Locale.ROOT),
                    profile.fallDistanceMultiplier(), profile.fallDamageMultiplier()));
            displayer.addLine(String.format(Locale.ROOT, "Friction %.3f, speed %.2f, jump %.2f | cache: %s",
                    profile.friction(), profile.speedFactor(), profile.jumpFactor(), profile.isStatic() ? "by state" : "by position (" + profile.volatilityName() + ")"));
            String heights = profile.describeHeights();
            if (heights != null) displayer.addLine("Heights, top/bottom in 16ths: " + heights);
        }
    }

    private static class PassiveLevelingEntry implements DebugScreenEntry {

        @Override
        public void display(@NonNull DebugScreenDisplayer displayer, @Nullable Level serverOrClientLevel, @Nullable LevelChunk clientChunk, @Nullable LevelChunk serverChunk) {
            Player player = Minecraft.getInstance().player;
            if (player == null || !Helper.isVampire(player)) return;

            VampirePlayer vampire = VampirePlayer.get(player);
            if (!VampireLeveling.canLevelPassively(vampire.getLevel())) {
                displayer.addLine("Passive leveling: unavailable");
                return;
            }
            displayer.addLine("Passive leveling: " + vampire.getPassiveLevelBlood() + " / " + VampireLeveling.getPassiveLevelingBlood(vampire.getLevel() + 1) + " blood");
        }
    }
}