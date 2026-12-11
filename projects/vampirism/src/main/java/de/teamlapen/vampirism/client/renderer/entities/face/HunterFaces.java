package de.teamlapen.vampirism.client.renderer.entities.face;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.datafixers.util.Either;
import com.mojang.serialization.JsonOps;
import de.teamlapen.vampirism.api.util.VIdentifier;
import de.teamlapen.vampirism.client.renderer.entities.face.HunterFaceDefinition.EyeDefinition;
import de.teamlapen.vampirism.client.renderer.entities.face.HunterFaceDefinition.Pixel;
import de.teamlapen.vampirism.client.renderer.entities.face.HunterFaceDefinition.PixelRect;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.ARGB;
import net.minecraft.util.Unit;
import net.minecraft.util.profiling.ProfilerFiller;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.AddClientReloadListenersEvent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

public class HunterFaces extends SimplePreparableReloadListener<Map<Identifier, HunterFace>> {

    public static final Identifier ID = VIdentifier.mod("hunter_faces");
    private static final Logger LOGGER = LogManager.getLogger();
    private static final String SKIN_ROOT = "textures/entity/";
    private static final List<String> SKIN_FOLDERS = List.of("hunter", "advanced");
    private static final String JSON = ".json";
    private static final String PNG = ".png";
    private static final String INHERIT = "inherit";
    private static final int OPAQUE_ALPHA = 26;
    private static final float DEFAULT_DEPTH_SHARE = 0.5F;
    private static final int SPRITE_ROWS = 3;

    private Map<Identifier, HunterFace> faces = Map.of();

    @SubscribeEvent
    public void register(AddClientReloadListenersEvent event) {
        event.addListener(ID, this);
    }

    public @Nullable HunterFace get(Identifier skinTexture) {
        return this.faces.get(skinTexture);
    }

    @Override
    protected Map<Identifier, HunterFace> prepare(ResourceManager manager, ProfilerFiller profiler) {
        Map<Identifier, JsonObject> raw = new HashMap<>();
        for (String folder : SKIN_FOLDERS) {
            for (Map.Entry<Identifier, Resource> entry : FileToIdConverter.json(SKIN_ROOT + folder).listMatchingResources(manager).entrySet()) {
                Identifier id = entry.getKey();
                try (Reader reader = entry.getValue().openAsReader()) {
                    JsonElement json = JsonParser.parseReader(reader);
                    if (json.isJsonObject()) {
                        raw.put(id, json.getAsJsonObject());
                    } else {
                        LOGGER.warn("Hunter face {} is not a JSON object", id);
                    }
                } catch (IOException | JsonParseException e) {
                    LOGGER.warn("Failed to read hunter face {}: {}", id, e.getMessage());
                }
            }
        }

        Map<Identifier, HunterFace> result = new HashMap<>();
        for (Identifier id : raw.keySet()) {
            Identifier texture = id.withPath(path -> path.substring(0, path.length() - JSON.length()) + PNG);
            Optional<Resource> skin = manager.getResource(texture);
            if (skin.isEmpty()) continue;
            JsonObject merged = resolve(id, raw, new HashSet<>());
            if (merged == null) continue;
            Optional<HunterFaceDefinition> definition = HunterFaceDefinition.CODEC.parse(JsonOps.INSTANCE, merged)
                    .resultOrPartial(error -> LOGGER.warn("Invalid hunter face {}: {}", id, error));
            if (definition.isEmpty()) continue;
            try (InputStream stream = skin.get().open(); NativeImage image = NativeImage.read(stream)) {
                build(id, definition.get(), texture, image).ifPresent(face -> result.put(texture, face));
            } catch (IOException e) {
                LOGGER.warn("Failed to read texture {}: {}", texture, e.getMessage());
            }
        }
        return result;
    }

    @Override
    protected void apply(Map<Identifier, HunterFace> prepared, ResourceManager manager, ProfilerFiller profiler) {
        this.faces = Map.copyOf(prepared);
    }

    private static @Nullable JsonObject resolve(Identifier id, Map<Identifier, JsonObject> raw, Set<Identifier> visiting) {
        JsonObject own = raw.get(id);
        if (own == null) {
            LOGGER.warn("Hunter face {} inherits from a missing face", id);
            return null;
        }
        if (!visiting.add(id)) {
            LOGGER.warn("Hunter face {} inherits from itself", id);
            return null;
        }
        JsonObject result = own.deepCopy();
        JsonElement inherit = result.remove(INHERIT);
        if (inherit != null) {
            Identifier parentId = inherit.isJsonPrimitive() ? parentId(id, inherit.getAsString()) : null;
            if (parentId == null) {
                LOGGER.warn("Hunter face {} has an invalid \"{}\"", id, INHERIT);
                return null;
            }
            JsonObject parent = resolve(parentId, raw, visiting);
            if (parent == null) return null;
            result = merge(parent, result);
        }
        visiting.remove(id);
        return withoutNulls(result);
    }

    private static @Nullable Identifier parentId(Identifier id, String value) {
        Identifier parent = value.indexOf(':') >= 0 ? Identifier.tryParse(value) : Identifier.tryBuild(id.getNamespace(), value);
        if (parent == null) return null;
        String folder = parent.getPath().indexOf('/') >= 0 ? SKIN_ROOT : id.getPath().substring(0, id.getPath().lastIndexOf('/') + 1);
        return parent.withPath(folder + parent.getPath() + JSON);
    }

