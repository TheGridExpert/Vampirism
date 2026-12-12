package de.teamlapen.vampirism.common.world.entity.ai.navigation;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;

public final class ReachCache {

    private static final int TTL = 30;
    private static final int CELL = 2;
    private static final int MAX_ENTRIES = 1024;
    private static final int CHANGE_MARGIN = 4;
    private static final Map<Level, ReachCache> CACHES = new WeakHashMap<>();

    private final Map<Key, Entry> entries = new HashMap<>();
    private long lastChangeTime = Long.MIN_VALUE;
    private @Nullable BlockPos lastChangePos;

    public static ReachCache of(Level level) {
        return CACHES.computeIfAbsent(level, key -> new ReachCache());
    }

    public static Key key(BlockPos start, BlockPos target, int reachRange, float scale, int rules) {
        return new Key(cell(start), cell(target), reachRange, scale, rules);
    }

    private static long cell(BlockPos pos) {
        return BlockPos.asLong(Math.floorDiv(pos.getX(), CELL), pos.getY(), Math.floorDiv(pos.getZ(), CELL));
    }

    public HunterPathNavigation.@Nullable Probe get(Key key, long now) {
        Entry entry = this.entries.get(key);
        if (entry == null) return null;
        if (isExpired(entry, now)) {
            this.entries.remove(key);
            return null;
        }
        return entry.probe();
    }

    public void put(Key key, BlockPos start, BlockPos target, HunterPathNavigation.Probe probe, long now) {
        if (this.entries.size() >= MAX_ENTRIES) {
            this.entries.values().removeIf(entry -> isExpired(entry, now));
            if (this.entries.size() >= MAX_ENTRIES) this.entries.clear();
        }
        this.entries.put(key, new Entry(now, probe, BoundingBox.fromCorners(start, target).inflatedBy(CHANGE_MARGIN)));
    }

    public void blockChanged(BlockPos pos, long now) {
        if (this.entries.isEmpty() || (now == this.lastChangeTime && pos.equals(this.lastChangePos))) return;
        this.lastChangeTime = now;
        this.lastChangePos = pos.immutable();
        this.entries.values().removeIf(entry -> entry.area().isInside(pos));
    }

    private static boolean isExpired(Entry entry, long now) {
        return now < entry.time() || now - entry.time() >= TTL;
    }

    public record Key(long start, long target, int reachRange, float scale, int rules) {
    }

    private record Entry(long time, HunterPathNavigation.Probe probe, BoundingBox area) {
    }
}
