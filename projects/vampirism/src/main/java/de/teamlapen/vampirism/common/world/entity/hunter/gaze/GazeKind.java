package de.teamlapen.vampirism.common.world.entity.hunter.gaze;

public enum GazeKind {
    PATH(15, 40, false),
    KEY_POINT(15, 40, false),
    TRAIL(15, 30, false),
    FEET(4, 8, false),
    TARGET(15, 40, false),
    THREAT(5, 12, true),
    LAST_SEEN(6, 12, true),
    UNREACHABLE(10, 25, false),
    OVER_SHOULDER(5, 12, false),
    LOOK_BACK(6, 10, false),
    SCAN(8, 16, false),
    ALLY(10, 30, true),
    PASSERBY(10, 30, true),
    CREATURE(10, 30, true),
    PARTNER(40, 80, false),
    AVERT(10, 20, false),
    EVENT(10, 30, true),
    TASK(20, 60, false),
    LOOK_AROUND(20, 60, false),
    FRONT(20, 60, false),
    REST(20, 60, false),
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

    public boolean isThreat() {
        return this == THREAT || this == LAST_SEEN || this == OVER_SHOULDER || this == LOOK_BACK;
    }
}
