package de.teamlapen.vampirism.common.world.entity.hunter.expression;

import de.teamlapen.vampirism.api.util.VIdentifier;
import de.teamlapen.vampirism.common.world.entity.hunter.expression.HunterExpression.Kind;
import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

public final class HunterExpressions {

    public static final String FOLDER = "hunter_expressions";
    public static final ResourceKey<Registry<HunterExpression>> REGISTRY_KEY = ResourceKey.createRegistryKey(VIdentifier.mod("hunter_expression"));

    private static final Map<ResourceKey<HunterExpression>, HunterExpression> DEFAULTS = Util.make(new LinkedHashMap<>(), map -> bootstrap(map::put));
    private static volatile Map<Identifier, HunterExpression> loaded = Map.of();

    public static final ResourceKey<HunterExpression> CALM = createKey("calm");
    public static final ResourceKey<HunterExpression> AIM = createKey("aim");
    public static final ResourceKey<HunterExpression> SPYGLASS = createKey("spyglass");
    public static final ResourceKey<HunterExpression> SUSPICIOUS = createKey("suspicious");
    public static final ResourceKey<HunterExpression> UNEASY = createKey("uneasy");
    public static final ResourceKey<HunterExpression> ATTENTIVE = createKey("attentive");
    public static final ResourceKey<HunterExpression> FOCUSED = createKey("focused");
    public static final ResourceKey<HunterExpression> AFRAID = createKey("afraid");
    public static final ResourceKey<HunterExpression> WEARY = createKey("weary");
    public static final ResourceKey<HunterExpression> TIRED = createKey("tired");
    public static final ResourceKey<HunterExpression> PENSIVE = createKey("pensive");
    public static final ResourceKey<HunterExpression> SIDE_EYE = createKey("side_eye");
    public static final ResourceKey<HunterExpression> BASHFUL = createKey("bashful");
    public static final ResourceKey<HunterExpression> IRRITATED = createKey("irritated");
    public static final ResourceKey<HunterExpression> FLUTTER = createKey("flutter");
    public static final ResourceKey<HunterExpression> SURPRISED = createKey("surprised");
    public static final ResourceKey<HunterExpression> SHOCKED = createKey("shocked");
    public static final ResourceKey<HunterExpression> PAIN = createKey("pain");
    public static final ResourceKey<HunterExpression> EYE_ROLL = createKey("eye_roll");
    public static final ResourceKey<HunterExpression> WINK = createKey("wink");

    private static ResourceKey<HunterExpression> createKey(String name) {
        return ResourceKey.create(REGISTRY_KEY, VIdentifier.mod(name));
    }

