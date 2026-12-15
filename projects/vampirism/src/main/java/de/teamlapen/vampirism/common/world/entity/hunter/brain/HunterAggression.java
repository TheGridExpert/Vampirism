package de.teamlapen.vampirism.common.world.entity.hunter.brain;

import de.teamlapen.vampirism.api.util.VIdentifier;
import de.teamlapen.vampirism.common.tags.ModEntityTags;
import de.teamlapen.vampirism.common.util.Helper;
import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

import java.util.Map;
import java.util.WeakHashMap;

public class HunterAggression {

    private static final Identifier PROVOKED_RANGE = VIdentifier.mod("hunter_provoked_range");
    private static final double PROVOKED_RANGE_MARGIN = 8.0D;
    private static final double MAX_PROVOKED_RANGE = 48.0D;
    private static final long PROVOKED_TICKS = 300L;
    private static final Map<Mob, Long> PROVOKED_UNTIL = new WeakHashMap<>();

    public static boolean targetsHunters(Mob mob) {
        if (mob instanceof Hunter || mob.is(ModEntityTags.HUNTER)) return false;
        if (HunterThreats.isExplosive(mob) || HunterThreats.isAvoided(mob)) return false;

        return mob instanceof Monster || Helper.isVampire(mob);
    }

    public static @Nullable LivingEntity findCloserHunter(ServerLevel level, Mob mob, TargetingConditions conditions, AABB searchArea, @Nullable LivingEntity current) {
        if (!targetsHunters(mob)) return current;

        Hunter hunter = level.getNearestEntity(level.getEntitiesOfClass(Hunter.class, searchArea, _ -> true), conditions, mob, mob.getX(), mob.getEyeY(), mob.getZ());
        if (hunter == null) return current;
        if (current == null || mob.distanceToSqr(hunter) < mob.distanceToSqr(current)) return hunter;

        return current;
    }

    public static void onHurtByHunter(Mob mob, Hunter hunter) {
        if (!targetsHunters(mob) || !mob.isAlive()) return;
        AttributeInstance range = mob.getAttribute(Attributes.FOLLOW_RANGE);
        if (range == null) return;
        AttributeModifier current = range.getModifier(PROVOKED_RANGE);
        double currentExtra = current != null ? current.amount() : 0.0D;
        double wanted = Math.min(MAX_PROVOKED_RANGE, mob.distanceTo(hunter) + PROVOKED_RANGE_MARGIN);
        double extra = Math.max(currentExtra, wanted - (range.getValue() - currentExtra));
        if (extra > 0.0D) range.addOrUpdateTransientModifier(new AttributeModifier(PROVOKED_RANGE, extra, AttributeModifier.Operation.ADD_VALUE));
        PROVOKED_UNTIL.put(mob, mob.level().getGameTime() + PROVOKED_TICKS);
        LivingEntity target = mob.getTarget();
        if (target == null || !target.isAlive()) mob.setTarget(hunter);
    }

    public static void tick(Mob mob) {
        if (PROVOKED_UNTIL.isEmpty()) return;
        Long until = PROVOKED_UNTIL.get(mob);
        if (until == null || mob.level().getGameTime() < until) return;
        PROVOKED_UNTIL.remove(mob);
        AttributeInstance range = mob.getAttribute(Attributes.FOLLOW_RANGE);
        if (range != null) range.removeModifier(PROVOKED_RANGE);
    }
}
