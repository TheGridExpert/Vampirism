package de.teamlapen.vampirism.common.world.entity.ai.behaviour;

import net.minecraft.world.item.component.ChargedProjectiles;
import net.minecraft.core.component.DataComponents;
import com.google.common.collect.ImmutableMap;
import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.behavior.Behavior;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;

public class ReloadCrossbow extends Behavior<Hunter> {

    private static final int TIMEOUT = 200;

    public ReloadCrossbow() {
        super(ImmutableMap.of(MemoryModuleType.ATTACK_TARGET, MemoryStatus.VALUE_ABSENT), TIMEOUT);
    }

    @Override
    protected boolean checkExtraStartConditions(ServerLevel level, Hunter hunter) {
        return needsReload(hunter) && !hunter.isUsingItem();
    }

    @Override
    protected boolean canStillUse(ServerLevel level, Hunter hunter, long gameTime) {
        return needsReload(hunter);
    }

    @Override
    protected void start(ServerLevel level, Hunter hunter, long gameTime) {
        ItemStack crossbow = hunter.getItemInHand(hand(hunter));
        if (CrossbowItem.isCharged(crossbow)) crossbow.remove(DataComponents.CHARGED_PROJECTILES);
        hunter.startUsingItem(hand(hunter));
        hunter.setChargingCrossbow(true);
    }

    @Override
    protected void tick(ServerLevel level, Hunter hunter, long gameTime) {
        if (!hunter.isUsingItem()) {
            hunter.startUsingItem(hand(hunter));
            return;
        }
        if (hunter.getTicksUsingItem() >= CrossbowItem.getChargeDuration(hunter.getUseItem(), hunter)) {
            hunter.releaseUsingItem();
        }
    }

    @Override
    protected void stop(ServerLevel level, Hunter hunter, long gameTime) {
        if (hunter.isUsingItem()) hunter.stopUsingItem();
        hunter.setChargingCrossbow(false);
    }

    private static boolean needsReload(Hunter hunter) {
        if (!hunter.isRangedClass() || hunter.isInvisible()) return false;
        if (!hunter.isHolding(stack -> stack.getItem() instanceof CrossbowItem)) return false;
        ItemStack crossbow = hunter.getItemInHand(hand(hunter));
        if (hunter.getProjectile(crossbow).isEmpty()) return false;
        if (!CrossbowItem.isCharged(crossbow)) return true;
        int magazine = Hunter.magazineSize(crossbow);
        return magazine > 1 && crossbow.getOrDefault(DataComponents.CHARGED_PROJECTILES, ChargedProjectiles.EMPTY).itemCopies().size() <= magazine / 2;
    }

    private static InteractionHand hand(Hunter hunter) {
        return ProjectileUtil.getWeaponHoldingHand(hunter, item -> item instanceof CrossbowItem);
    }
}
