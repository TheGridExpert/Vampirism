package de.teamlapen.vampirism.common.world.entity.hunter.expression;

import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import de.teamlapen.vampirism.common.world.entity.hunter.gaze.HunterGaze;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.StringJoiner;

public class HunterExpressionTracks {

    public static final char REACTION_SEPARATOR = '#';

    private static final int MAX_REACTIONS = 4;
    private static final float DARK_PUPIL = 1.15F;
    private static final float BRIGHT_PUPIL = 1.0F;
    private static final float PUPIL_ADAPTATION = 0.01F;
    private static final float MAX_LIGHT = 15.0F;

    private final Hunter hunter;
    private final Track action = new Track();
    private final Track mood = new Track();
    private final List<Reaction> reactions = new ArrayList<>();
    private final List<Entry> entries = new ArrayList<>();
    private final ExpressionPose pose = new ExpressionPose();
    private int age;
    private boolean initialized;
    private boolean wasStartled;
    private float light = 1.0F;
    private float lightO = 1.0F;
    private float blinkRate = 1.0F;
    private float saccades = 1.0F;
    private int pendingBlinks;
    private String syncedMood = "";
    private @Nullable Identifier moodId;
    private String syncedReaction = "";

    public HunterExpressionTracks(Hunter hunter) {
        this.hunter = hunter;
    }

    public void tick() {
        this.age++;
        this.action.set(actionId(), this.age);
        this.mood.set(moodId(), this.age);

        String reaction = this.hunter.getEntityData().get(Hunter.DATA_EXPRESSION_REACTION);
        if (!reaction.equals(this.syncedReaction)) {
            this.syncedReaction = reaction;
            int separator = reaction.indexOf(REACTION_SEPARATOR);
            Identifier id = separator > 0 ? Identifier.tryParse(reaction.substring(0, separator)) : null;
            if (this.initialized && id != null) react(id);
        }
        boolean startled = (this.hunter.getEntityData().get(Hunter.DATA_GAZE_FLAGS) & HunterGaze.FLAG_STARTLED) != 0;
        if (startled && !this.wasStartled && this.initialized) react(HunterExpressions.SURPRISED.identifier());
        this.wasStartled = startled;
        if (this.hunter.hurtTime > 0 && this.hunter.hurtTime == this.hunter.hurtDuration) react(HunterExpressions.PAIN.identifier());
        this.reactions.removeIf(entry -> {
            HunterExpression expression = lookup(entry.id());
            return expression == null || this.age - entry.start() > expression.length();
        });

        this.lightO = this.light;
        float brightness = this.hunter.level().getMaxLocalRawBrightness(BlockPos.containing(this.hunter.getEyePosition())) / MAX_LIGHT;
        float target = Mth.lerp(brightness, DARK_PUPIL, BRIGHT_PUPIL);
        this.light = this.initialized ? Mth.approach(this.light, target, PUPIL_ADAPTATION) : target;
        if (!this.initialized) this.lightO = this.light;
        this.initialized = true;

        mix(1.0F);
        this.blinkRate = this.pose.blinkRate;
        this.saccades = this.pose.saccades;
    }

    public ExpressionPose pose(float partialTick) {
        mix(partialTick);
        this.pose.pupilScale *= Mth.lerp(partialTick, this.lightO, this.light);
        return this.pose;
    }

    public float blinkRate() {
        return this.blinkRate;
    }

    public float saccades() {
        return this.saccades;
    }

    public boolean takeBlink() {
        if (this.pendingBlinks <= 0) return false;
        this.pendingBlinks--;
        return true;
    }

    public String describe() {
        StringJoiner reactions = new StringJoiner(", ");
        for (Reaction reaction : this.reactions) reactions.add(reaction.id().getPath() + " " + (this.age - reaction.start()) + "t");
        return String.format(Locale.ROOT, "Face: action %s | mood %s | reactions %s | pupil %.2f (light %.2f)",
                name(this.action.current), name(this.mood.current), reactions.length() == 0 ? "none" : reactions, this.pose.pupilScale, this.light);
    }

    private @Nullable HunterExpression lookup(@Nullable Identifier id) {
        return HunterExpressions.get(id);
    }

    private static String name(@Nullable Identifier id) {
        return id == null ? "none" : id.getPath();
    }

    private void react(Identifier id) {
        HunterExpression expression = lookup(id);
        if (expression == null) return;
        this.reactions.removeIf(reaction -> reaction.id().equals(id));
        if (this.reactions.size() >= MAX_REACTIONS) this.reactions.removeFirst();
        this.reactions.add(new Reaction(id, this.age, expression.pickVariant(this.hunter.getRandom()), this.hunter.getRandom().nextBoolean() ? 1.0F : -1.0F));
        this.pendingBlinks += expression.blinks();
    }

    private void mix(float partialTick) {
        float time = this.age - 1 + partialTick;
        this.entries.clear();
        HunterExpression calm = lookup(HunterExpressions.CALM.identifier());
        if (calm != null) this.entries.add(new Entry(calm, 1.0F, time, -1, 1.0F));
        this.action.collect(time);
        this.mood.collect(time);
        for (Reaction reaction : this.reactions) {
            HunterExpression expression = lookup(reaction.id());
            if (expression != null) add(expression, expression.envelope(time - reaction.start()), time - reaction.start(), reaction.variant(), reaction.side());
        }
        this.entries.sort(Comparator.comparingInt(entry -> entry.expression().priority()));
        this.pose.reset();
        for (Entry entry : this.entries) {
            this.pose.apply(entry.expression(), entry.weight(), entry.time(), entry.variant(), entry.side());
        }
    }

    private void add(HunterExpression expression, float weight, float time, int variant, float side) {
        if (weight > 0.0F) this.entries.add(new Entry(expression, weight, time, variant, side));
    }

    private @Nullable Identifier actionId() {
        if (this.hunter.isUsingSpyglass()) return HunterExpressions.SPYGLASS.identifier();
        if (this.hunter.getCrossbowPose().isAiming()) return HunterExpressions.AIM.identifier();
        return null;
    }

    private @Nullable Identifier moodId() {
        String synced = this.hunter.getEntityData().get(Hunter.DATA_EXPRESSION);
        if (!synced.equals(this.syncedMood)) {
            this.syncedMood = synced;
            this.moodId = synced.isEmpty() ? null : Identifier.tryParse(synced);
        }
        return this.moodId;
    }

    private record Reaction(Identifier id, int start, int variant, float side) {
    }

    private record Entry(HunterExpression expression, float weight, float time, int variant, float side) {
    }

    private final class Track {

        private @Nullable Identifier current;
        private int since;
        private @Nullable Identifier previous;
        private int released;
        private float releasedWeight;

        void set(@Nullable Identifier id, int now) {
            if (Objects.equals(id, this.current)) return;
            HunterExpression old = lookup(this.current);
            if (old != null) {
                this.previous = this.current;
                this.releasedWeight = old.rampIn(now - this.since);
                this.released = now;
            }
            this.current = id;
            this.since = now;
        }

        void collect(float time) {
            HunterExpression current = lookup(this.current);
            if (current != null) add(current, current.rampIn(time - this.since), time - this.since, -1, 1.0F);
            HunterExpression previous = lookup(this.previous);
            if (previous != null) add(previous, this.releasedWeight * previous.rampOut(time - this.released), time - this.released, -1, 1.0F);
        }
    }
}
