package de.teamlapen.vampirism.data.provider;

import de.teamlapen.vampirism.common.world.entity.hunter.expression.HunterExpression;
import de.teamlapen.vampirism.common.world.entity.hunter.expression.HunterExpressions;
import net.minecraft.data.CachedOutput;
import net.minecraft.data.DataProvider;
import net.minecraft.data.PackOutput;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

public class ModHunterExpressionProvider implements DataProvider {

    private final PackOutput.PathProvider paths;

    public ModHunterExpressionProvider(PackOutput output) {
        this.paths = output.createPathProvider(PackOutput.Target.RESOURCE_PACK, HunterExpressions.FOLDER);
    }

    @Override
    public CompletableFuture<?> run(CachedOutput cache) {
        List<CompletableFuture<?>> saves = new ArrayList<>();
        HunterExpressions.bootstrap((key, expression) -> saves.add(DataProvider.saveStable(cache, HunterExpression.CODEC, expression, this.paths.json(key.identifier()))));
        return CompletableFuture.allOf(saves.toArray(CompletableFuture[]::new));
    }

    @Override
    public String getName() {
        return "Hunter expressions";
    }
}
