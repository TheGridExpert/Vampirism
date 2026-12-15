package de.teamlapen.vampirism.common.world.entity.hunter.sidearm;

import de.teamlapen.vampirism.common.world.entity.ai.behaviour.BallisticAim;
import de.teamlapen.vampirism.common.world.entity.ai.behaviour.PreciseCrossbowAttack;
import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import de.teamlapen.vampirism.common.world.entity.hunter.brain.HunterThreats;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.HunterSquad;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.firing.ApproachField;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.firing.FiringPositions;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.firing.Pursuer;
import de.teamlapen.vampirism.common.world.entity.hunter.trace.HunterTrace;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.entity.projectile.throwableitemprojectile.AbstractThrownPotion;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Locale;

public class HunterSidearm {

    private static final double CONTACT_DISTANCE = 3.0D;
    private static final double WATCH_DISTANCE = 8.0D;
    private static final double RELEASE_DISTANCE = 6.0D;
    private static final int RELEASE_TICKS = 20;
    private static final int MIN_COMMIT_TICKS = 40;
    private static final int DRAW_TICKS = 4;
    private static final int HELP_GRACE_TICKS = 10;
    private static final double HELPER_PATH_FACTOR = 1.2D;
    private static final double HELPER_ENGAGED_DISTANCE = 2.5D;
    private static final double HELPER_BUSY_DISTANCE = 3.0D;
    private static final double MIN_HELPER_VELOCITY = 0.1D;
    private static final double ESCAPE_SPEED_SHARE = 0.85D;
    private static final double SPLASH_MARGIN = 0.5D;
    private static final int ATTACK_COOLDOWN = 13;
    private static final int MIN_ATTACK_COOLDOWN = 10;
    private static final double PRESS_DISTANCE = 4.0D;
    private static final int PRESS_LEAD_TICKS = 4;
    private static final double PRESS_GAIT = 1.3D;
    private static final int PRESS_REPATH_TICKS = 5;
    private static final int HOLD_OFF_TICKS = 30;
    private static final double HOLD_OFF_DISTANCE = 4.0D;
    private static final double CLOSING_SPEED = 0.03D;
    private static final double STEP_BACK_DISTANCE = 1.5D;
    private static final double TOO_CLOSE_DISTANCE = 1.2D;
    private static final int DECIDE_INTERVAL = 2;
    private static final double STEP_GAIT = 1.0D;

    private final Hunter hunter;
    private @Nullable LivingEntity threat;
    private String reason = "";
    private String lastCheck = "";
    private long since;
    private long farSince = Long.MIN_VALUE;
    private long nextAttack;
    private long nextDecision;
    private long holdOffSince = Long.MIN_VALUE;

    public HunterSidearm(Hunter hunter) {
        this.hunter = hunter;
    }

    public boolean isActive() {
        return this.threat != null;
    }

    public @Nullable LivingEntity threat() {
        return this.threat;
    }

    public void tick(ServerLevel level) {
        long now = level.getGameTime();
        LivingEntity current = this.threat;
        if (current != null) {
            String release = releaseReason(current, now);
            if (release != null) {
                release(release);
                return;
            }
            defend(level, current, now);
            return;
        }
        if (now < this.nextDecision) return;
        this.nextDecision = now + DECIDE_INTERVAL;
        if (!canUse()) {
            this.lastCheck = "";
            return;
        }
        Threat nearest = findThreat();
        if (nearest == null) {
            this.lastCheck = "";
            return;
        }
        String why = drawReason(nearest);
        if (why == null) return;
        this.threat = nearest.entity();
        this.reason = why;
        this.since = now;
        this.farSince = Long.MIN_VALUE;
        this.holdOffSince = Long.MIN_VALUE;
        this.nextAttack = now + DRAW_TICKS;
        this.lastCheck = "";
        this.hunter.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
        this.hunter.getNavigation().stop();
        trace(String.format(Locale.ROOT, "drawn against %s, %.1f blocks: %s", nearest.entity().getName().getString(), nearest.distance(), why));
    }

    private boolean canUse() {
        if (this.hunter.isMeleeClass() || this.hunter.isSneaking() || this.hunter.isEvading()) return false;
        if (!this.hunter.isFighting() && !this.hunter.isRetreating()) return false;
        return this.hunter.isSidearmDrawn() || !this.hunter.getSheathedSidearm().isEmpty();
    }

    private @Nullable Threat findThreat() {
        Threat best = null;
        List<LivingEntity> entities = this.hunter.getBrain().getMemory(MemoryModuleType.NEAREST_LIVING_ENTITIES).orElse(List.of());
        for (LivingEntity entity : entities) {
            double distance = this.hunter.distanceTo(entity);
            if (distance > WATCH_DISTANCE || !entity.isAlive()) continue;
            if (!HunterThreats.isPursuer(this.hunter, entity) || !HunterThreats.canMelee(entity)) continue;
            Pursuer pursuer = Pursuer.of(entity, BallisticAim.observedVelocity(entity).horizontalDistance());
            double arrival = Math.max(0.0D, (distance - ApproachField.MELEE_REACH) / pursuer.speed());
            if (best == null || arrival < best.arrival()) best = new Threat(entity, distance, arrival, pursuer.speed());
        }
        return best;
    }

