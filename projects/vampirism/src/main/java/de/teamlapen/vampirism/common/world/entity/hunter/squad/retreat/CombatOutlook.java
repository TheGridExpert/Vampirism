package de.teamlapen.vampirism.common.world.entity.hunter.squad.retreat;

import de.teamlapen.vampirism.common.world.entity.QuarrelEntity;
import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import de.teamlapen.vampirism.common.world.entity.hunter.brain.HunterThreats;
import de.teamlapen.vampirism.common.world.entity.hunter.crucifix.HunterCrucifix;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.SquadContext;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.UnreachableThreats;
import de.teamlapen.vampirism.common.world.items.CrucifixItem;
import de.teamlapen.vampirism.common.world.items.crossbow.HunterCrossbowItem;
import de.teamlapen.vampirism.common.world.items.crossbow.QuarrelItem;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;

import java.util.List;

public final class CombatOutlook {

    private static final double ALCHEMIST_FACTOR = 1.1D;
    private static final double CRUCIFIX_FACTOR = 1.1D;
    private static final double TICKS_PER_SECOND = 20.0D;
    private static final double MELEE_INTERVAL = 20.0D;
    private static final double QUARREL_HIT_CHANCE = 0.6D;
    private static final int AIM_TICKS = 30;
    private static final int RECOVERY_TICKS = 20;
    private static final int FOLLOW_UP_RECOVERY_TICKS = 8;
    private static final double ALCHEMIST_DPS = 0.5D;
    private static final double ARROW_BASE_DAMAGE = 2.0D;
    private static final double MOB_ATTACK_INTERVAL = 20.0D;

    public static double ratio(SquadContext context, double morale) {
        List<Hunter> members = context.members();
        double armor = 0.0D;
        double toughness = 0.0D;
        for (Hunter member : members) {
            armor += member.getArmorValue();
            toughness += member.getAttributeValue(Attributes.ARMOR_TOUGHNESS);
        }
        armor /= Math.max(1, members.size());
        toughness /= Math.max(1, members.size());

        double threatHealth = 0.0D;
        double threatDps = 0.0D;
        for (LivingEntity threat : context.threats()) {
            threatHealth += threat.getHealth();
            threatDps += damagePerSecond(threat, armor, toughness);
        }
        double fightableHealth = threatHealth;
        for (UnreachableThreats.Entry entry : context.squad().unreachable().active()) {
            switch (entry.response()) {
                case MEET, LURE, BYPASS -> {
                    threatHealth += entry.enemy().getHealth();
                    threatDps += damagePerSecond(entry.enemy(), armor, toughness);
                }
                case COVER -> threatDps += damagePerSecond(entry.enemy(), armor, toughness);
                default -> {
                }
            }
        }
        if (threatHealth <= 0.0D || threatDps <= 0.0D) return Double.POSITIVE_INFINITY;

        double ownHealth = 0.0D;
        double ownDps = 0.0D;
        int alchemists = 0;
        int carriers = 0;
        for (Hunter member : members) {
            if (member.isAlchemistClass() && !member.isOutOfPotions()) alchemists++;
            if (HunterCrucifix.isUsable(member)) carriers++;
            if (member.isWounded()) continue;
            ownHealth += member.getHealth();
            ownDps += damagePerSecond(member) * engageableShare(member, context.threats(), fightableHealth);
        }
        ownHealth *= Math.pow(ALCHEMIST_FACTOR, alchemists);
        if (context.threats().stream().anyMatch(CrucifixItem::isAffected)) ownHealth *= Math.pow(CRUCIFIX_FACTOR, carriers);
        return ownHealth * ownDps / (threatHealth * threatDps) * morale;
    }

    private static double engageableShare(Hunter hunter, List<LivingEntity> threats, double totalHealth) {
        if (totalHealth <= 0.0D) return 1.0D;
        double engageable = 0.0D;
        for (LivingEntity threat : threats) {
            if (HunterThreats.canEngage(hunter, threat)) engageable += threat.getHealth();
        }
        return engageable / totalHealth;
    }

    private static double damagePerSecond(LivingEntity threat, double armor, double toughness) {
        double hit = HunterThreats.calculateDamageWeight(threat);
        double absorbed = Mth.clamp(armor - 4.0D * hit / (toughness + 8.0D), armor * 0.2D, 20.0D);
        return hit * (1.0D - absorbed / 25.0D) * TICKS_PER_SECOND / MOB_ATTACK_INTERVAL;
    }

    public static double damagePerSecond(Hunter hunter) {
        if (hunter.isAlchemistClass()) return ALCHEMIST_DPS;
        if (hunter.isRangedClass()) return shootingDamagePerSecond(hunter);
        return meleeDamage(hunter) * TICKS_PER_SECOND / MELEE_INTERVAL;
    }

    private static double meleeDamage(Hunter hunter) {
        double damage = hunter.getAttributeValue(Attributes.ATTACK_DAMAGE);
        if (!hunter.getMainHandItem().isEmpty()) return damage;
        double[] bonus = {0.0D};
        hunter.getSheathedWeapon(0).forEachModifier(EquipmentSlot.MAINHAND, (attribute, modifier) -> {
            if (attribute.is(Attributes.ATTACK_DAMAGE) && modifier.operation() == AttributeModifier.Operation.ADD_VALUE) bonus[0] += modifier.amount();
        });
        return damage + bonus[0];
    }

    private static double shootingDamagePerSecond(Hunter hunter) {
        ItemStack crossbow = hunter.getMainHandItem().getItem() instanceof CrossbowItem ? hunter.getMainHandItem() : hunter.getSheathedWeapon(0);
        if (!(crossbow.getItem() instanceof CrossbowItem)) return 0.0D;
        ItemStack projectile = hunter.getQuarrel(crossbow);
        double speed = crossbow.getItem() instanceof HunterCrossbowItem hunterCrossbow ? hunterCrossbow.getProjectileSpeed(projectile, Hunter.ARROW_VELOCITY) : Hunter.ARROW_VELOCITY;
        double base = projectile.getItem() instanceof QuarrelItem quarrel ? QuarrelEntity.launchBaseDamage(quarrel.properties()) : ARROW_BASE_DAMAGE;
        int magazine = Hunter.magazineSize(crossbow);
        double cycle = (double) CrossbowItem.getChargeDuration(crossbow, hunter) / magazine + AIM_TICKS + (magazine > 1 ? FOLLOW_UP_RECOVERY_TICKS : RECOVERY_TICKS);
        return Math.ceil(speed * base) * QUARREL_HIT_CHANCE * TICKS_PER_SECOND / cycle;
    }
}
