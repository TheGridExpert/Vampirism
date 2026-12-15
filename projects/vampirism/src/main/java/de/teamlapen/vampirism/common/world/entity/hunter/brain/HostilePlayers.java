package de.teamlapen.vampirism.common.world.entity.hunter.brain;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import de.teamlapen.faction.common.core.FactionDataComponents;
import de.teamlapen.vampirism.common.core.ModFactions;
import de.teamlapen.vampirism.common.core.ModMemoryTypes;
import de.teamlapen.vampirism.common.util.Helper;
import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.HunterSquad;
import net.minecraft.core.Holder;
import net.minecraft.core.UUIDUtil;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

import java.util.*;

public class HostilePlayers {

    public static final Codec<Map<UUID, Grudge>> CODEC = Codec.unboundedMap(UUIDUtil.STRING_CODEC, Grudge.CODEC);

    private static final long MEMORY_TICKS = 24000L;
    private static final long COMRADE_MEMORY_TICKS = 1200L;
    private static final int PRUNE_INTERVAL = 200;
    private static final int MIN_WITNESS_DELAY = 20;
    private static final int MAX_WITNESS_DELAY = 50;
    private static final int MIN_COMRADE_WITNESS_DELAY = 40;
    private static final int MAX_COMRADE_WITNESS_DELAY = 80;

    private final Map<UUID, Grudge> grudges = new HashMap<>();

    public static void onAttacked(ServerLevel level, Hunter victim, Player player) {
        if (player.isSpectator()) return;
        boolean comrade = Helper.isHunter(player);
        long now = level.getGameTime();
        long until = now + (comrade ? COMRADE_MEMORY_TICKS : MEMORY_TICKS);
        victim.getHostility().remember(player.getUUID(), now, until);

        Set<Hunter> witnesses = new LinkedHashSet<>();
        HunterSquad squad = victim.getSquad();
        if (squad != null) witnesses.addAll(squad.members());
        for (LivingEntity seen : victim.getBrain().getMemory(ModMemoryTypes.NEAREST_VISIBLE_HUNTERS.get()).orElse(List.of())) {
            if (seen instanceof Hunter hunter) witnesses.add(hunter);
        }
        witnesses.remove(victim);
        for (Hunter witness : witnesses) {
            HostilePlayers memory = witness.getHostility();
            int delay = memory.isHostile(player, now) ? 0 : comrade
                    ? Mth.nextInt(witness.getRandom(), MIN_COMRADE_WITNESS_DELAY, MAX_COMRADE_WITNESS_DELAY)
                    : Mth.nextInt(witness.getRandom(), MIN_WITNESS_DELAY, MAX_WITNESS_DELAY);
            memory.remember(player.getUUID(), now + delay, until);
        }
    }

    public static boolean hasHunterBadOmen(Player player) {
        Holder<MobEffect> badOmen = ModFactions.HUNTER.components().get(FactionDataComponents.VILLAGE_BAD_OMEN);
        return badOmen != null && player.hasEffect(badOmen);
    }

    public boolean isHostile(Player player, long now) {
        if (hasHunterBadOmen(player)) return true;
        Grudge grudge = this.grudges.get(player.getUUID());
        return grudge != null && grudge.isActive(now);
    }

    public void remember(UUID player, long since, long until) {
        Grudge old = this.grudges.get(player);
        if (old == null || old.until() <= since) {
            this.grudges.put(player, new Grudge(since, until));
        } else {
            this.grudges.put(player, new Grudge(Math.min(old.since(), since), Math.max(old.until(), until)));
        }
    }

    public void tick(long now) {
        if (now % PRUNE_INTERVAL == 0) this.grudges.values().removeIf(grudge -> grudge.until() <= now);
    }

    public Map<UUID, Grudge> save() {
        return Map.copyOf(this.grudges);
    }

    public void load(Map<UUID, Grudge> grudges) {
        this.grudges.clear();
        this.grudges.putAll(grudges);
    }

    public String describe(Level level) {
        long now = level.getGameTime();
        List<String> names = new ArrayList<>();
        this.grudges.forEach((uuid, grudge) -> {
            if (grudge.until() <= now) return;
            Player player = level.getPlayerByUUID(uuid);
            String name = player != null ? player.getScoreboardName() : uuid.toString().substring(0, 8);
            names.add(name + (grudge.isActive(now) ? "" : " in " + (grudge.since() - now) + "t") + " " + (grudge.until() - now) / 20 + "s");
        });
        return names.isEmpty() ? "" : "Hostile players: " + String.join(", ", names);
    }

    public record Grudge(long since, long until) {

        public static final Codec<Grudge> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.LONG.fieldOf("since").forGetter(Grudge::since),
                Codec.LONG.fieldOf("until").forGetter(Grudge::until)
        ).apply(instance, Grudge::new));

        public boolean isActive(long now) {
            return now >= this.since && now < this.until;
        }
    }
}
