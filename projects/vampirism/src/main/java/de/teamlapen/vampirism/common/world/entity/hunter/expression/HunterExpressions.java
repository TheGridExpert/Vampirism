package de.teamlapen.vampirism.common.world.entity.hunter.expression;

import de.teamlapen.vampirism.api.util.VIdentifier;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.Set;

public final class HunterExpressions {

    public static final String FOLDER = "hunter_expressions";

    public static final Identifier CALM = VIdentifier.mod("calm");
    public static final Identifier AIM = VIdentifier.mod("aim");
    public static final Identifier SPYGLASS = VIdentifier.mod("spyglass");
    public static final Identifier SUSPICIOUS = VIdentifier.mod("suspicious");
    public static final Identifier UNEASY = VIdentifier.mod("uneasy");
    public static final Identifier ATTENTIVE = VIdentifier.mod("attentive");
    public static final Identifier FOCUSED = VIdentifier.mod("focused");
    public static final Identifier AFRAID = VIdentifier.mod("afraid");
    public static final Identifier WEARY = VIdentifier.mod("weary");
    public static final Identifier SHOCKED = VIdentifier.mod("shocked");
    public static final Identifier TIRED = VIdentifier.mod("tired");
    public static final Identifier PENSIVE = VIdentifier.mod("pensive");
    public static final Identifier SIDE_EYE = VIdentifier.mod("side_eye");
    public static final Identifier BASHFUL = VIdentifier.mod("bashful");
    public static final Identifier IRRITATED = VIdentifier.mod("irritated");
    public static final Identifier SURPRISED = VIdentifier.mod("surprised");
    public static final Identifier PAIN = VIdentifier.mod("pain");
    public static final Identifier EYE_ROLL = VIdentifier.mod("eye_roll");
    public static final Identifier FLUTTER = VIdentifier.mod("flutter");
    public static final Identifier WINK = VIdentifier.mod("wink");

    public static final List<Identifier> ALL = List.of(CALM, AIM, SPYGLASS, SUSPICIOUS, UNEASY, ATTENTIVE, FOCUSED, AFRAID, WEARY, TIRED, PENSIVE, SIDE_EYE, BASHFUL,
            IRRITATED, SURPRISED, SHOCKED, PAIN, EYE_ROLL, FLUTTER, WINK);
    public static final Set<Identifier> REACTIONS = Set.of(SURPRISED, SHOCKED, PAIN, EYE_ROLL, FLUTTER, WINK);

    private static volatile Map<Identifier, HunterExpression> loaded = Map.of();

    public static @Nullable HunterExpression get(@Nullable Identifier id) {
        return id == null ? null : loaded.get(id);
    }

    public static void set(Map<Identifier, HunterExpression> expressions) {
        loaded = Map.copyOf(expressions);
    }
}
