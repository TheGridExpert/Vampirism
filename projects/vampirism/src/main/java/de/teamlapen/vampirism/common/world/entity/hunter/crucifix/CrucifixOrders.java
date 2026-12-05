package de.teamlapen.vampirism.common.world.entity.hunter.crucifix;

import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

public class CrucifixOrders {

    private static final double COVER_RAISE_SHARE = 0.7D;

    private final Map<Hunter, Order> orders = new HashMap<>();

    public void clear() {
        this.orders.clear();
    }

    public void put(Hunter carrier, Order order) {
        this.orders.put(carrier, order);
    }

    public @Nullable Order get(Hunter carrier, long now) {
        Order order = this.orders.get(carrier);
        if (order == null) return null;
        if (now > order.until() || !order.enemy().isAlive() || (order.protege() != null && !order.protege().isAlive())) {
            this.orders.remove(carrier);
            return null;
        }
        return order;
    }

    public boolean isOrdered(Hunter carrier) {
        return this.orders.containsKey(carrier);
    }

    public enum Kind {
        COVER,
        REAR,
        FLIGHT
    }

    public record Order(Kind kind, @Nullable Hunter protege, LivingEntity enemy, long until) {

        public boolean shouldRaise(double radius) {
            if (this.kind != Kind.COVER || this.protege == null) return true;
            return this.enemy.distanceTo(this.protege) < radius * COVER_RAISE_SHARE;
        }

        public String describe() {
            String enemyName = nameOf(this.enemy);
            return switch (this.kind) {
                case COVER -> "cover " + (this.protege != null ? nameOf(this.protege) : "-") + " from " + enemyName;
                case REAR -> "guard rear from " + enemyName;
                case FLIGHT -> "cover flight from " + enemyName;
            };
        }

        private static String nameOf(LivingEntity entity) {
            return entity.getType().getDescription().getString().toLowerCase(Locale.ROOT);
        }
    }
}
