package de.teamlapen.vampirism.client.renderer;

import de.teamlapen.vampirism.util.NumericalSort;
import it.unimi.dsi.fastutil.objects.Object2ObjectLinkedOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

import java.util.Collection;
import java.util.stream.Collectors;

public class TextureLoader {

    public static Collection<Identifier> loadTexturesIn(String path) {
        return Minecraft.getInstance().getResourceManager().listResources(path, s -> s.getPath().endsWith(".png")).keySet().stream().sorted(NumericalSort.INSTANCE).toList();
    }

    public static Object2ObjectLinkedOpenHashMap<Identifier, Identifier> mapTexturesInById(String path) {
        var textures = loadTexturesIn(path);

        return textures.stream().collect(Collectors.toMap(x -> x.withPath(TextureLoader::lastSegment), x -> x,(_, b) -> b, Object2ObjectLinkedOpenHashMap::new));
    }

    private static String lastSegment(String path) {
        String[] split = path.split("/");
        if (split.length == 0) return "";
        var last = split[split.length - 1];
        int i = last.lastIndexOf('.');
        return i == -1 ? last : last.substring(0, i);
    }
}
