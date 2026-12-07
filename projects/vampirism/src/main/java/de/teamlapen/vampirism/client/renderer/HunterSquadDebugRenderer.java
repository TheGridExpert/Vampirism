package de.teamlapen.vampirism.client.renderer;

import de.teamlapen.vampirism.common.core.ModDebugSubscriptions;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.HunterSquadDebugInfo;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.UnreachableThreats;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.firing.FiringPositions;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.march.SquadMarch;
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
    private static final int WITHDRAW_COLOR = ARGB.color(255, 120, 255, 170);
    private static final int RALLY_COLOR = ARGB.color(255, 255, 255, 255);
    private static final int RALLY_CANDIDATE_COLOR = ARGB.color(200, 240, 220, 90);
    private static final int SLOT_COLOR = ARGB.color(255, 150, 210, 255);
    private static final int LINE_COLOR = ARGB.color(255, 255, 150, 40);
    private static final int WING_A_COLOR = ARGB.color(255, 60, 220, 255);
    private static final int WING_B_COLOR = ARGB.color(255, 255, 90, 220);
    private static final int TRAIL_COLOR = ARGB.color(160, 170, 170, 170);
    private static final int ZONE_COLOR = ARGB.color(255, 220, 40, 40);
    private static final int MARCH_PATH_COLOR = ARGB.color(220, 240, 240, 240);
    private static final int ANCHOR_COLOR = ARGB.color(255, 255, 255, 0);
    private static final int HOLD_COLOR = ARGB.color(255, 255, 120, 0);
    private static final int[] MARCH_ROLE_COLORS = {
            ARGB.color(255, 230, 70, 70),
            ARGB.color(255, 255, 190, 40),
            ARGB.color(255, 120, 230, 120),
            ARGB.color(255, 80, 200, 255)
    };
    private static final double MARCH_LIFT = 0.08D;
    private static final int LANTERN_COLOR = ARGB.color(255, 110, 230, 255);
    private static final double LANTERN_LIFT = 0.15D;
    private static final double WITHDRAW_LIFT = 0.2D;
    private static final double ZONE_LIFT = 0.1D;
    private static final double TRAIL_LIFT = 0.1D;
    private static final double SLOT_LIFT = 0.1D;
    private static final double AXIS_LIFT = 1.5D;
    private static final double WING_LIFT = 0.05D;
    private static final double AXIS_LENGTH = 6.0D;
    private static final double LINE_HALF_WIDTH = 6.0D;
    private static final float TRAIL_POINT_SIZE = 3.0F;
    private static final float SLOT_POINT_SIZE = 6.0F;
    private static final float HOLDING_RADIUS = 0.8F;
    private static final float WING_RADIUS = 0.5F;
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
            info.withdraw().ifPresent(target -> {
                Gizmos.line(hunter.getPosition(partialTicks).add(0, WITHDRAW_LIFT, 0), target.add(0, WITHDRAW_LIFT, 0), WITHDRAW_COLOR, LINK_WIDTH);
                Gizmos.cuboid(new AABB(target.subtract(0.3, 0, 0.3), target.add(0.3, 0.3, 0.3)), GizmoStyle.stroke(WITHDRAW_COLOR));
            });
            info.retreat().ifPresent(retreat -> renderRetreat(level, retreat, partialTicks));
            info.marches().forEach(HunterSquadDebugRenderer::renderMarch);
            renderLanterns(level, hunter, info.lanterns(), partialTicks);
            renderUnreachable(level, info, partialTicks);
            renderField(info);
            renderCandidates(info);
            renderInfoLines(hunter, info, squadColor);
        });
    }

    private static void renderLanterns(ClientLevel level, Entity hunter, HunterSquadDebugInfo.Lanterns lanterns, float partialTicks) {
        if (lanterns.radius() > 0.0F) {
            Gizmos.circle(hunter.getPosition(partialTicks).add(0, LANTERN_LIFT, 0), lanterns.radius(), GizmoStyle.stroke(LANTERN_COLOR));
        }
        for (int i = 0; i < lanterns.creeperIds().size(); i++) {
            Entity creeper = level.getEntity(lanterns.creeperIds().get(i));
            if (creeper != null) Gizmos.billboardTextOverMob(creeper, 0, lanterns.creeperLabels().get(i), LANTERN_COLOR, TEXT_SCALE);
        }
    }

    private static void renderMarch(HunterSquadDebugInfo.MarchMark march) {
        List<Vec3> path = march.path();
        for (int i = 1; i < path.size(); i++) {
            Gizmos.line(path.get(i - 1).add(0, MARCH_LIFT, 0), path.get(i).add(0, MARCH_LIFT, 0), MARCH_PATH_COLOR, LINK_WIDTH);
        }
        Vec3 anchor = march.anchor().add(0, MARCH_LIFT, 0);
        Gizmos.cuboid(new AABB(anchor.subtract(0.2, 0, 0.2), anchor.add(0.2, 1.8, 0.2)), GizmoStyle.stroke(ANCHOR_COLOR));
        for (int i = 0; i < march.slots().size(); i++) {
            Vec3 slot = march.slots().get(i).add(0, MARCH_LIFT, 0);
            Vec3 along = march.directions().get(i);
            Vec3 across = new Vec3(-along.z, 0.0D, along.x);
            int color = MARCH_ROLE_COLORS[Mth.clamp(march.roles().get(i), 0, MARCH_ROLE_COLORS.length - 1)];
            Gizmos.point(slot, color, SLOT_POINT_SIZE);
            Vec3 a = along.scale(SquadMarch.FREE_ALONG);
            Vec3 b = across.scale(SquadMarch.FREE_ACROSS);
            Vec3 c1 = slot.add(a).add(b);
            Vec3 c2 = slot.add(a).subtract(b);
            Vec3 c3 = slot.subtract(a).subtract(b);
            Vec3 c4 = slot.subtract(a).add(b);
            Gizmos.line(c1, c2, color);
            Gizmos.line(c2, c3, color);
            Gizmos.line(c3, c4, color);
            Gizmos.line(c4, c1, color);
        }
        march.hold().ifPresent(hold -> Gizmos.cuboid(new AABB(hold.subtract(0.5, 0, 0.5), hold.add(0.5, 2.0, 0.5)), GizmoStyle.stroke(HOLD_COLOR)));
    }

    private static void renderRetreat(ClientLevel level, HunterSquadDebugInfo.RetreatMark retreat, float partialTicks) {
        for (int i = 0; i < retreat.zoneCenters().size(); i++) {
            Gizmos.circle(retreat.zoneCenters().get(i).add(0, ZONE_LIFT, 0), retreat.zoneRadii().get(i), GizmoStyle.stroke(ZONE_COLOR));
        }
        List<Vec3> trail = retreat.trail();
        for (int i = 0; i < trail.size(); i++) {
            Vec3 point = trail.get(i).add(0, TRAIL_LIFT, 0);
            Gizmos.point(point, TRAIL_COLOR, TRAIL_POINT_SIZE);
            if (i > 0) Gizmos.line(trail.get(i - 1).add(0, TRAIL_LIFT, 0), point, TRAIL_COLOR);
        }
        for (Vec3 candidate : retreat.candidates()) {
            Gizmos.point(candidate.add(0, CANDIDATE_LIFT, 0), RALLY_CANDIDATE_COLOR, CANDIDATE_POINT_SIZE);
        }
        retreat.rally().ifPresent(rally -> {
            Gizmos.cuboid(new AABB(rally.subtract(0.6, 0, 0.6), rally.add(0.6, 1.2, 0.6)), GizmoStyle.stroke(RALLY_COLOR));
            Gizmos.arrow(rally.subtract(retreat.axis().scale(AXIS_LENGTH)).add(0, AXIS_LIFT, 0), rally.add(0, AXIS_LIFT, 0), RALLY_COLOR);
        });
        for (Vec3 slot : retreat.slots()) {
            Gizmos.point(slot.add(0, SLOT_LIFT, 0), SLOT_COLOR, SLOT_POINT_SIZE);
        }
        Vec3 side = new Vec3(-retreat.axis().z, 0, retreat.axis().x);
        for (Vec3 line : retreat.lines()) {
            Gizmos.line(line.subtract(side.scale(LINE_HALF_WIDTH)).add(0, SLOT_LIFT, 0), line.add(side.scale(LINE_HALF_WIDTH)).add(0, SLOT_LIFT, 0), LINE_COLOR, LINK_WIDTH);
        }
        renderWing(level, retreat.wingA(), WING_A_COLOR, retreat.holdingA(), partialTicks);
        renderWing(level, retreat.wingB(), WING_B_COLOR, !retreat.holdingA(), partialTicks);
    }

    private static void renderWing(ClientLevel level, List<Integer> wing, int color, boolean holding, float partialTicks) {
        for (int id : wing) {
            Entity member = level.getEntity(id);
            if (member == null) continue;
            Gizmos.circle(member.getPosition(partialTicks).add(0, WING_LIFT, 0), holding ? HOLDING_RADIUS : WING_RADIUS, GizmoStyle.stroke(color));
        }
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
