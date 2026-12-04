package de.teamlapen.vampirism.client.core;

import de.teamlapen.vampirism.api.util.VIdentifier;
import de.teamlapen.vampirism.common.util.Helper;
import de.teamlapen.vampirism.common.world.entity.player.vampire.VampireLeveling;
import de.teamlapen.vampirism.common.world.entity.player.vampire.VampirePlayer;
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
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.neoforge.client.event.AddDebugSubscriptionFlagsEvent;
import net.neoforged.neoforge.client.event.RegisterDebugEntriesEvent;
import net.neoforged.neoforge.client.event.RegisterDebugRenderersEvent;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

public class ModDebugEntries {

    public static final Identifier PASSIVE_LEVELING = VIdentifier.mod("passive_leveling");
    public static final Identifier HUNTER_SQUADS = VIdentifier.mod("hunter_squads");
    public static final Identifier HUNTER_LOOKOUTS = VIdentifier.mod("hunter_lookouts");
    public static final Identifier HUNTER_INFO = VIdentifier.mod("hunter_info");
    public static final Identifier HUNTER_PATHS = VIdentifier.mod("hunter_paths");

    public static void registerDebugEntries(RegisterDebugEntriesEvent event) {
        event.register(PASSIVE_LEVELING, new PassiveLevelingEntry());
        event.includeInProfile(PASSIVE_LEVELING, DebugScreenProfile.DEFAULT, DebugScreenEntryStatus.NEVER);
        event.register(HUNTER_SQUADS, new DebugEntryNoop());
        event.register(HUNTER_LOOKOUTS, new DebugEntryNoop());
        event.register(HUNTER_INFO, new DebugEntryNoop());
        event.register(HUNTER_PATHS, new DebugEntryNoop());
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
    }

    public static void addDebugSubscriptionFlags(AddDebugSubscriptionFlagsEvent event) {
        event.addFlag(ModDebugSubscriptions.HUNTER_SQUADS, isEnabled(HUNTER_SQUADS));
        event.addFlag(ModDebugSubscriptions.HUNTER_LOOKOUTS, isEnabled(HUNTER_LOOKOUTS));
        event.addFlag(ModDebugSubscriptions.HUNTER_INFO, isEnabled(HUNTER_INFO));
        event.addFlag(ModDebugSubscriptions.HUNTER_PATHS, isEnabled(HUNTER_PATHS));
    }

    private static boolean isEnabled(Identifier entry) {
        return Minecraft.getInstance().debugEntries.isCurrentlyEnabled(entry);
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