package de.teamlapen.vampirism.common.world.entity.hunter.hearing;

import de.teamlapen.vampirism.REFERENCE;
import de.teamlapen.vampirism.common.core.ModDataMaps;
import de.teamlapen.vampirism.common.datamaps.Audibility;
import de.teamlapen.vampirism.common.util.Helper;
import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import org.jspecify.annotations.Nullable;

@EventBusSubscriber(modid = REFERENCE.MODID)
public class HunterHearingEvents {

    private static final float VOICE_RANGE = 16.0F;
    private static final float VOICE_VOLUME_FACTOR = 0.6F;
    private static final double EMITTER_SEARCH_SIZE = 0.1D;
    private static final double EMITTER_MATCH_SQR = 1.0E-4D;
    private static final String STEP_SOUND = "step";

    @SubscribeEvent
    public static void onExplosion(ExplosionEvent.Detonate event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        Audibility audibility = GameEvent.EXPLODE.getData(ModDataMaps.HUNTER_HEARING_MAP);
        if (audibility == null) return;
        Explosion explosion = event.getExplosion();
        Entity source = explosion.getDirectSourceEntity();
        notifyHunters(level, audibility.kind(), explosion.center(), source, audibility.radius(), false);
    }

    @SubscribeEvent
    public static void onSoundAtEntity(PlayLevelSoundEvent.AtEntity event) {
        if (event.getLevel() instanceof ServerLevel level) {
            onSound(level, event.getSound(), event.getSource(), event.getNewVolume(), event.getEntity().position(), event.getEntity());
        }
    }

    @SubscribeEvent
    public static void onSoundAtPosition(PlayLevelSoundEvent.AtPosition event) {
        if (event.getLevel() instanceof ServerLevel level) {
            onSound(level, event.getSound(), event.getSource(), event.getNewVolume(), event.getPosition(), null);
        }
    }

    private static void onSound(ServerLevel level, @Nullable Holder<SoundEvent> sound, SoundSource category, float volume, Vec3 position, @Nullable Entity emitter) {
        if (sound == null) return;
        Audibility audibility = sound.getData(ModDataMaps.HUNTER_VOICE_MAP);
        boolean vampirismSound = sound.unwrapKey().map(key -> key.identifier().getNamespace().equals(REFERENCE.MODID)).orElse(false);
        if (audibility == null && category != SoundSource.HOSTILE && !vampirismSound) return;
        if (audibility == null && sound.unwrapKey().map(key -> key.identifier().getPath().contains(STEP_SOUND)).orElse(true)) return;
        if (audibility != null && audibility.radius() <= 0.0F) return;

        LivingEntity voice = emitter instanceof LivingEntity living ? living : findEmitter(level, position);
        if (voice == null || voice instanceof Hunter) return;
        if (audibility == null && category != SoundSource.HOSTILE && !Helper.isVampire(voice)) return;

        SoundKind kind = audibility != null ? audibility.kind() : SoundKind.VOICE;
        float radius = audibility != null ? audibility.radius() : VOICE_RANGE * volume * VOICE_VOLUME_FACTOR;
        notifyHunters(level, kind, position, voice, radius, true);
    }

    private static @Nullable LivingEntity findEmitter(ServerLevel level, Vec3 position) {
        AABB area = AABB.ofSize(position, EMITTER_SEARCH_SIZE, EMITTER_SEARCH_SIZE, EMITTER_SEARCH_SIZE);
        for (LivingEntity entity : level.getEntitiesOfClass(LivingEntity.class, area)) {
            if (entity.position().distanceToSqr(position) <= EMITTER_MATCH_SQR) return entity;
        }
        return null;
    }

    private static void notifyHunters(ServerLevel level, SoundKind kind, Vec3 position, @Nullable Entity source, float radius, boolean identified) {
        double reach = HunterHearing.maxReach(radius);
        if (reach <= 0.0D) return;
        AABB area = AABB.ofSize(position, reach * 2.0D, reach * 2.0D, reach * 2.0D);
        for (Hunter hunter : level.getEntitiesOfClass(Hunter.class, area, Entity::isAlive)) {
            hunter.getHearing().hear(kind, position, source, radius, identified);
        }
    }
}
