package de.teamlapen.vampirism.common.world.entity.hunter.crucifix;

import de.teamlapen.vampirism.api.world.items.IItemWithTier;
import de.teamlapen.vampirism.common.core.ModMemoryTypes;
import de.teamlapen.vampirism.common.world.entity.ai.behaviour.BallisticAim;
import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import de.teamlapen.vampirism.common.world.entity.hunter.brain.HunterAi;
import de.teamlapen.vampirism.common.world.entity.hunter.brain.HunterThreats;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.HunterSquad;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.firing.FiringGround;
import de.teamlapen.vampirism.common.world.items.CrucifixItem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.util.Unit;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.level.pathfinder.PathfindingContext;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.StringJoiner;

public class HunterCrucifix {

    private static final int CHECK_INTERVAL = 2;
    private static final int RAISE_TICKS = 4;
    private static final int PULSE_INTERVAL = 10;
    private static final double PULSE_STRENGTH = 0.5D;
    private static final int IDLE_LOWER_TICKS = 20;
    private static final int HANDOFF_TICKS = 5;
    private static final double REACH_HORIZON = 12.0D;
    private static final double POINT_BLANK = 2.0D;
    private static final double RANGED_IGNORE_DISTANCE = 4.0D;
    private static final float WARRIOR_HEALTH = 0.6F;
    private static final double STRONGER_RATIO = 1.5D;
    private static final int CROWD_SIZE = 3;
    private static final double CLOSING_SPEED = 0.02D;
    private static final double MELEE_INFLATE = 0.83D;
    private static final double PLAYER_AIM_COS = Math.cos(Math.toRadians(30.0D));
    private static final double RANGED_KEEP_DISTANCE = 7.5D;
    private static final double ALCHEMIST_KEEP_DISTANCE = 5.0D;
    private static final double FALLBACK_DISTANCE = 6.0D;
    private static final int FALLBACK_COOLDOWN = 40;
    private static final int GAZE_TICKS = 3;
    private static final double RING_DENSITY = 6.0D;
    private static final int MIN_RING_POINTS = 16;
    private static final double RING_LIFT = 0.2D;
    private static final float RAISE_VOLUME = 0.7F;
    private static final float RAISE_PITCH = 1.5F;

    private final Hunter hunter;
    private long raisedAt = -1L;
    private long pushAt;
    private long nextPulse;
    private int idleTicks;
    private int holdTicks;
    private int cooldownTicks;
    private double radius;
    private String trigger = "";
    private int uses;
    private int pulses;
    private @Nullable Block lastBlock;
    private final int[] blockCounts = new int[Block.values().length];
    private float raise;
    private float raiseO;

    public HunterCrucifix(Hunter hunter) {
        this.hunter = hunter;
    }

    public static boolean isReady(Hunter hunter) {
        return hunter.getSheathedCrucifix().getItem() instanceof CrucifixItem && !hunter.getBrain().hasMemoryValue(ModMemoryTypes.CRUCIFIX_COOLDOWN.get()) && !hunter.getCrucifix().isRaised();
    }

    public static boolean isUsable(Hunter hunter) {
        return isReady(hunter) || hunter.getCrucifix().isRaised();
    }

    public static double rangeOf(Hunter hunter) {
        ItemStack stack = hunter.getCrucifix().isRaised() ? hunter.getOffhandItem() : hunter.getSheathedCrucifix();
        return stack.getItem() instanceof CrucifixItem item ? CrucifixItem.getRange(item.getVampirismTier()) : 0.0D;
    }

    public boolean isRaised() {
        return this.raisedAt >= 0L;
    }

    public double radius() {
        return isRaised() ? this.radius : 0.0D;
    }

    public long heldTicks(long now) {
        return isRaised() ? now - this.raisedAt : 0L;
    }

    public int holdLimit() {
        return this.holdTicks;
    }

    public boolean covers(LivingEntity enemy, long now) {
        if (!isRaised() || this.raisedAt + this.holdTicks - now <= HANDOFF_TICKS) return false;
        return this.hunter.distanceTo(enemy) <= this.radius;
    }

    public void tick(ServerLevel level) {
        long now = level.getGameTime();
        if (isRaised()) {
            tickRaised(level, now);
            return;
        }
        if (this.hunter.getOffhandItem().getItem() instanceof CrucifixItem) this.hunter.lowerCrucifix();
        if ((now + this.hunter.getId()) % CHECK_INTERVAL != 0) return;
        decide(level, now);
    }

    public void clientTick() {
        this.raiseO = this.raise;
        this.raise = this.hunter.getOffhandItem().getItem() instanceof CrucifixItem ? Math.min(1.0F, this.raise + 1.0F / RAISE_TICKS) : 0.0F;
        if (this.raise == 0.0F) this.raiseO = 0.0F;
    }

