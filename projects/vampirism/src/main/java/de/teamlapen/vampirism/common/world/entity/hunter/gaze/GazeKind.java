package de.teamlapen.vampirism.common.world.entity.hunter.gaze;

public enum GazeKind {
    PATH(15, 40, false),
    KEY_POINT(15, 40, false),
    TRAIL(15, 30, false),
    FEET(4, 8, false),
    TARGET(15, 40, false),
    THREAT(5, 12, true),
    UNREACHABLE(10, 25, false),
    OVER_SHOULDER(5, 12, false),
    ALLY(10, 30, true),
    PASSERBY(10, 30, true),
    PLAYER_GAZE(10, 30, true),
    EVENT(10, 30, true),
    ANIMAL(10, 30, true),
    TASK(20, 60, false),
    LOOK_AROUND(20, 60, false),
    FRONT(20, 60, false),
    AIM(0, 0, false);

    private final int minTicks;
    private final int maxTicks;
    private final boolean secondary;

    GazeKind(int minTicks, int maxTicks, boolean secondary) {
        this.minTicks = minTicks;
        this.maxTicks = maxTicks;
        this.secondary = secondary;
    }

    public int minTicks() {
        return this.minTicks;
    }

    public int maxTicks() {
        return this.maxTicks;
    }

    public boolean isSecondary() {
        return this.secondary;
    }
}
