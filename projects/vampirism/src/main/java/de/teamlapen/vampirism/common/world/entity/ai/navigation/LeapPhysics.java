package de.teamlapen.vampirism.common.world.entity.ai.navigation;

public final class LeapPhysics {

    public static final double JUMP_VELOCITY = 0.42D;
    public static final double MAX_SPEED = 0.3D;
    public static final double MIN_SPEED = 0.1D;
    public static final double MAX_RISE = 1.125D;
    private static final double GRAVITY = 0.08D;
    private static final double DRAG = 0.98D;
    private static final int MAX_TICKS = 40;
    private static final double EDGE_MARGIN = 0.15D;
    private static final double REACH_FACTOR = 0.9D;
    public static final double APEX = apex();

    public static int airTicks(double rise) {
        double y = 0.0D;
        double velocity = JUMP_VELOCITY;
        for (int tick = 1; tick <= MAX_TICKS; tick++) {
            double step = velocity;
            y += step;
            velocity = (velocity - GRAVITY) * DRAG;

            if (step < 0.0D && y <= rise) {
                return tick;
            }
        }

        return MAX_TICKS;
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

    public static boolean canLeap(double distance, double rise, double halfWidth, double dirX, double dirZ) {
        if (rise > MAX_RISE) return false;

        double edge = takeoffEdge(halfWidth, dirX, dirZ);
        return distance - edge - edge / 2.0D <= MAX_SPEED * airTicks(rise) * REACH_FACTOR;
    }

    public static boolean isWithinReach(double flat, double rise) {
        return flat <= MAX_SPEED * airTicks(rise) * REACH_FACTOR;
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
