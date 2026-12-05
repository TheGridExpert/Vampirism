package de.teamlapen.vampirism.common.world.entity.hunter.brain;

import de.teamlapen.vampirism.common.world.entity.ai.navigation.LeapAssessment;
import de.teamlapen.vampirism.common.world.entity.ai.navigation.LeapDanger;
import net.minecraft.util.RandomSource;

public enum LeapStyle {
    STANDING,
    RUN_UP,
    CROUCHED_RUN_UP;

    private static final double FAR_SPEED_SHARE = 0.6D;
    private static final double FAR_STANDING_WEIGHT = 0.3D;
    private static final double STANDING_PRACTICE_WEIGHT = 2.0D;
    private static final double RUN_UP_DIFFICULTY_WEIGHT = 1.5D;
    private static final double CROUCHED_DIFFICULTY_WEIGHT = 0.3D;
    private static final double PRACTICE_DAMPING = 0.7D;

    public static LeapStyle choose(LeapAssessment assessment, double practice, double caution, double urgency, boolean canRunUp, boolean canStand, RandomSource random) {
        double standing = canStand ? (assessment.speedShare() > FAR_SPEED_SHARE ? FAR_STANDING_WEIGHT : 1.0D) * (1.0D + STANDING_PRACTICE_WEIGHT * practice) : 0.0D;
        double preparation = caution * (1.0D - PRACTICE_DAMPING * practice) * (1.0D - urgency) * (1.0D - urgency);
        double runUp = canRunUp ? (RUN_UP_DIFFICULTY_WEIGHT * assessment.difficulty() + runUpBonus(assessment.danger())) * preparation : 0.0D;
        double crouched = canRunUp ? (CROUCHED_DIFFICULTY_WEIGHT * assessment.difficulty() + crouchedBonus(assessment.danger())) * preparation : 0.0D;

        double total = standing + runUp + crouched;
        if (total <= 0.0D) return canStand ? STANDING : RUN_UP;
        double roll = random.nextDouble() * total;
        if (roll < standing) return STANDING;
        return roll < standing + runUp ? RUN_UP : CROUCHED_RUN_UP;
    }

    public static int preparationBonus(LeapDanger danger) {
        return switch (danger) {
            case SAFE -> 0;
            case DANGEROUS -> 20;
            case RISKY -> 40;
            case LETHAL -> 60;
        };
    }

    private static double runUpBonus(LeapDanger danger) {
        return switch (danger) {
            case SAFE -> 0.0D;
            case DANGEROUS -> 0.5D;
            case RISKY -> 1.0D;
            case LETHAL -> 1.5D;
        };
    }

    private static double crouchedBonus(LeapDanger danger) {
        return switch (danger) {
            case SAFE -> 0.0D;
            case DANGEROUS -> 0.2D;
            case RISKY -> 0.8D;
            case LETHAL -> 1.2D;
        };
    }

    public boolean hasRunUp() {
        return this != STANDING;
    }

    public boolean isCrouched() {
        return this == CROUCHED_RUN_UP;
    }
}
