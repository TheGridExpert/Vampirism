package de.teamlapen.vampirism.common.world.entity.hunter.lantern;

import de.teamlapen.vampirism.common.core.ModVillage;
import de.teamlapen.vampirism.common.tags.ModEntityTags;
import de.teamlapen.vampirism.common.tags.ModItemTags;
import de.teamlapen.vampirism.common.world.entity.ai.behaviour.BallisticAim;
import de.teamlapen.vampirism.common.world.entity.ai.goals.CreeperLanternFearGoal;
import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.HunterSquad;
import de.teamlapen.vampirism.common.world.items.CrucifixItem;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;

public class HunterLantern {

    public static final double RADIUS = CreeperLanternFearGoal.RADIUS;
    private static final int CHECK_INTERVAL = 5;
    private static final double TRIGGER_MARGIN = 4.0D;
    private static final double CHARGED_TRIGGER_MARGIN = 8.0D;
    private static final double KEEP_MARGIN = 2.0D;
    private static final int LOWER_TICKS = 40;
    private static final int RAISE_TICKS = 6;
    private static final int URGENT_RAISE_TICKS = 2;
    private static final int FAILURE_GRACE = 4;
    private static final double CLOSING_SPEED = 0.02D;
    private static final float SWELL_DANGER = 0.4F;

    private final Hunter hunter;
    private long raisedAt = -1L;
    private long activeAt;
    private long lastNeeded;
    private String reason = "";
    private String lastSkip = "";
    private int uses;

    public HunterLantern(Hunter hunter) {
        this.hunter = hunter;
    }

    public static boolean isLantern(ItemStack stack) {
        return stack.is(ModItemTags.CREEPER_REPELLENT);
    }

    public static boolean isRepelled(LivingEntity entity) {
        return entity.is(ModEntityTags.HUNTER_THREAT_LANTERN_REPELLED);
    }

    public static boolean has(Hunter hunter) {
        return isLantern(hunter.getSheathedLantern()) || isLantern(hunter.getOffhandItem());
    }

    public static boolean ignores(Hunter hunter, LivingEntity entity) {
        if (!isRepelled(entity)) return false;
        if (has(hunter)) return true;
        HunterSquad squad = hunter.getSquad();
        return squad != null && squad.members().stream().anyMatch(HunterLantern::has);
    }

    public boolean isRaised() {
        return this.raisedAt >= 0L;
    }

    public boolean isActive() {
        return isRaised() && this.hunter.level().getGameTime() >= this.activeAt;
    }

    public long raisedFor(long now) {
        return isRaised() ? now - this.raisedAt : 0L;
    }

    public boolean canRaise() {
        return isLantern(this.hunter.getSheathedLantern()) && !(this.hunter.getOffhandItem().getItem() instanceof CrucifixItem);
    }

    public boolean isDangerous(Creeper creeper, long now) {
        if (creeper.isIgnited()) return true;
        if (creeper.getSwellDir() <= 0) return false;
        if (isRaised()) return now >= this.activeAt + FAILURE_GRACE;
        return !canRaise() || creeper.getSwelling(1.0F) >= SWELL_DANGER;
    }

    public void tick(ServerLevel level) {
        long now = level.getGameTime();
        if (!isRaised() && isLantern(this.hunter.getOffhandItem())) this.hunter.stowLantern();
        if (isRaised() && !isLantern(this.hunter.getOffhandItem())) this.raisedAt = -1L;
        if ((now + this.hunter.getId()) % CHECK_INTERVAL != 0) return;
        decide(level, now);
    }

    private void decide(ServerLevel level, long now) {
        List<LivingEntity> repelled = this.hunter.getBrain().getMemory(MemoryModuleType.NEAREST_LIVING_ENTITIES).orElse(List.of()).stream()
                .filter(entity -> entity.isAlive() && isRepelled(entity))
                .toList();

        LivingEntity trigger = null;
        boolean urgent = false;
        String why = "";
        for (LivingEntity creature : repelled) {
            double distance = this.hunter.distanceTo(creature);
            double triggerDistance = triggerDistance(creature);
            if (distance <= triggerDistance + KEEP_MARGIN) this.lastNeeded = now;
            if (distance > triggerDistance) continue;
            if (this.hunter.hasLineOfSight(creature)) this.hunter.getGaze().glanceAtRepelled(creature);
            if (isRaised() || (creature instanceof Creeper creeper && creeper.isIgnited())) continue;

            boolean swelling = creature instanceof Creeper creeper && creeper.getSwellDir() > 0;
            boolean inside = distance <= RADIUS;
            boolean closing = !inside && !swelling && isClosing(creature);
            if (!swelling && !inside && !closing) continue;
            if (isCovered(level, creature)) {
                this.lastSkip = "covered";
                continue;
            }
            if (!swelling && !isNearestRaiser(creature)) {
                this.lastSkip = "not nearest";
                continue;
            }
            if (trigger == null || (swelling && !urgent)) {
                trigger = creature;
                urgent = swelling;
                why = swelling ? "swelling" : inside ? "inside" : "closing";
            }
        }

        if (isRaised()) {
            if (now - this.lastNeeded >= LOWER_TICKS) lower();
            return;
        }
        if (trigger == null) return;
        if (!canRaise()) {
            this.lastSkip = isLantern(this.hunter.getSheathedLantern()) ? "crucifix" : "no lantern";
            return;
        }
        raise(now, urgent, why);
    }

