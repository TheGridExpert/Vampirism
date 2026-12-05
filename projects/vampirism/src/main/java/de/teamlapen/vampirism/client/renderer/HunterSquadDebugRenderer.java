package de.teamlapen.vampirism.client.renderer;

import de.teamlapen.vampirism.common.core.ModDebugSubscriptions;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.HunterSquadDebugInfo;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.UnreachableThreats;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.firing.FiringPositions;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.debug.DebugRenderer;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.gizmos.TextGizmo;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.util.debug.DebugValueAccess;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

public class HunterSquadDebugRenderer implements DebugRenderer.SimpleDebugRenderer {

    private static final int TARGET_COLOR = ARGB.color(255, 255, 80, 80);
    private static final int POSITION_COLOR = ARGB.color(255, 80, 200, 255);
    private static final int TEXT_COLOR = ARGB.color(255, 255, 255, 255);
    private static final int GUARD_COLOR = ARGB.color(255, 80, 230, 80);
    private static final int LURE_COLOR = ARGB.color(255, 0, 230, 230);
    private static final int COVER_COLOR = ARGB.color(255, 190, 110, 255);
    private static final int SNIPE_COLOR = ARGB.color(255, 255, 190, 40);
    private static final int CHECK_COLOR = ARGB.color(140, 150, 150, 150);
    private static final double CHECK_LIFT = 0.1D;
    private static final int[] RESPONSE_COLORS = {
            ARGB.color(255, 255, 255, 120),
            COVER_COLOR,
            GUARD_COLOR,
            LURE_COLOR,
            SNIPE_COLOR,
            ARGB.color(255, 170, 170, 170)
    };
    private static final int CRUCIFIX_COLOR = ARGB.color(255, 255, 240, 170);
    private static final double CRUCIFIX_LIFT = 0.1D;
    private static final int SAFE_CANDIDATE_COLOR = ARGB.color(255, 120, 230, 120);
    private static final int UNSAFE_CANDIDATE_COLOR = ARGB.color(200, 230, 90, 90);
    private static final float FIELD_SCALE_TICKS = 120.0F;
    private static final int FIELD_ALPHA = 150;
    private static final float FIELD_POINT_SIZE = 3.0F;
    private static final double FIELD_LIFT = 0.05D;
    private static final float CANDIDATE_POINT_SIZE = 5.0F;
    private static final float CHECKED_POINT_SIZE = 8.0F;
    private static final double CANDIDATE_LIFT = 0.15D;
    private static final double CANDIDATE_LABEL_LIFT = 0.4D;
    private static final float LINK_WIDTH = 3.0F;
    private static final float TEXT_SCALE = 0.32F;
    private static final double HEAD_OFFSET = 0.3D;

    private final Minecraft minecraft;

    public HunterSquadDebugRenderer(Minecraft minecraft) {
        this.minecraft = minecraft;
    }

    @Override
    public void emitGizmos(double camX, double camY, double camZ, DebugValueAccess debugValues, Frustum frustum, float partialTicks) {
        ClientLevel level = this.minecraft.level;
        if (level == null) return;

        debugValues.forEachEntity(ModDebugSubscriptions.HUNTER_SQUADS.get(), (hunter, info) -> {
            int squadColor = getSquadColor(info.squadId());
            Vec3 head = getAboveHeadPosition(hunter, partialTicks);

            if (info.leaderId() == hunter.getId()) {
                Gizmos.point(head, squadColor, 12.0F);
            } else {
                Entity leader = level.getEntity(info.leaderId());
                if (leader != null) {
                    Gizmos.line(getAboveHeadPosition(leader, partialTicks), head, squadColor, LINK_WIDTH);
                }
            }

            int roleColor = roleColor(info.role());
            int targetColor = isShootingRole(info.role()) ? SNIPE_COLOR : TARGET_COLOR;
            info.targetId().map(level::getEntity).ifPresent(target -> Gizmos.arrow(hunter.getEyePosition(partialTicks), target.getPosition(partialTicks).add(0, target.getBbHeight() / 2, 0), targetColor));

            info.position().ifPresent(position -> {
                Gizmos.line(hunter.getPosition(partialTicks), position, roleColor);
                Gizmos.cuboid(new AABB(position.subtract(0.25, 0, 0.25), position.add(0.25, 0.5, 0.25)), GizmoStyle.stroke(roleColor));
            });

            if (info.crucifixRadius() > 0.0F) {
                Gizmos.circle(hunter.getPosition(partialTicks).add(0, CRUCIFIX_LIFT, 0), info.crucifixRadius(), GizmoStyle.stroke(CRUCIFIX_COLOR));
            }
            renderUnreachable(level, info, partialTicks);
            renderField(info);
            renderCandidates(info);
            renderInfoLines(hunter, info, squadColor);
        });
    }

