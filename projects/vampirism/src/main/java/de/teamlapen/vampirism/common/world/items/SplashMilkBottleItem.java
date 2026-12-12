package de.teamlapen.vampirism.common.world.items;

import de.teamlapen.vampirism.common.world.entity.ThrowableItemEntity;
import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import de.teamlapen.vampirism.common.world.entity.hunter.brain.HunterComrades;
import net.minecraft.core.Direction;
import net.minecraft.core.Position;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.throwableitemprojectile.AbstractThrownPotion;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ProjectileItem;
import net.minecraft.world.item.ThrowablePotionItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;

public class SplashMilkBottleItem extends Item implements ThrowableItemEntity.IVampirismThrowableItem, ProjectileItem {

    private static final double SPLASH_RANGE = AbstractThrownPotion.SPLASH_RANGE;
    private static final int MILK_COLOR = 0xF4F4F4;

    public SplashMilkBottleItem(Properties properties) {
        super(properties);
    }

    @Override
    public void onImpact(ThrowableItemEntity entity, ItemStack stack, HitResult impact, boolean remote) {
        if (remote) return;
        Entity owner = entity.getOwner();
        AABB area = entity.getBoundingBox().inflate(SPLASH_RANGE, 2.0D, SPLASH_RANGE);
        for (LivingEntity target : entity.level().getEntitiesOfClass(LivingEntity.class, area, target -> entity.distanceToSqr(target) < SPLASH_RANGE * SPLASH_RANGE)) {
            if (owner instanceof Hunter hunter && target != hunter && !HunterComrades.isAlly(hunter, target)) continue;
            target.removeAllEffects();
        }
        entity.level().levelEvent(LevelEvent.PARTICLES_SPELL_POTION_SPLASH, entity.blockPosition(), MILK_COLOR);
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.SPLASH_POTION_THROW, SoundSource.NEUTRAL, 0.5F, 0.4F / (player.getRandom().nextFloat() * 0.4F + 0.8F));
        if (level instanceof ServerLevel serverLevel) {
            Projectile.spawnProjectileFromRotation(ThrowableItemEntity::new, serverLevel, stack, player, -20.0F, ThrowablePotionItem.PROJECTILE_SHOOT_POWER, 1.0F);
        }
        player.awardStat(Stats.ITEM_USED.get(this));
        stack.consume(1, player);

        return InteractionResult.SUCCESS;
    }

    @Override
    public Projectile asProjectile(Level level, Position pos, ItemStack stack, Direction direction) {
        return new ThrowableItemEntity(level, pos.x(), pos.y(), pos.z(), stack.copy());
    }
}