    private @Nullable String drawReason(Threat threat) {
        double weapon = ownWeaponTicks(threat);
        boolean close = threat.distance() <= CONTACT_DISTANCE;
        if (!close && threat.arrival() >= weapon) {
            this.lastCheck = String.format(Locale.ROOT, "%s in %.0ft, own weapon ready in %.0ft", name(threat.entity()), threat.arrival(), weapon);
            return null;
        }
        int drawing = this.hunter.sidearmReadyTicks();
        if (weapon < drawing) {
            this.lastCheck = String.format(Locale.ROOT, "%s in %.0ft, own weapon in %.0ft is faster than the sidearm in %dt", name(threat.entity()), threat.arrival(), weapon, drawing);
            return null;
        }
        Hunter helper = findHelper(threat);
        if (helper != null) {
            this.lastCheck = name(threat.entity()) + " is for " + helper.getName().getString();
            return null;
        }
        boolean faster = threat.speed() >= ESCAPE_SPEED_SHARE * this.hunter.calculateRunVelocity();
        if (!faster && !isCornered()) {
            this.lastCheck = String.format(Locale.ROOT, "%s is slower, running", name(threat.entity()));
            return null;
        }
        return String.format(Locale.ROOT, "%s, arrives in %.0ft, own weapon %s, no helper in time, %s",
                close ? "in contact" : "closing", threat.arrival(), Double.isInfinite(weapon) ? "useless" : String.format(Locale.ROOT, "needs %.0ft", weapon),
                faster ? "it is faster" : "no safe spot");
    }

    private double ownWeaponTicks(Threat threat) {
        if (this.hunter.isAlchemistClass()) {
            if (!this.hunter.hasPotions() || threat.distance() <= AbstractThrownPotion.SPLASH_RANGE + SPLASH_MARGIN) return Double.POSITIVE_INFINITY;
            return 0.0D;
        }
        ItemStack crossbow = this.hunter.getItemInHand(ProjectileUtil.getWeaponHoldingHand(this.hunter, item -> item instanceof CrossbowItem));
        if (!(crossbow.getItem() instanceof CrossbowItem)) crossbow = this.hunter.getSheathedWeapon(0);
        if (!(crossbow.getItem() instanceof CrossbowItem)) return Double.POSITIVE_INFINITY;
        double turn = PreciseCrossbowAttack.turnTicks(this.hunter, threat.entity().getEyePosition());
        if (CrossbowItem.isCharged(crossbow)) return PreciseCrossbowAttack.urgentTicks() + turn;
        return PreciseCrossbowAttack.readyTicks(this.hunter, crossbow, threat.distance()) + turn;
    }

