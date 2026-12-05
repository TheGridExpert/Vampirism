package de.teamlapen.vampirism.common.world.entity.ai.navigation;

import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;

public final class LeapPhysics {

    public static final double JUMP_VELOCITY = 0.42D;
    public static final double GRAVITY = 0.08D;
    public static final double DRAG = 0.98D;
    public static final int MAX_TICKS = 60;
    private static final double EDGE_MARGIN = 0.15D;
    private static final double SWEEP_STEP = 0.25D;
    public static final double APEX = apex();

    public static int airTicks(double rise) {
        if (rise > APEX) return -1;
        double y = 0.0D;
        double velocity = JUMP_VELOCITY;
        for (int tick = 1; tick <= MAX_TICKS; tick++) {
            double next = y + velocity;
            if (velocity < 0.0D && next <= rise) return tick;
            y = next;
            velocity = (velocity - GRAVITY) * DRAG;
        }
        return -1;
    }

    public static int riseTicks(double height) {
        double y = 0.0D;
        double velocity = JUMP_VELOCITY;
        for (int tick = 1; tick <= MAX_TICKS; tick++) {
            if (velocity <= 0.0D) return -1;

            y += velocity;
            velocity = (velocity - GRAVITY) * DRAG;

            if (y >= height) {
                return tick;
            }
        }

        return -1;
    }

    public static double footing(double halfWidth, double dirX, double dirZ) {
        return (0.5D + halfWidth) / Math.max(Math.abs(dirX), Math.abs(dirZ));
    }

    public static double takeoffEdge(double halfWidth, double dirX, double dirZ) {
        return footing(halfWidth, dirX, dirZ) - EDGE_MARGIN;
    }

    public static double landingReach(double halfWidth, double dirX, double dirZ) {
        return takeoffEdge(halfWidth, dirX, dirZ);
    }

    public static LongList sweptColumns(int fromX, int fromZ, int toX, int toZ, double halfWidth) {
        double dx = toX - fromX;
        double dz = toZ - fromZ;
        int samples = Math.max(1, Mth.ceil(Math.sqrt(dx * dx + dz * dz) / SWEEP_STEP));
        LongSet seen = new LongOpenHashSet();
        LongList columns = new LongArrayList();
        for (int i = 0; i <= samples; i++) {
            double part = (double) i / samples;
            double centerX = fromX + 0.5D + dx * part;
            double centerZ = fromZ + 0.5D + dz * part;
            for (int x = Mth.floor(centerX - halfWidth); x <= Mth.floor(centerX + halfWidth); x++) {
                for (int z = Mth.floor(centerZ - halfWidth); z <= Mth.floor(centerZ + halfWidth); z++) {
                    long column = BlockPos.asLong(x, 0, z);
                    if (seen.add(column)) columns.add(column);
                }
            }
        }
        return columns;
    }

    private static double apex() {
        double y = 0.0D;
        double velocity = JUMP_VELOCITY;
        while (velocity > 0.0D) {
            y += velocity;
            velocity = (velocity - GRAVITY) * DRAG;
        }

        return y;
    }
}
