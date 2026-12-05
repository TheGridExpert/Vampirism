package de.teamlapen.vampirism.data.provider.tags;

import de.teamlapen.vampirism.REFERENCE;
import de.teamlapen.vampirism.common.tags.ModGameEventTags;
import de.teamlapen.vampirism.data.provider.ModDataMapProvider;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.PackOutput;
import net.minecraft.data.tags.KeyTagProvider;
import net.minecraft.world.level.gameevent.GameEvent;
import org.jetbrains.annotations.NotNull;

import java.util.concurrent.CompletableFuture;

public class ModGameEventTagsProvider extends KeyTagProvider<GameEvent> {

    public ModGameEventTagsProvider(PackOutput output, CompletableFuture<HolderLookup.Provider> lookupProvider) {
        super(output, Registries.GAME_EVENT, lookupProvider, REFERENCE.MODID);
    }

    @Override
    protected void addTags(HolderLookup.@NotNull Provider holderProvider) {
        this.tag(ModGameEventTags.DARK_STALKER_IGNORE).add(GameEvent.STEP.key(), GameEvent.HIT_GROUND.key());
        var hearable = this.tag(ModGameEventTags.HUNTER_HEARABLE);
        ModDataMapProvider.hunterHearingDefaults().keySet().stream()
                .filter(event -> !event.is(GameEvent.EXPLODE.key()))
                .forEach(event -> hearable.add(event.unwrapKey().orElseThrow()));
    }
}
