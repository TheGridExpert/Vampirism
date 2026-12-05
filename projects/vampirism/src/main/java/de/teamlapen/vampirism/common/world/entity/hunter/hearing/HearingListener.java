package de.teamlapen.vampirism.common.world.entity.hunter.hearing;

import de.teamlapen.vampirism.common.core.ModDataMaps;
import de.teamlapen.vampirism.common.datamaps.Audibility;
import de.teamlapen.vampirism.common.tags.ModGameEventTags;
import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.gameevent.EntityPositionSource;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.gameevent.GameEventListener;
import net.minecraft.world.level.gameevent.PositionSource;
import net.minecraft.world.level.gameevent.vibrations.VibrationSystem;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

public class HearingListener implements GameEventListener {

    private final HunterHearing hearing;
    private final PositionSource position;
    private final SilenceRules rules;

    HearingListener(HunterHearing hearing, Hunter hunter) {
        this.hearing = hearing;
        this.position = new EntityPositionSource(hunter, hunter.getEyeHeight());
        this.rules = new SilenceRules(this.position);
    }

    @Override
    public PositionSource getListenerSource() {
        return this.position;
    }

    @Override
    public int getListenerRadius() {
        return HunterHearing.LISTENER_RADIUS;
    }

    @Override
    public boolean handleGameEvent(ServerLevel level, Holder<GameEvent> event, GameEvent.Context context, Vec3 sourcePosition) {
        Audibility audibility = event.getData(ModDataMaps.HUNTER_HEARING_MAP);
        if (audibility == null || audibility.kind() == SoundKind.EXPLOSION) return false;
        if (!this.rules.isValidVibration(event, context)) return false;
        return this.hearing.hear(audibility.kind(), sourcePosition, context.sourceEntity(), audibility.radius(), false);
    }

    private record SilenceRules(PositionSource position) implements VibrationSystem.User {

        @Override
        public TagKey<GameEvent> getListenableEvents() {
            return ModGameEventTags.HUNTER_HEARABLE;
        }

        @Override
        public int getListenerRadius() {
            return HunterHearing.LISTENER_RADIUS;
        }

        @Override
        public PositionSource getPositionSource() {
            return this.position;
        }

        @Override
        public boolean canReceiveVibration(ServerLevel level, BlockPos pos, Holder<GameEvent> event, GameEvent.Context context) {
            return true;
        }

        @Override
        public void onReceiveVibration(ServerLevel level, BlockPos pos, Holder<GameEvent> event, @Nullable Entity sourceEntity, @Nullable Entity projectileOwner, float receivingDistance) {
        }
    }
}
