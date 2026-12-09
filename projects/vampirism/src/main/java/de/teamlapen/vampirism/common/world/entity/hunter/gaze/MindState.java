package de.teamlapen.vampirism.common.world.entity.hunter.gaze;

public enum MindState {
    PENSIVE(60, 100, 1.5F, 3.0F, 60, 120, true),
    CALM(60, 100, 0.5F, 1.5F, 20, 60, true),
    TALKING(40, 60, 0.5F, 1.5F, 10, 30, false),
    BUSY(120, 240, 0.5F, 1.5F, 10, 30, false),
    ATTENTIVE(120, 240, 0.5F, 1.5F, 10, 30, false),
    ALARMED(160, 300, 0.5F, 1.0F, 6, 15, false),
    COMBAT(160, 300, 0.5F, 1.0F, 6, 15, false);

    private final int minBlink;
    private final int maxBlink;
    private final float minBlinkHold;
    private final float maxBlinkHold;
    private final int minDrift;
    private final int maxDrift;
    private final boolean drifting;

    MindState(int minBlink, int maxBlink, float minBlinkHold, float maxBlinkHold, int minDrift, int maxDrift, boolean drifting) {
        this.minBlink = minBlink;
        this.maxBlink = maxBlink;
        this.minBlinkHold = minBlinkHold;
        this.maxBlinkHold = maxBlinkHold;
        this.minDrift = minDrift;
        this.maxDrift = maxDrift;
        this.drifting = drifting;
    }

    public static MindState of(byte id) {
        MindState[] values = values();
        return id >= 0 && id < values.length ? values[id] : CALM;
    }

    public int minBlink() {
        return this.minBlink;
    }

    public int maxBlink() {
        return this.maxBlink;
    }

    public float minBlinkHold() {
        return this.minBlinkHold;
    }

    public float maxBlinkHold() {
        return this.maxBlinkHold;
    }

    public int minDrift() {
        return this.minDrift;
    }

    public int maxDrift() {
        return this.maxDrift;
    }

    public boolean drifts() {
        return this.drifting;
    }

    public boolean isIdle() {
        return this == PENSIVE || this == CALM;
    }
}
