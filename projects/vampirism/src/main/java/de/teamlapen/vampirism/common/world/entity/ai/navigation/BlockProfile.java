package de.teamlapen.vampirism.common.world.entity.ai.navigation;

import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public record BlockProfile(Shape shape, float floor, float bottom, float support, float coverage, byte @Nullable [] heights,
                           boolean fluid, boolean climbable, boolean climbableByPosition, boolean openable,
                           boolean noLanding, boolean bouncy, boolean hazard,
                           float fallDistanceMultiplier, float fallDamageMultiplier,
                           float friction, float speedFactor, float jumpFactor, Volatility volatility) {

    public static final float MIN_SUPPORT = 0.3F;
    public static final int MAP_SIZE = 4;

    public enum Shape {
        EMPTY, FULL, LOW_FLOOR, NEAR_FULL, TOP, TALL, THIN, UNEVEN
    }

    public enum Volatility {
        NONE, OFFSET, DYNAMIC_SHAPE, CONTEXT, BLOCK_ENTITY, FORCED
    }

    public boolean isStatic() {
        return this.volatility == Volatility.NONE;
    }

    public boolean hasFloor() {
        return this.support >= MIN_SUPPORT;
    }

    public boolean isPassable() {
        return this.shape == Shape.EMPTY || this.shape == Shape.THIN;
    }

    public boolean isLowFloor() {
        return hasFloor() && this.bottom <= 0.0F && this.floor <= 1.0F && this.shape != Shape.FULL;
    }

    public boolean isUnsafeToLand() {
        return this.noLanding || this.bouncy;
    }

    public @Nullable String describeHeights() {
        if (this.heights == null) return null;
        List<String> rows = new ArrayList<>();
        for (int x = 0; x < MAP_SIZE; x++) {
            List<String> cells = new ArrayList<>();
            for (int z = 0; z < MAP_SIZE; z++) {
                int offset = (x * MAP_SIZE + z) * 2;
                cells.add(this.heights[offset] < 0 ? "-" : this.heights[offset] + "/" + this.heights[offset + 1]);
            }
            rows.add(String.join(" ", cells));
        }
        return String.join(" | ", rows);
    }

    public List<String> flagNames() {
        List<String> flags = new ArrayList<>();
        if (this.fluid) flags.add("fluid");
        if (this.climbable) flags.add("climbable");
        if (this.climbableByPosition) flags.add("climbable_by_position");
        if (this.openable) flags.add("openable");
        if (this.noLanding) flags.add("no_landing");
        if (this.bouncy) flags.add("bouncy");
        if (this.hazard) flags.add("hazard");
        return flags;
    }

    public String shapeName() {
        return this.shape.name().toLowerCase(Locale.ROOT);
    }

    public String volatilityName() {
        return this.volatility.name().toLowerCase(Locale.ROOT);
    }
}
