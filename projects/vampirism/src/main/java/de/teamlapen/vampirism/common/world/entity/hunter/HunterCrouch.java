package de.teamlapen.vampirism.common.world.entity.hunter;

import java.util.EnumMap;
import java.util.Map;

public class HunterCrouch {

    public enum Reason {
        LEAP_PEEK, LEAP_BACK_OFF, LANDING
    }

    private final Map<Reason, Long> requests = new EnumMap<>(Reason.class);

    public void request(Reason reason, long until) {
        this.requests.merge(reason, until, Math::max);
    }

    public void release(Reason reason) {
        this.requests.remove(reason);
    }

    public boolean isRequested(long gameTime) {
        this.requests.values().removeIf(until -> until <= gameTime);
        return !this.requests.isEmpty();
    }
}
