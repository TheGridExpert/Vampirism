package de.teamlapen.vampirism.common.world.entity.hunter.squad;

import de.teamlapen.vampirism.common.world.entity.hunter.squad.march.SquadMarch;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

public class SquadOrder {

    private @Nullable LivingEntity target;
    private @Nullable Vec3 position;
    private @Nullable WithdrawOrder withdraw;
    private @Nullable PatrolArea patrolArea;
    private @Nullable Vec3 facing;
    private boolean weaponsReady;
    private boolean hurry;
    private @Nullable SquadMarch march;

    public SquadOrder march(SquadMarch march) {
        this.march = march;
        this.position = null;
        this.patrolArea = null;
        return this;
    }

    public @Nullable SquadMarch getMarch() {
        return this.march;
    }

    public SquadOrder hurry() {
        this.hurry = true;
        return this;
    }

    public boolean isHurry() {
        return this.hurry;
    }

    public SquadOrder facing(@Nullable Vec3 facing) {
        this.facing = facing;
        return this;
    }

    public @Nullable Vec3 getFacing() {
        return this.facing;
    }

    public SquadOrder weaponsReady() {
        this.weaponsReady = true;
        return this;
    }

    public boolean isWeaponsReady() {
        return this.weaponsReady;
    }

    public SquadOrder patrolArea(@Nullable PatrolArea patrolArea) {
        this.patrolArea = patrolArea;
        return this;
    }

    public @Nullable PatrolArea getPatrolArea() {
        return this.patrolArea;
    }

    public SquadOrder target(@Nullable LivingEntity target) {
        this.target = target;
        return this;
    }

    public SquadOrder position(@Nullable Vec3 position) {
        this.position = position;
        return this;
    }

    public SquadOrder withdraw(Vec3 target, boolean run) {
        this.withdraw = new WithdrawOrder(target, run);
        this.target = null;
        this.position = null;
        this.march = null;
        return this;
    }

    public @Nullable LivingEntity getTarget() {
        return this.target;
    }

    public @Nullable Vec3 getPosition() {
        return this.position;
    }

    public @Nullable WithdrawOrder getWithdraw() {
        return this.withdraw;
    }
}
