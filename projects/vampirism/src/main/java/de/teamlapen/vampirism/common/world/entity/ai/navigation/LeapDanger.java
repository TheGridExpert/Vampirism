package de.teamlapen.vampirism.common.world.entity.ai.navigation;

public enum LeapDanger {
    SAFE(0.0F, 0.0F),
    DANGEROUS(8.0F, 3.0F),
    RISKY(24.0F, 8.0F),
    LETHAL(Float.NaN, 16.0F);

    private final float relaxedCost;
    private final float combatCost;

    LeapDanger(float relaxedCost, float combatCost) {
        this.relaxedCost = relaxedCost;
        this.combatCost = combatCost;
    }

    public boolean isAllowed(boolean relaxed) {
        return !relaxed || this != LETHAL;
    }

    public float cost(boolean relaxed) {
        return relaxed ? this.relaxedCost : this.combatCost;
    }

    public LeapDanger raise() {
        return this == LETHAL ? LETHAL : values()[ordinal() + 1];
    }

    public LeapDanger atLeast(LeapDanger other) {
        return other.isWorseThan(this) ? other : this;
    }

    public boolean isWorseThan(LeapDanger other) {
        return ordinal() > other.ordinal();
    }
}