    private static double triggerDistance(LivingEntity creature) {
        return RADIUS + (creature instanceof Creeper creeper && creeper.isPowered() ? CHARGED_TRIGGER_MARGIN : TRIGGER_MARGIN);
    }

    private boolean isClosing(LivingEntity creature) {
        if (closingSpeed(creature, this.hunter) > CLOSING_SPEED) return true;
        HunterSquad squad = this.hunter.getSquad();
        if (squad == null) return false;
        for (Hunter member : squad.members()) {
            if (member != this.hunter && member.distanceTo(this.hunter) <= RADIUS && closingSpeed(creature, member) > CLOSING_SPEED) return true;
        }
        return false;
    }

    private static double closingSpeed(LivingEntity creature, LivingEntity target) {
        Vec3 toTarget = target.position().subtract(creature.position());
        Vec3 flat = new Vec3(toTarget.x, 0.0D, toTarget.z);
        if (flat.lengthSqr() < 1.0E-6D) return 0.0D;
        Vec3 motion = BallisticAim.observedStep(creature).subtract(BallisticAim.observedStep(target));
        return new Vec3(motion.x, 0.0D, motion.z).dot(flat.normalize());
    }

    private boolean isCovered(ServerLevel level, LivingEntity creature) {
        Vec3 position = creature.position();
        BlockPos center = BlockPos.containing(position);
        boolean block = level.getPoiManager().getInRange(type -> type.is(ModVillage.CREEPER_REPELLENT), center, Mth.ceil(RADIUS), PoiManager.Occupancy.ANY)
                .anyMatch(poi -> poi.getPos().getCenter().distanceTo(position) <= RADIUS);
        if (block) return true;
        return !level.getEntitiesOfClass(LivingEntity.class, new AABB(position, position).inflate(RADIUS), entity -> entity != this.hunter
                && entity.distanceTo(creature) <= RADIUS
                && (entity instanceof Hunter other ? other.getLantern().isRaised() : CreeperLanternFearGoal.isLanternSource(entity))).isEmpty();
    }

    private boolean isNearestRaiser(LivingEntity creature) {
        HunterSquad squad = this.hunter.getSquad();
        if (squad == null) return true;
        double own = this.hunter.distanceToSqr(creature);
        double reach = triggerDistance(creature);
        for (Hunter member : squad.members()) {
            if (member == this.hunter || !member.isAlive() || !member.getLantern().canRaise()) continue;
            double distance = member.distanceToSqr(creature);
            if (distance <= reach * reach && (distance < own || (distance == own && member.getId() < this.hunter.getId()))) return false;
        }
        return true;
    }

    private void raise(long now, boolean urgent, String why) {
        if (!this.hunter.raiseLantern()) return;
        this.raisedAt = now;
        this.activeAt = now + (urgent ? URGENT_RAISE_TICKS : RAISE_TICKS);
        this.lastNeeded = now;
        this.reason = why;
        this.lastSkip = "";
        this.uses++;
        this.hunter.swing(InteractionHand.OFF_HAND, true);
    }

    public void lower() {
        if (!isRaised()) return;
        this.raisedAt = -1L;
        this.hunter.stowLantern();
    }

    public String describe(long now) {
        if (!has(this.hunter)) return "Lantern: none";
        String state;
        if (isRaised()) {
            state = (isActive() ? "raised " : "raising ") + raisedFor(now) + "t (" + this.reason + ")";
        } else {
            state = "on belt";
        }
        String skip = !isRaised() && !this.lastSkip.isEmpty() ? " | not raised: " + this.lastSkip : "";
        return "Lantern: " + state + " | uses " + this.uses + skip;
    }
}