    public float raise(float partialTick) {
        return Mth.lerp(partialTick, this.raiseO, this.raise);
    }

    private void decide(ServerLevel level, long now) {
        List<LivingEntity> nearby = findAffected();
        HunterSquad squad = this.hunter.getSquad();
        CrucifixOrders.Order order = squad != null ? squad.crucifixOrders().get(this.hunter, now) : null;
        if (nearby.isEmpty() && order == null) return;

        ItemStack sheathed = this.hunter.getSheathedCrucifix();
        if (!(sheathed.getItem() instanceof CrucifixItem item)) {
            block(Block.NO_CRUCIFIX);
            return;
        }
        if (this.hunter.getBrain().hasMemoryValue(ModMemoryTypes.CRUCIFIX_COOLDOWN.get())) {
            block(Block.COOLDOWN);
            return;
        }

        double range = CrucifixItem.getRange(item.getVampirismTier());
        if (order != null && order.shouldRaise(range)) {
            raise(level, now, item, order.describe());
            return;
        }
        if (nearby.isEmpty()) return;

        List<LivingEntity> crowd = new ArrayList<>();
        List<LivingEntity> dangerous = new ArrayList<>();
        boolean rangedOnly = false;
        for (LivingEntity enemy : nearby) {
            if (this.hunter.distanceTo(enemy) <= range && isClosingOnSquad(enemy, range)) crowd.add(enemy);
            Danger danger = assess(enemy, now);
            if (danger == Danger.DANGEROUS) dangerous.add(enemy);
            if (danger == Danger.RANGED) rangedOnly = true;
        }

        List<LivingEntity> triggers;
        String reason;
        if (crowd.size() >= CROWD_SIZE) {
            triggers = crowd;
            reason = "crowd of " + crowd.size();
        } else if (!dangerous.isEmpty() && (!this.hunter.isMeleeClass() || isPressed(dangerous))) {
            triggers = dangerous;
            reason = "self defense";
        } else {
            block(!dangerous.isEmpty() ? Block.HEALTHY_WARRIOR : rangedOnly ? Block.RANGED_ENEMY : Block.FAR);
            return;
        }
        if (isCoveredByOthers(triggers, now)) {
            block(Block.COVERED);
            return;
        }
        raise(level, now, item, reason);
    }

    private void raise(ServerLevel level, long now, CrucifixItem item, String reason) {
        ItemStack stack = this.hunter.raiseCrucifix();
        if (stack.isEmpty()) return;

        IItemWithTier.Tier tier = item.getVampirismTier();
        this.raisedAt = now;
        this.pushAt = now + RAISE_TICKS;
        this.nextPulse = this.pushAt + PULSE_INTERVAL;
        this.idleTicks = 0;
        this.radius = CrucifixItem.getRange(tier);
        this.holdTicks = holdLimit(tier);
        this.cooldownTicks = item.getCooldownTicks(stack);
        this.trigger = reason;
        this.lastBlock = null;
        this.uses++;
        level.playSound(null, this.hunter.getX(), this.hunter.getY(), this.hunter.getZ(), SoundEvents.BEACON_POWER_SELECT, this.hunter.getSoundSource(), RAISE_VOLUME, RAISE_PITCH);
    }

    private void tickRaised(ServerLevel level, long now) {
        ItemStack held = this.hunter.getOffhandItem();
        if (!(held.getItem() instanceof CrucifixItem item)) {
            finish();
            return;
        }

        List<LivingEntity> inRadius = findAffected().stream().filter(enemy -> this.hunter.distanceTo(enemy) <= this.radius).toList();
        if (now == this.pushAt) {
            item.activePush(level, this.hunter, held);
            showRing(level);
            afterPush(level, inRadius);
        } else if (now > this.pushAt && now >= this.nextPulse) {
            this.nextPulse = now + PULSE_INTERVAL;
            item.push(level, this.hunter, held, PULSE_STRENGTH, enemy -> closingSpeed(enemy, this.hunter) > CLOSING_SPEED);
            showRing(level);
            this.pulses++;
        }

        boolean approaching = inRadius.stream().anyMatch(enemy -> closingSpeed(enemy, this.hunter) > CLOSING_SPEED);
        this.idleTicks = approaching ? 0 : this.idleTicks + 1;
        if (!inRadius.isEmpty() && !this.hunter.getGaze().isCaptured()) {
            inRadius.stream().min(Comparator.comparingDouble(this.hunter::distanceToSqr)).ifPresent(nearest -> this.hunter.getGaze().capture(nearest, GAZE_TICKS));
        }

        if (now - this.raisedAt >= this.holdTicks || (now >= this.pushAt && this.idleTicks >= IDLE_LOWER_TICKS)) {
            this.hunter.lowerCrucifix();
            finish();
        }
    }

