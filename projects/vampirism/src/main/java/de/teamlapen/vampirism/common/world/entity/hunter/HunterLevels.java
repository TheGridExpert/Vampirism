package de.teamlapen.vampirism.common.world.entity.hunter;

import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntitySpawnReason;

public final class HunterLevels {

    public static final int CAMP_LORDS = 1;
    public static final int OUTPOST_LORDS = 3;
    private static final int MIN_RAID_LORDS = 2;
    private static final float LORD_TIER_WIDTH = 0.5F;

    public static float skew(Difficulty difficulty) {
        return switch (difficulty) {
            case PEACEFUL -> 2.25F;
            case EASY -> 1.75F;
            case NORMAL -> 1.0F;
            case HARD -> 0.5F;
        };
    }

    public static int lordsFor(EntitySpawnReason reason) {
        return switch (reason) {
            case SPAWNER -> CAMP_LORDS;
            case NATURAL, STRUCTURE -> OUTPOST_LORDS;
            default -> Hunter.MAX_LORD_LEVEL;
        };
    }

    public static int raidLords(int raidLevel) {
        return Mth.clamp(raidLevel + 1, MIN_RAID_LORDS, Hunter.MAX_LORD_LEVEL);
    }

    public static float lordChance(float skew, int maxLord) {
        return 1.0F - split(skew, maxLord);
    }

    public static float squadLordChance(float skew, int maxLord, int size) {
        return Math.min(1.0F, lordChance(skew, maxLord) * size);
    }

    public static int roll(RandomSource random, float skew, int maxLord, boolean lord) {
        float split = split(skew, maxLord);
        float quantile = lord ? split + random.nextFloat() * (1.0F - split) : random.nextFloat() * split;
        double position = Math.pow(quantile, skew) * top(maxLord);
        if (!lord) return Mth.clamp(Hunter.MIN_LEVEL + (int) position, Hunter.MIN_LEVEL, Hunter.MAX_LEVEL);
        int lordLevel = 1 + (int) ((position - Hunter.MAX_LEVEL) / LORD_TIER_WIDTH);
        return Hunter.MAX_LEVEL + Mth.clamp(lordLevel, 1, maxLord);
    }

    private static float split(float skew, int maxLord) {
        return (float) Math.pow(Hunter.MAX_LEVEL / top(maxLord), 1.0D / skew);
    }

    private static double top(int maxLord) {
        return Hunter.MAX_LEVEL + maxLord * LORD_TIER_WIDTH;
    }
}