    private static void renderField(HunterSquadDebugInfo info) {
        for (HunterSquadDebugInfo.FieldCell cell : info.field()) {
            float soon = 1.0F - Mth.clamp(cell.ticks() / FIELD_SCALE_TICKS, 0.0F, 1.0F);
            int color = ARGB.color(FIELD_ALPHA, Mth.floor(255 * soon), Mth.floor(255 * (1.0F - soon)), 40);
            Gizmos.point(Vec3.atBottomCenterOf(cell.pos()).add(0, FIELD_LIFT, 0), color, FIELD_POINT_SIZE);
        }
    }

    private static void renderCandidates(HunterSquadDebugInfo info) {
        for (HunterSquadDebugInfo.CandidateMark candidate : info.candidates()) {
            boolean chosen = (candidate.flags() & FiringPositions.FLAG_CHOSEN) != 0;
            boolean safe = (candidate.flags() & FiringPositions.FLAG_SAFE) != 0;
            boolean checked = (candidate.flags() & FiringPositions.FLAG_CHECKED) != 0;
            int color = chosen ? TEXT_COLOR : safe ? SAFE_CANDIDATE_COLOR : UNSAFE_CANDIDATE_COLOR;
            Vec3 position = candidate.position().add(0, CANDIDATE_LIFT, 0);
            Gizmos.point(position, color, checked ? CHECKED_POINT_SIZE : CANDIDATE_POINT_SIZE);
            if (checked || chosen) {
                String label = String.format(Locale.ROOT, (candidate.flags() & FiringPositions.FLAG_CURRENT) != 0 ? "%.1f (here)" : "%.1f", candidate.score());
                Gizmos.billboardText(label, position.add(0, CANDIDATE_LABEL_LIFT, 0), TextGizmo.Style.forColorAndCentered(color).withScale(TEXT_SCALE));
            }
        }
    }

    private static void renderUnreachable(ClientLevel level, HunterSquadDebugInfo info, float partialTicks) {
        for (HunterSquadDebugInfo.UnreachableMark mark : info.unreachable()) {
            Entity enemy = level.getEntity(mark.enemyId());
            if (enemy == null) continue;
            int color = RESPONSE_COLORS[Math.floorMod(mark.response(), RESPONSE_COLORS.length)];
            Gizmos.billboardTextOverMob(enemy, 0, mark.label(), color, TEXT_SCALE);
            Gizmos.line(mark.checkedFrom().add(0, CHECK_LIFT, 0), enemy.getPosition(partialTicks).add(0, CHECK_LIFT, 0), CHECK_COLOR);
            mark.point().ifPresent(point -> {
                Gizmos.line(enemy.getPosition(partialTicks), point, color);
                Gizmos.cuboid(new AABB(point.subtract(0.4, 0, 0.4), point.add(0.4, 0.1, 0.4)), GizmoStyle.stroke(color));
            });
        }
    }

    private static int roleColor(int role) {
        if (role < 0 || role >= UnreachableThreats.Role.values().length) return POSITION_COLOR;
        return switch (UnreachableThreats.Role.values()[role]) {
            case GUARD -> GUARD_COLOR;
            case LURE -> LURE_COLOR;
            case COVER, WITHDRAW, SIEGE -> COVER_COLOR;
            case SNIPE, RETURN_FIRE -> SNIPE_COLOR;
        };
    }

    private static boolean isShootingRole(int role) {
        return role == UnreachableThreats.Role.SNIPE.ordinal() || role == UnreachableThreats.Role.RETURN_FIRE.ordinal();
    }

    private static void renderInfoLines(Entity hunter, HunterSquadDebugInfo info, int squadColor) {
        List<String> lines = info.lines();
        boolean leader = info.leaderId() == hunter.getId();
        for (int i = 0; i < lines.size(); i++) {
            int color = leader && i == 0 ? squadColor : TEXT_COLOR;
            Gizmos.billboardTextOverMob(hunter, lines.size() - 1 - i, lines.get(i), color, TEXT_SCALE);
        }
    }

    private static Vec3 getAboveHeadPosition(Entity entity, float partialTicks) {
        return entity.getPosition(partialTicks).add(0, entity.getBbHeight() + HEAD_OFFSET, 0);
    }

    private static int getSquadColor(UUID squadId) {
        float hue = (squadId.hashCode() & 0xFFFF) / (float) 0xFFFF;
        return Mth.hsvToArgb(hue, 0.75F, 1.0F, 255);
    }
}
