package de.teamlapen.vampirism.data.provider;

import de.teamlapen.vampirism.common.world.entity.hunter.expression.HunterExpression;
import de.teamlapen.vampirism.common.world.entity.hunter.expression.HunterExpressions;
import net.minecraft.data.CachedOutput;
import net.minecraft.data.DataProvider;
import net.minecraft.data.PackOutput;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec2;
import org.jspecify.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

public class ModHunterExpressionProvider implements DataProvider {

    private final PackOutput.PathProvider paths;

    public ModHunterExpressionProvider(PackOutput output) {
        this.paths = output.createPathProvider(PackOutput.Target.RESOURCE_PACK, HunterExpressions.FOLDER);
    }

    protected void register(Map<Identifier, HunterExpression> expressions) {
        expressions.put(HunterExpressions.CALM, expression(-100)
                .both(0.12F, 0.05F)
                .build());

        expressions.put(HunterExpressions.SUSPICIOUS, expression(100)
                .fade(8, 12)
                .both(0.22F, 0.35F)
                .pupil(0.9F)
                .blink(0.6F)
                .saccades(0.4F)
                .build());
        expressions.put(HunterExpressions.UNEASY, expression(100)
                .fade(10, 15)
                .both(0.15F, 0.2F)
                .blink(1.6F)
                .build());
        expressions.put(HunterExpressions.ATTENTIVE, expression(100)
                .fade(6, 10)
                .both(0.0F, 0.0F)
                .wide(1.0F)
                .pupil(1.05F)
                .blink(0.8F)
                .build());
        expressions.put(HunterExpressions.FOCUSED, expression(100)
                .fade(6, 10)
                .both(0.2F, 0.2F)
                .pupil(0.9F)
                .blink(0.5F)
                .saccades(0.6F)
                .build());
        expressions.put(HunterExpressions.AFRAID, expression(100)
                .fade(6, 20)
                .both(0.0F, 0.12F)
                .wide(1.0F)
                .pupil(1.25F)
                .blink(1.4F)
                .saccades(1.8F)
                .build());
        expressions.put(HunterExpressions.WEARY, expression(100)
                .fade(30, 30)
                .both(0.3F, 0.12F)
                .pupil(0.95F)
                .blink(1.3F)
                .saccades(0.7F)
                .build());
        expressions.put(HunterExpressions.TIRED, expression(100)
                .fade(20, 20)
                .both(0.35F, 0.05F)
                .blink(0.7F)
                .saccades(0.5F)
                .build());
        expressions.put(HunterExpressions.PENSIVE, expression(100)
                .fade(20, 20)
                .both(0.15F, 0.05F)
                .focus(0.0F)
                .saccades(0.3F)
                .build());
        expressions.put(HunterExpressions.SIDE_EYE, expression(110)
                .fade(5, 8)
                .both(0.15F, 0.25F)
                .gain(2.0F)
                .saccades(0.5F)
                .build());
        expressions.put(HunterExpressions.BASHFUL, expression(100)
                .fade(6, 10)
                .both(0.3F, 0.05F)
                .offset(0.0F, -0.7F)
                .build());
        expressions.put(HunterExpressions.IRRITATED, expression(100)
                .fade(10, 20)
                .both(0.25F, 0.1F)
                .pupil(0.95F)
                .build());

        expressions.put(HunterExpressions.FLUTTER, expression(150)
                .fade(1, 10, 4)
                .blinks(3)
                .pupil(1.1F)
                .build());
        expressions.put(HunterExpressions.SURPRISED, expression(200)
                .fade(3, 10, 12)
                .both(0.0F, 0.0F)
                .wide(1.0F)
                .pupil(1.2F)
                .build());
        expressions.put(HunterExpressions.SHOCKED, expression(205)
                .fade(4, 16, 14)
                .both(0.0F, 0.0F)
                .wide(1.0F)
                .pupil(1.3F)
                .saccades(0.3F)
                .build());
        expressions.put(HunterExpressions.PAIN, expression(210)
                .fade(1, 3, 14)
                .both(0.9F, 0.35F)
                .build());
        expressions.put(HunterExpressions.EYE_ROLL, expression(220)
                .fade(2, 14, 6)
                .both(0.0F, 0.15F)
                .head(new HunterExpression.Head(8.0F, 4.0F, 0.0F, 3, 16))
                .motion(new HunterExpression.Motion(8.5F, 3.5F, 1.0F, 1, 12, false, List.of(
                        new HunterExpression.Variant(2, false, Optional.empty(), Optional.empty(), Optional.empty()),
                        new HunterExpression.Variant(2, true, Optional.empty(), Optional.empty(), Optional.empty()),
                        new HunterExpression.Variant(1, false, Optional.of(6.0F), Optional.of(12.0F), Optional.of(true)))))
                .build());
        expressions.put(HunterExpressions.WINK, expression(230)
                .fade(2, 6, 3)
                .dominant(1.0F, null)
                .other(null, 0.2F)
                .blink(0.0F)
                .build());

        expressions.put(HunterExpressions.AIM, expression(300)
                .fade(4, 6)
                .dominant(0.15F, 0.25F)
                .other(1.0F, null)
                .pupil(0.85F)
                .blink(0.5F)
                .saccades(0.3F)
                .build());
        expressions.put(HunterExpressions.SPYGLASS, expression(310)
                .fade(3, 5)
                .dominant(0.0F, 0.0F)
                .other(1.0F, null)
                .wide(1.0F)
                .saccades(0.2F)
                .build());
    }