    private void finish() {
        this.raisedAt = -1L;
        this.hunter.getBrain().setMemoryWithExpiry(ModMemoryTypes.CRUCIFIX_COOLDOWN.get(), Unit.INSTANCE, this.cooldownTicks);
    }

    private void afterPush(ServerLevel level, List<LivingEntity> repelled) {
        if (this.hunter.isMeleeClass() || repelled.isEmpty()) return;
        Brain<Hunter> brain = this.hunter.getBrain();
        if (brain.hasMemoryValue(ModMemoryTypes.SQUAD_POSITION.get()) || brain.hasMemoryValue(ModMemoryTypes.SQUAD_WITHDRAW.get())) return;

        LivingEntity enemy = repelled.stream().min(Comparator.comparingDouble(this.hunter::distanceToSqr)).orElseThrow();
        double keep = this.hunter.isAlchemistClass() ? ALCHEMIST_KEEP_DISTANCE : RANGED_KEEP_DISTANCE;
        if (this.hunter.distanceTo(enemy) >= keep) return;

        Vec3 rear = findRearCenter();
        Vec3 away = horizontal((rear != null ? rear : this.hunter.position()).subtract(enemy.position()));
        if (away == null) away = horizontal(this.hunter.position().subtract(enemy.position()));
        if (away == null) return;

        Vec3 point = enemy.position().add(away.scale(FALLBACK_DISTANCE));
        BlockPos spot = new FiringGround(level, new PathfindingContext(level, this.hunter)).findSpot(point.x, point.z, this.hunter.getY());
        brain.setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(spot != null ? spot : BlockPos.containing(point), Hunter.RUN_SPEED, 0));
        brain.setMemoryWithExpiry(ModMemoryTypes.REPOSITIONING_COOLDOWN.get(), Unit.INSTANCE, FALLBACK_COOLDOWN);
    }

    private @Nullable Vec3 findRearCenter() {
        HunterSquad squad = this.hunter.getSquad();
        if (squad == null) return null;
        List<Hunter> others = squad.members().stream().filter(member -> member != this.hunter && member.isAlive()).toList();
        List<Hunter> backline = others.stream().filter(member -> !member.isMeleeClass()).toList();
        List<Hunter> anchor = backline.isEmpty() ? others : backline;
        if (anchor.isEmpty()) return null;
        double x = 0.0D;
        double z = 0.0D;
        for (Hunter member : anchor) {
            x += member.getX();
            z += member.getZ();
        }
        return new Vec3(x / anchor.size(), this.hunter.getY(), z / anchor.size());
    }

    private void showRing(ServerLevel level) {
        int points = Math.max(MIN_RING_POINTS, Mth.ceil(this.radius * RING_DENSITY));
        for (int i = 0; i < points; i++) {
            double angle = Math.PI * 2.0D * i / points;
            level.sendParticles(ParticleTypes.END_ROD, this.hunter.getX() + Math.cos(angle) * this.radius, this.hunter.getY() + RING_LIFT, this.hunter.getZ() + Math.sin(angle) * this.radius, 1, 0.0D, 0.0D, 0.0D, 0.0D);
        }
    }

    private List<LivingEntity> findAffected() {
        return this.hunter.getBrain().getMemory(MemoryModuleType.NEAREST_LIVING_ENTITIES).orElse(List.of()).stream()
                .filter(entity -> entity.isAlive() && CrucifixItem.isAffected(entity) && HunterAi.isEnemy(entity, this.hunter) && !HunterThreats.isDistraction(this.hunter, entity))
                .toList();
    }

    private Danger assess(LivingEntity enemy, long now) {
        double distance = this.hunter.distanceTo(enemy);
        if (isRanged(enemy, now) && distance > RANGED_IGNORE_DISTANCE) return isTargetingHunter(enemy) ? Danger.RANGED : Danger.NONE;
        if (distance < POINT_BLANK) return Danger.DANGEROUS;
        if (!isTargetingHunter(enemy)) return Danger.NONE;
        double reach = reachOf(enemy);
        if (distance <= reach) return Danger.DANGEROUS;
        double closing = closingSpeed(enemy, this.hunter);
        if (closing > CLOSING_SPEED && (distance - reach) / closing <= REACH_HORIZON) return Danger.DANGEROUS;
        return Danger.NONE;
    }

    private boolean isPressed(List<LivingEntity> dangerous) {
        if (this.hunter.getHealth() < this.hunter.getMaxHealth() * WARRIOR_HEALTH || dangerous.size() >= 2) return true;
        double own = HunterThreats.calculatePower(this.hunter);
        return dangerous.stream().anyMatch(enemy -> HunterThreats.calculatePower(enemy) > own * STRONGER_RATIO);
    }

    private boolean isClosingOnSquad(LivingEntity enemy, double range) {
        if (closingSpeed(enemy, this.hunter) > CLOSING_SPEED) return true;
        HunterSquad squad = this.hunter.getSquad();
        if (squad == null) return false;
        for (Hunter member : squad.members()) {
            if (member != this.hunter && member.isAlive() && member.distanceTo(this.hunter) <= range && closingSpeed(enemy, member) > CLOSING_SPEED) return true;
        }
        return false;
    }

    private boolean isCoveredByOthers(List<LivingEntity> enemies, long now) {
        HunterSquad squad = this.hunter.getSquad();
        if (squad == null) return false;
        for (LivingEntity enemy : enemies) {
            boolean covered = false;
            for (Hunter member : squad.members()) {
                if (member != this.hunter && member.isAlive() && member.getCrucifix().covers(enemy, now)) {
                    covered = true;
                    break;
                }
            }
            if (!covered) return false;
        }
        return true;
    }

    private boolean isRanged(LivingEntity enemy, long now) {
        HunterSquad squad = this.hunter.getSquad();
        if (squad != null) return squad.unreachable().isShooter(enemy, now);
        return enemy.isHolding(stack -> stack.getItem() instanceof ProjectileWeaponItem);
    }

    private boolean isTargetingHunter(LivingEntity enemy) {
        if (enemy instanceof Mob mob) return mob.getTarget() == this.hunter;
        if (enemy instanceof Player player) {
            Vec3 toHunter = this.hunter.getEyePosition().subtract(player.getEyePosition());
            return toHunter.lengthSqr() > 1.0E-6D && player.getViewVector(1.0F).dot(toHunter.normalize()) >= PLAYER_AIM_COS;
        }
        return false;
    }

    private double reachOf(LivingEntity enemy) {
        if (enemy instanceof Player player) return player.entityInteractionRange() + this.hunter.getBbWidth() / 2.0D;
        return enemy.getBbWidth() / 2.0D + MELEE_INFLATE + this.hunter.getBbWidth() / 2.0D;
    }

    private static double closingSpeed(LivingEntity enemy, LivingEntity target) {
        Vec3 toTarget = horizontal(target.position().subtract(enemy.position()));
        if (toTarget == null) return 0.0D;
        Vec3 motion = BallisticAim.observedStep(enemy).subtract(BallisticAim.observedStep(target));
        double vx = motion.x;
        double vz = motion.z;
        return vx * toTarget.x + vz * toTarget.z;
    }

    private static @Nullable Vec3 horizontal(Vec3 vector) {
        Vec3 flat = new Vec3(vector.x, 0.0D, vector.z);
        return flat.lengthSqr() < 1.0E-4D ? null : flat.normalize();
    }

    private static int holdLimit(IItemWithTier.Tier tier) {
        return switch (tier) {
            case NORMAL -> 40;
            case ENHANCED -> 60;
            case ULTIMATE -> 80;
        };
    }

    private void block(Block reason) {
        this.lastBlock = reason;
        this.blockCounts[reason.ordinal()]++;
    }

    public String describe(long now) {
        ItemStack stack = isRaised() ? this.hunter.getOffhandItem() : this.hunter.getSheathedCrucifix();
        if (stack.isEmpty() && this.lastBlock == null) return "Crucifix: none";
        String name = stack.isEmpty() ? "none" : stack.getHoverName().getString();
        String state;
        if (isRaised()) {
            state = "raised " + (now - this.raisedAt) + "/" + this.holdTicks + "t (" + this.trigger + ")";
        } else if (this.hunter.getBrain().hasMemoryValue(ModMemoryTypes.CRUCIFIX_COOLDOWN.get())) {
            state = "cooldown " + this.hunter.getBrain().getTimeUntilExpiry(ModMemoryTypes.CRUCIFIX_COOLDOWN.get()) + "t";
        } else {
            state = stack.isEmpty() ? "-" : "ready";
        }
        String text = "Crucifix: " + name + " | " + state + " | uses " + this.uses + ", pulses " + this.pulses;
        if (this.lastBlock == null) return text;
        StringJoiner counts = new StringJoiner(", ");
        for (Block reason : Block.values()) {
            if (this.blockCounts[reason.ordinal()] > 0) counts.add(reason.label() + " " + this.blockCounts[reason.ordinal()]);
        }
        return text + " | not raised: " + this.lastBlock.label() + " (" + counts + ")";
    }

    private enum Danger {
        NONE,
        RANGED,
        DANGEROUS
    }

    public enum Block {
        NO_CRUCIFIX,
        COOLDOWN,
        FAR,
        HEALTHY_WARRIOR,
        COVERED,
        RANGED_ENEMY;

        public String label() {
            return name().toLowerCase(Locale.ROOT).replace('_', ' ');
        }
    }
}