    private static JsonObject merge(JsonObject base, JsonObject override) {
        JsonObject result = base.deepCopy();
        for (Map.Entry<String, JsonElement> entry : override.entrySet()) {
            JsonElement current = result.get(entry.getKey());
            JsonElement value = entry.getValue();
            if (current != null && current.isJsonObject() && value.isJsonObject()) {
                result.add(entry.getKey(), merge(current.getAsJsonObject(), value.getAsJsonObject()));
            } else {
                result.add(entry.getKey(), value.deepCopy());
            }
        }
        return result;
    }

    private static JsonObject withoutNulls(JsonObject object) {
        JsonObject result = new JsonObject();
        for (Map.Entry<String, JsonElement> entry : object.entrySet()) {
            JsonElement value = entry.getValue();
            if (value.isJsonNull()) continue;
            result.add(entry.getKey(), value.isJsonObject() ? withoutNulls(value.getAsJsonObject()) : value);
        }
        return result;
    }

    private static Optional<HunterFace> build(Identifier id, HunterFaceDefinition definition, Identifier texture, NativeImage image) {
        Optional<Either<Unit, EyeDefinition>> right = definition.right();
        Optional<Either<Unit, EyeDefinition>> left = definition.left();
        if (isMirror(right) && isMirror(left)) {
            LOGGER.warn("Hunter face {}: both eyes are \"{}\"", id, HunterFaceDefinition.MIRROR);
            return Optional.empty();
        }

        HunterFace.Eye rightEye = null;
        HunterFace.Eye leftEye = null;
        if (right.isPresent() && right.get().right().isPresent()) {
            EyeDefinition eye = right.get().right().get();
            String error = validate(eye, image);
            if (error != null) {
                LOGGER.warn("Hunter face {}: right eye {}", id, error);
                return Optional.empty();
            }
            rightEye = toEye(eye, image);
        }
        if (left.isPresent() && left.get().right().isPresent()) {
            EyeDefinition eye = left.get().right().get();
            String error = validate(eye, image);
            if (error != null) {
                LOGGER.warn("Hunter face {}: left eye {}", id, error);
                return Optional.empty();
            }
            leftEye = toEye(eye, image);
        }
        if (isMirror(right)) {
            if (leftEye == null) {
                LOGGER.warn("Hunter face {}: right eye mirrors a missing left eye", id);
                return Optional.empty();
            }
            rightEye = leftEye.mirrored();
        }
        if (isMirror(left)) {
            if (rightEye == null) {
                LOGGER.warn("Hunter face {}: left eye mirrors a missing right eye", id);
                return Optional.empty();
            }
            leftEye = rightEye.mirrored();
        }
        return Optional.of(new HunterFace(texture, image.getWidth(), image.getHeight(), rightEye, leftEye));
    }

    private static boolean isMirror(Optional<Either<Unit, EyeDefinition>> eye) {
        return eye.isPresent() && eye.get().left().isPresent();
    }

    private static HunterFace.Eye toEye(EyeDefinition definition, NativeImage image) {
        PixelRect rect = definition.rect();
        Pixel anchor = definition.anchor();
        boolean[] white = new boolean[rect.width() * rect.height()];
        for (int row = 0; row < rect.height(); row++) {
            for (int column = 0; column < rect.width(); column++) {
                int pixel = image.getPixel(anchor.x() + column, anchor.y() + rect.height() + row);
                white[row * rect.width() + column] = ARGB.alpha(pixel) >= OPAQUE_ALPHA;
            }
        }
        HunterFaceDefinition.PupilDefinition pupil = definition.pupil();
        float depth = definition.depth().orElse(rect.width() * DEFAULT_DEPTH_SHARE);
        return new HunterFace.Eye(rect, anchor, pupil.uv(), pupil.size(), pupil.scale(), depth, false, white);
    }

    private static @Nullable String validate(EyeDefinition eye, NativeImage image) {
        int textureWidth = image.getWidth();
        int textureHeight = image.getHeight();
        PixelRect rect = eye.rect();
        if (rect.width() < 1 || rect.height() < 1 || rect.x() < 0 || rect.y() < 0 || rect.x() + rect.width() > HunterFace.FACE_SIZE || rect.y() + rect.height() > HunterFace.FACE_SIZE) {
            return "rect is outside the 8x8 face";
        }
        Pixel size = eye.pupil().size();
        if (size.x() < 1 || size.y() < 1 || size.x() > rect.width() || size.y() > rect.height()) {
            return "pupil is empty or larger than the eye";
        }
        if (eye.pupil().scale() <= 0.0F) {
            return "pupil scale is not positive";
        }
        if (eye.depth().isPresent() && eye.depth().get() <= 0.0F) {
            return "depth is not positive";
        }
        Pixel anchor = eye.anchor();
        if (anchor.x() < 0 || anchor.y() < 0 || anchor.x() + rect.width() > textureWidth || anchor.y() + SPRITE_ROWS * rect.height() > textureHeight) {
            return "eye sprites at the anchor are outside the texture";
        }
        Pixel uv = eye.pupil().uv();
        if (uv.x() < 0 || uv.y() < 0 || uv.x() + size.x() > textureWidth || uv.y() + size.y() > textureHeight) {
            return "pupil sprite is outside the texture";
        }
        if (isEmpty(image, anchor.x(), anchor.y() + rect.height(), rect.width(), rect.height())) {
            return "eye white sprite is transparent, the skin may have changed";
        }
        if (isEmpty(image, uv.x(), uv.y(), size.x(), size.y())) {
            return "pupil sprite is transparent, the skin may have changed";
        }
        return null;
    }

    private static boolean isEmpty(NativeImage image, int x, int y, int width, int height) {
        for (int row = 0; row < height; row++) {
            for (int column = 0; column < width; column++) {
                if (ARGB.alpha(image.getPixel(x + column, y + row)) >= OPAQUE_ALPHA) return false;
            }
        }
        return true;
    }
}