    public static void bootstrap(Context context) {
        context.register(CALM, HunterExpression.builder(Kind.BASE, -100)
                .both(0.12F, 0.05F)
                .build());

        context.register(SUSPICIOUS, HunterExpression.builder(Kind.MOOD, 100)
                .fade(8, 12)
                .both(0.22F, 0.35F)
                .pupil(0.9F)
                .blink(0.6F)
                .saccades(0.4F)
                .build());
        context.register(UNEASY, HunterExpression.builder(Kind.MOOD, 100)
                .fade(10, 15)
                .both(0.15F, 0.2F)
                .blink(1.6F)
                .build());
        context.register(ATTENTIVE, HunterExpression.builder(Kind.MOOD, 100)
                .fade(6, 10)
                .both(0.0F, 0.0F)
                .wide(1.0F)
                .pupil(1.05F)
                .blink(0.8F)
                .build());
        context.register(FOCUSED, HunterExpression.builder(Kind.MOOD, 100)
                .fade(6, 10)
                .both(0.2F, 0.2F)
                .pupil(0.9F)
                .blink(0.5F)
                .saccades(0.6F)
                .build());
        context.register(AFRAID, HunterExpression.builder(Kind.MOOD, 100)
                .fade(6, 20)
                .both(0.0F, 0.12F)
                .wide(1.0F)
                .pupil(1.25F)
                .blink(1.4F)
                .saccades(1.8F)
                .build());
        context.register(WEARY, HunterExpression.builder(Kind.MOOD, 100)
                .fade(30, 30)
                .both(0.3F, 0.12F)
                .pupil(0.95F)
                .blink(1.3F)
                .saccades(0.7F)
                .build());
        context.register(TIRED, HunterExpression.builder(Kind.MOOD, 100)
                .fade(20, 20)
                .both(0.35F, 0.05F)
                .blink(0.7F)
                .saccades(0.5F)
                .build());
        context.register(PENSIVE, HunterExpression.builder(Kind.MOOD, 100)
                .fade(20, 20)
                .both(0.15F, 0.05F)
                .focus(0.0F)
                .saccades(0.3F)
                .build());
        context.register(SIDE_EYE, HunterExpression.builder(Kind.MOOD, 110)
                .fade(5, 8)
                .both(0.15F, 0.25F)
                .gain(2.0F)
                .saccades(0.5F)
                .build());
        context.register(BASHFUL, HunterExpression.builder(Kind.MOOD, 100)
                .fade(6, 10)
                .both(0.3F, 0.05F)
                .offset(0.0F, -0.7F)
                .build());
        context.register(IRRITATED, HunterExpression.builder(Kind.MOOD, 100)
                .fade(10, 20)
                .both(0.25F, 0.1F)
                .pupil(0.95F)
                .build());

        context.register(FLUTTER, HunterExpression.builder(Kind.REACTION, 150)
                .fade(1, 10, 4)
                .blinks(3)
                .pupil(1.1F)
                .build());
        context.register(SURPRISED, HunterExpression.builder(Kind.REACTION, 200)
                .fade(3, 10, 12)
                .both(0.0F, 0.0F)
                .wide(1.0F)
                .pupil(1.2F)
                .build());
        context.register(SHOCKED, HunterExpression.builder(Kind.REACTION, 205)
                .fade(4, 16, 14)
                .both(0.0F, 0.0F)
                .wide(1.0F)
                .pupil(1.3F)
                .saccades(0.3F)
                .build());
        context.register(PAIN, HunterExpression.builder(Kind.REACTION, 210)
                .fade(1, 3, 14)
                .both(0.9F, 0.35F)
                .build());
        context.register(EYE_ROLL, HunterExpression.builder(Kind.REACTION, 220)
                .fade(2, 14, 6)
                .both(0.0F, 0.15F)
                .head(new HunterExpression.Head(8.0F, 4.0F, 0.0F, 3, 16))
                .motion(new HunterExpression.Motion(8.5F, 3.5F, 1.0F, 1, 12, false, List.of(
                        new HunterExpression.Variant(2, false, Optional.empty(), Optional.empty(), Optional.empty()),
                        new HunterExpression.Variant(2, true, Optional.empty(), Optional.empty(), Optional.empty()),
                        new HunterExpression.Variant(1, false, Optional.of(6.0F), Optional.of(12.0F), Optional.of(true)))))
                .build());
        context.register(WINK, HunterExpression.builder(Kind.REACTION, 230)
                .fade(2, 6, 3)
                .dominant(1.0F, null)
                .other(null, 0.2F)
                .blink(0.0F)
                .build());

        context.register(AIM, HunterExpression.builder(Kind.ACTION, 300)
                .fade(4, 6)
                .dominant(0.15F, 0.25F)
                .other(1.0F, null)
                .pupil(0.85F)
                .blink(0.5F)
                .saccades(0.3F)
                .build());
        context.register(SPYGLASS, HunterExpression.builder(Kind.ACTION, 310)
                .fade(3, 5)
                .dominant(0.0F, 0.0F)
                .other(1.0F, null)
                .wide(1.0F)
                .saccades(0.2F)
                .build());
    }

    public static Set<ResourceKey<HunterExpression>> keys() {
        return Collections.unmodifiableSet(DEFAULTS.keySet());
    }

    public static boolean isReaction(ResourceKey<HunterExpression> key) {
        HunterExpression expression = DEFAULTS.get(key);
        return expression != null && expression.kind() == Kind.REACTION;
    }

    public static @Nullable HunterExpression get(@Nullable Identifier id) {
        return id == null ? null : loaded.get(id);
    }

    public static void set(Map<Identifier, HunterExpression> expressions) {
        loaded = Map.copyOf(expressions);
    }

    @FunctionalInterface
    public interface Context {
        void register(ResourceKey<HunterExpression> key, HunterExpression expression);
    }
}
