package de.teamlapen.vampirism.common.world.entity.hunter.village;

import de.teamlapen.faction.api.factions.IFaction;
import de.teamlapen.faction.api.factions.IFactionHelper;
import de.teamlapen.faction.api.world.ICaptureAttributes;
import de.teamlapen.faction.api.world.entities.ICaptureIgnore;
import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import de.teamlapen.vampirism.common.world.entity.hunter.HunterPost;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;

public class HunterVillageCapture {

    private static final int REFRESH_TIMEOUT = 200;
    private static final int POST_MARGIN = 4;
    private static final int MIN_POST_RADIUS = 16;
    private static final int MAX_POST_RADIUS = 64;

    private final Hunter hunter;
    private @Nullable ICaptureAttributes attributes;
    private boolean attacking;
    private boolean entered;
    private long refreshedAt;

    public HunterVillageCapture(Hunter hunter) {
        this.hunter = hunter;
    }

    public void attack(ICaptureAttributes attributes) {
        update(attributes, true);
    }

    public void defend(ICaptureAttributes attributes) {
        update(attributes, false);
    }

    private void update(ICaptureAttributes attributes, boolean attacking) {
        ICaptureAttributes previous = attributes();
        if (previous == null || !previous.getPosition().equals(attributes.getPosition())) this.entered = false;
        this.attributes = attributes;
        this.attacking = attacking;
        this.refreshedAt = this.hunter.level().getGameTime();
    }

    public void stop() {
        this.attributes = null;
    }

    public @Nullable ICaptureAttributes attributes() {
        if (this.attributes != null && this.hunter.level().getGameTime() - this.refreshedAt > REFRESH_TIMEOUT) {
            this.attributes = null;
        }
        return this.attributes;
    }

    public boolean isActive() {
        return attributes() != null;
    }

    public boolean isAttacking() {
        return isActive() && this.attacking;
    }

    public boolean isDefending() {
        return isActive() && !this.attacking;
    }

    public @Nullable AABB area() {
        ICaptureAttributes current = attributes();
        return current != null ? current.getVillageArea() : null;
    }

    public @Nullable HunterPost post() {
        ICaptureAttributes current = attributes();
        if (current == null) return null;
        return villagePost(current.getVillageArea(), current.getPosition());
    }

    public static HunterPost villagePost(AABB area, BlockPos totem) {
        Vec3 center = area.getCenter();
        double halfDiagonal = Math.sqrt(area.getXsize() * area.getXsize() + area.getZsize() * area.getZsize()) / 2.0D;
        int radius = Mth.clamp(Mth.ceil(halfDiagonal) + POST_MARGIN, MIN_POST_RADIUS, MAX_POST_RADIUS);
        return new HunterPost(BlockPos.containing(center.x, totem.getY(), center.z), radius);
    }

    public boolean isApproaching() {
        if (!isAttacking() || this.entered) return false;
        if (containsHorizontally(this.hunter.position(), 0.0D)) {
            this.entered = true;
            return false;
        }
        return true;
    }

    public @Nullable Vec3 destination() {
        ICaptureAttributes current = attributes();
        return current != null ? Vec3.atBottomCenterOf(current.getPosition()) : null;
    }

    public boolean containsHorizontally(Vec3 pos, double margin) {
        AABB area = area();
        return area != null && pos.x >= area.minX - margin && pos.x <= area.maxX + margin && pos.z >= area.minZ - margin && pos.z <= area.maxZ + margin;
    }

    public List<LivingEntity> findOpponents(ServerLevel level) {
        ICaptureAttributes current = attributes();
        if (current == null) return List.of();
        Holder<? extends IFaction<?>> opposing = this.attacking ? current.getDefendingFaction() : current.getAttackingFaction();
        if (opposing == null || IFaction.isNeutral(opposing)) return List.of();
        return level.getEntitiesOfClass(LivingEntity.class, current.getVillageArea(), entity -> isOpponent(entity, opposing) && current.isParticipant(entity));
    }

    private static boolean isOpponent(LivingEntity entity, Holder<? extends IFaction<?>> opposing) {
        if (!entity.isAlive() || entity.isSpectator() || entity instanceof ICaptureIgnore) return false;
        if (entity instanceof Player player && player.isCreative()) return false;
        return IFaction.is(IFactionHelper.get().getFaction(entity), opposing);
    }
}
