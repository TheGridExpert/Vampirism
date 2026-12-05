package de.teamlapen.vampirism.common.world.entity.hunter.gaze;

public enum GazeMode {
    RELAXED_WALKING(65, 2, 0, 0, 20, 13, 0),
    RELAXED_STANDING(0, 0, 0, 0, 40, 60, 0),
    TASK(0, 0, 0, 0, 20, 10, 70),
    GUARD(45, 2, 0, 0, 16, 37, 0),
    WARRIOR(15, 0, 70, 15, 0, 0, 0),
    WARRIOR_CLOSE(0, 0, 95, 5, 0, 0, 0),
    RANGED(10, 0, 60, 20, 10, 0, 0),
    RETREAT(75, 0, 0, 25, 0, 0, 0);

    public enum Category {
        PATH, FEET, TARGET, THREATS, SOCIAL, OTHER, TASK
    }

    private final int[] weights;

    GazeMode(int path, int feet, int target, int threats, int social, int other, int task) {
        this.weights = new int[]{path, feet, target, threats, social, other, task};
    }

    public int weight(Category category) {
        return this.weights[category.ordinal()];
    }
}