    private @Nullable Hunter findHelper(Threat threat) {
        HunterSquad squad = this.hunter.getSquad();
        if (squad == null) return null;
        for (Hunter member : squad.members()) {
            if (member == this.hunter || !member.isAlive() || !member.isMeleeClass() || member.isRetreating() || member.isWounded()) continue;
            LivingEntity target = member.getBrain().getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null);
            double distance = member.distanceTo(threat.entity());
            if (target == threat.entity() && distance <= HELPER_ENGAGED_DISTANCE) return member;
            if (target != null && target != threat.entity() && target.isAlive() && member.distanceTo(target) <= HELPER_BUSY_DISTANCE) continue;
            double ticks = Math.max(0.0D, distance - ApproachField.MELEE_REACH) * HELPER_PATH_FACTOR / Math.max(MIN_HELPER_VELOCITY, member.calculateRunVelocity());
            if (ticks <= threat.arrival() + HELP_GRACE_TICKS) return member;
        }
        return null;
    }

    private boolean isEngagedByHelper(LivingEntity threat) {
        HunterSquad squad = this.hunter.getSquad();
        if (squad == null) return false;
        for (Hunter member : squad.members()) {
            if (member == this.hunter || !member.isAlive() || !member.isMeleeClass()) continue;
            if (member.getBrain().getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null) == threat && member.distanceTo(threat) <= HELPER_ENGAGED_DISTANCE) return true;
        }
        return false;
    }

    private boolean isCornered() {
        HunterSquad squad = this.hunter.getSquad();
        if (squad == null) return true;
        FiringPositions.ShooterState state = squad.firing().state(this.hunter);
        return state != null && state.isEmergency() && "no safe spot".equals(state.reason());
    }

    private @Nullable String releaseReason(LivingEntity threat, long now) {
        if (!threat.isAlive() || threat.isRemoved() || threat.level() != this.hunter.level()) return "threat gone";
        if (this.hunter.isEvading() || this.hunter.isSneaking()) return "evading";
        if (!this.hunter.isFighting() && !this.hunter.isRetreating()) return "fight over";
        if (!this.hunter.isSidearmDrawn() && this.hunter.getSheathedSidearm().isEmpty()) return "no sidearm";
        if (this.hunter.distanceTo(threat) > RELEASE_DISTANCE) {
            if (this.farSince == Long.MIN_VALUE) this.farSince = now;
            if (now - this.farSince >= RELEASE_TICKS) return "threat away";
        } else {
            this.farSince = Long.MIN_VALUE;
        }
        if (now - this.since >= MIN_COMMIT_TICKS && isEngagedByHelper(threat)) return "a warrior took over";
        if (isHoldingOff(threat)) {
            if (this.holdOffSince == Long.MIN_VALUE) this.holdOffSince = now;
            if (now - this.since >= MIN_COMMIT_TICKS && now - this.holdOffSince >= HOLD_OFF_TICKS) return "it keeps its distance";
        } else {
            this.holdOffSince = Long.MIN_VALUE;
        }
        return null;
    }

    private void defend(ServerLevel level, LivingEntity threat, long now) {
        if (!this.hunter.drawSidearm()) {
            release("could not draw");
            return;
        }
        this.hunter.getLookControl().setLookAt(threat, 30.0F, 30.0F);
        this.hunter.faceWhileMoving(threat);
        double distance = this.hunter.distanceTo(threat);
        boolean struck = false;
        boolean ready = this.hunter.isSidearmReady();
        if (!ready) this.nextAttack = Math.max(this.nextAttack, now + DRAW_TICKS);
        boolean inReach = this.hunter.isWithinMeleeAttackRange(threat);
        if (now >= this.nextAttack && inReach && this.hunter.getSensing().hasLineOfSight(threat)) {
            this.hunter.getNavigation().stop();
            this.hunter.swing(InteractionHand.MAIN_HAND);
            this.hunter.doHurtTarget(level, threat);
            this.nextAttack = now + attackCooldown();
            struck = true;
        } else if (ready && !inReach && distance <= PRESS_DISTANCE && now >= this.nextAttack - PRESS_LEAD_TICKS) {
            if (this.hunter.getNavigation().isDone() || now % PRESS_REPATH_TICKS == 0) this.hunter.getNavigation().moveTo(threat, PRESS_GAIT);
            return;
        }
        if ((struck || distance < TOO_CLOSE_DISTANCE) && this.hunter.getNavigation().isDone()) {
            Vec3 away = this.hunter.position().subtract(threat.position());
            Vec3 flat = new Vec3(away.x, 0.0D, away.z);
            if (flat.lengthSqr() > 1.0E-4D) {
                Vec3 step = this.hunter.position().add(flat.normalize().scale(STEP_BACK_DISTANCE));
                this.hunter.getNavigation().moveTo(step.x, step.y, step.z, STEP_GAIT);
            }
        }
    }

    private int attackCooldown() {
        AttributeInstance speed = this.hunter.getAttribute(Attributes.ATTACK_SPEED);
        if (speed == null || speed.getValue() <= 0.0D) return ATTACK_COOLDOWN;
        return Math.max(MIN_ATTACK_COOLDOWN, (int) Math.ceil(20.0D / speed.getValue()));
    }

    private boolean isHoldingOff(LivingEntity threat) {
        if (this.hunter.distanceTo(threat) < HOLD_OFF_DISTANCE) return false;
        Vec3 toHunter = this.hunter.position().subtract(threat.position());
        Vec3 flat = new Vec3(toHunter.x, 0.0D, toHunter.z);
        if (flat.lengthSqr() < 1.0E-4D) return false;
        return BallisticAim.observedVelocity(threat).dot(flat.normalize()) < CLOSING_SPEED;
    }

    private void release(String why) {
        LivingEntity previous = this.threat;
        this.threat = null;
        this.hunter.getNavigation().stop();
        this.hunter.putAwaySidearm();
        trace("put away" + (previous != null ? " (" + name(previous) + ")" : "") + ": " + why);
    }

    private void trace(String text) {
        HunterTrace trace = HunterTrace.of(this.hunter);
        if (trace != null) trace.note("SIDEARM", text);
    }

    private static String name(LivingEntity entity) {
        return entity.getName().getString();
    }

    public String describe(long now) {
        LivingEntity current = this.threat;
        if (current != null) {
            String swap = this.hunter.weaponSwapStatus();
            return String.format(Locale.ROOT, "Sidearm: drawn against %s, %.1f blocks, %ds%s | %s", name(current), this.hunter.distanceTo(current), (now - this.since) / 20, swap.isEmpty() ? "" : ", " + swap, this.reason);
        }
        if (this.hunter.isMeleeClass()) return "";
        return this.lastCheck.isEmpty() ? "Sidearm: sheathed" : "Sidearm: sheathed | " + this.lastCheck;
    }

    public String status() {
        LivingEntity current = this.threat;
        return current != null ? "drawn against " + name(current) : "sheathed";
    }

    private record Threat(LivingEntity entity, double distance, double arrival, double speed) {
    }
}
