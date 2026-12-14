package de.teamlapen.vampirism.common.world.entity.hunter.gaze;

public enum GazeMode {
    RELAXED_WALKING(60, 2, 0, 0, 8, 20, 10, 0, 0, 0),
    RELAXED_STANDING(0, 0, 0, 0, 0, 40, 60, 0, 0, 0),
    TASK(0, 0, 0, 0, 0, 20, 10, 70, 0, 0),
    CONVERSATION_OPENING(0, 0, 0, 0, 0, 0, 0, 0, 100, 0),
    CONVERSATION(0, 0, 0, 0, 0, 0, 10, 0, 65, 25),
    CONVERSATION_AWKWARD(0, 0, 0, 0, 0, 0, 10, 0, 30, 60),
    WARY(20, 0, 0, 60, 10, 0, 10, 0, 0, 0),
    GUARD(40, 2, 0, 0, 15, 13, 30, 0, 0, 0),
    WARRIOR(15, 0, 60, 15, 10, 0, 0, 0, 0, 0),
    WARRIOR_CLOSE(0, 0, 90, 5, 5, 0, 0, 0, 0, 0),
    RANGED(10, 0, 50, 20, 10, 10, 0, 0, 0, 0),
    RANGED_CHARGING(10, 0, 35, 25, 20, 10, 0, 0, 0, 0),
    RETREAT(55, 0, 0, 25, 10, 10, 0, 0, 0, 0),
    RETREAT_STANDING(0, 0, 0, 60, 30, 10, 0, 0, 0, 0);

    public enum Category {
        PATH, FEET, TARGET, THREATS, SCAN, SOCIAL, OTHER, TASK, PARTNER, AVERT
    }

    private final int[] weights;

    GazeMode(int path, int feet, int target, int threats, int scan, int social, int other, int task, int partner, int avert) {
        this.weights = new int[]{path, feet, target, threats, scan, social, other, task, partner, avert};
    }

    public int weight(Category category) {
        return this.weights[category.ordinal()];
    }

    public boolean isRetreat() {
        return this == RETREAT || this == RETREAT_STANDING;
    }

    public boolean isConversation() {
        return this == CONVERSATION_OPENING || this == CONVERSATION || this == CONVERSATION_AWKWARD;
    }

    public boolean isRelaxed() {
        return this == RELAXED_WALKING || this == RELAXED_STANDING || this == TASK;
    }
}