    @Override
    public CompletableFuture<?> run(CachedOutput cache) {
        Map<Identifier, HunterExpression> expressions = new LinkedHashMap<>();
        register(expressions);
        return CompletableFuture.allOf(expressions.entrySet().stream()
                .map(entry -> DataProvider.saveStable(cache, HunterExpression.CODEC, entry.getValue(), this.paths.json(entry.getKey())))
                .toArray(CompletableFuture[]::new));
    }

    @Override
    public String getName() {
        return "Hunter expressions";
    }

    private static Builder expression(int priority) {
        return new Builder(priority);
    }

    private static class Builder {

        private final int priority;
        private int fadeIn;
        private int hold;
        private int fadeOut;
        private HunterExpression.Lids both = HunterExpression.Lids.EMPTY;
        private HunterExpression.Lids dominant = HunterExpression.Lids.EMPTY;
        private HunterExpression.Lids other = HunterExpression.Lids.EMPTY;
        private @Nullable Float pupil;
        private @Nullable Float wide;
        private @Nullable Float blink;
        private @Nullable Float saccades;
        private @Nullable Float focus;
        private @Nullable Float gain;
        private @Nullable Vec2 offset;
        private int blinks;
        private HunterExpression.Head head = HunterExpression.Head.NONE;
        private HunterExpression.@Nullable Motion motion;

        Builder(int priority) {
            this.priority = priority;
        }

        Builder fade(int in, int out) {
            return fade(in, 0, out);
        }

        Builder fade(int in, int hold, int out) {
            this.fadeIn = in;
            this.hold = hold;
            this.fadeOut = out;
            return this;
        }

        Builder both(@Nullable Float upper, @Nullable Float lower) {
            this.both = HunterExpression.Lids.of(upper, lower);
            return this;
        }

        Builder dominant(@Nullable Float upper, @Nullable Float lower) {
            this.dominant = HunterExpression.Lids.of(upper, lower);
            return this;
        }

        Builder other(@Nullable Float upper, @Nullable Float lower) {
            this.other = HunterExpression.Lids.of(upper, lower);
            return this;
        }

        Builder pupil(float scale) {
            this.pupil = scale;
            return this;
        }

        Builder wide(float wide) {
            this.wide = wide;
            return this;
        }

        Builder blink(float rate) {
            this.blink = rate;
            return this;
        }

        Builder saccades(float factor) {
            this.saccades = factor;
            return this;
        }

        Builder focus(float focus) {
            this.focus = focus;
            return this;
        }

        Builder gain(float gain) {
            this.gain = gain;
            return this;
        }

        Builder offset(float x, float y) {
            this.offset = new Vec2(x, y);
            return this;
        }

        Builder blinks(int blinks) {
            this.blinks = blinks;
            return this;
        }

        Builder head(HunterExpression.Head head) {
            this.head = head;
            return this;
        }

        Builder motion(HunterExpression.Motion motion) {
            this.motion = motion;
            return this;
        }

        HunterExpression build() {
            return new HunterExpression(this.priority, this.fadeIn, this.hold, this.fadeOut, new HunterExpression.Eyes(this.both, this.dominant, this.other),
                    Optional.ofNullable(this.pupil), Optional.ofNullable(this.wide), Optional.ofNullable(this.blink), Optional.ofNullable(this.saccades),
                    Optional.ofNullable(this.focus), Optional.ofNullable(this.gain), Optional.ofNullable(this.offset), this.blinks, this.head, Optional.ofNullable(this.motion));
        }
    }
}
