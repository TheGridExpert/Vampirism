package de.teamlapen.vampirism.common.world.entity.hunter.hearing;

public enum Concern {
    NONE,
    CHECK,
    HELP,
    ALARM;

    public boolean isUrgent() {
        return this == HELP || this == ALARM;
    }
}
