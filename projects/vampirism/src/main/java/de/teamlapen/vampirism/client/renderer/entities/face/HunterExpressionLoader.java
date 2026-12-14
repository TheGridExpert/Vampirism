package de.teamlapen.vampirism.client.renderer.entities.face;

import de.teamlapen.vampirism.api.util.VIdentifier;
import de.teamlapen.vampirism.common.world.entity.hunter.expression.HunterExpression;
import de.teamlapen.vampirism.common.world.entity.hunter.expression.HunterExpressions;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.AddClientReloadListenersEvent;

import java.util.Map;

public class HunterExpressionLoader extends SimpleJsonResourceReloadListener<HunterExpression> {

    private static final Identifier ID = VIdentifier.mod("hunter_expressions");

    public HunterExpressionLoader() {
        super(HunterExpression.CODEC, FileToIdConverter.json(HunterExpressions.FOLDER));
    }

    @SubscribeEvent
    public void register(AddClientReloadListenersEvent event) {
        event.addListener(ID, this);
    }

    @Override
    protected void apply(Map<Identifier, HunterExpression> prepared, ResourceManager manager, ProfilerFiller profiler) {
        HunterExpressions.set(prepared);
    }
}
