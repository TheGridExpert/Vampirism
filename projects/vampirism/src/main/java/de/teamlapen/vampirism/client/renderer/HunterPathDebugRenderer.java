package de.teamlapen.vampirism.client.renderer;

import de.teamlapen.vampirism.common.core.ModDebugSubscriptions;
import de.teamlapen.vampirism.common.world.entity.hunter.HunterDebugInfo;
import de.teamlapen.vampirism.common.world.entity.hunter.HunterPathDebugInfo;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.HunterSquadDebugInfo;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.debug.DebugRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.util.ARGB;
import net.minecraft.util.debug.DebugValueAccess;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;

public class HunterPathDebugRenderer implements DebugRenderer.SimpleDebugRenderer {

    private static final int WALK_COLOR = ARGB.color(255, 80, 200, 255);
    private static final int WATER_COLOR = ARGB.color(255, 40, 90, 255);
    private static final int LADDER_COLOR = ARGB.color(255, 200, 140, 60);
    private static final int LEAP_COLOR = ARGB.color(255, 255, 80, 220);
    private static final int DROP_COLOR = ARGB.color(255, 255, 150, 40);
    private static final int PASSED_COLOR = ARGB.color(140, 150, 150, 150);
    private static final int NEXT_NODE_COLOR = ARGB.color(120, 255, 60, 60);
    private static final int REACHABLE_TARGET_COLOR = ARGB.color(255, 60, 255, 60);
    private static final int PARTIAL_TARGET_COLOR = ARGB.color(255, 255, 60, 60);
    private static final int WANTED_COLOR = ARGB.color(255, 255, 255, 60);
    private static final int TEXT_COLOR = ARGB.color(255, 160, 230, 255);
    private static final float TEXT_SCALE = 0.32F;
    private static final double NODE_HEIGHT = 0.1D;
    private static final float WANTED_POINT_SIZE = 6.0F;

    @Override
    public void emitGizmos(double camX, double camY, double camZ, DebugValueAccess debugValues, Frustum frustum, float partialTicks) {
        debugValues.forEachEntity(ModDebugSubscriptions.HUNTER_PATHS.get(), (hunter, info) -> {
            List<BlockPos> nodes = info.nodes();
            for (int i = 1; i < nodes.size(); i++) {
                int color = i <= info.nextIndex() ? PASSED_COLOR : colorOf(info.kinds().get(i));
                Vec3 from = nodePoint(nodes.get(i - 1));
                Vec3 to = nodePoint(nodes.get(i));
                if (info.kinds().get(i) == HunterPathDebugInfo.KIND_LEAP) {
                    Gizmos.arrow(from, to, color);
                } else {
                    Gizmos.line(from, to, color);
                }
            }
            if (info.nextIndex() < nodes.size()) {
                BlockPos next = nodes.get(info.nextIndex());
                Gizmos.cuboid(new AABB(next.getX() + 0.3D, next.getY(), next.getZ() + 0.3D, next.getX() + 0.7D, next.getY() + 0.2D, next.getZ() + 0.7D), GizmoStyle.fill(NEXT_NODE_COLOR));
            }
            info.target().ifPresent(target -> Gizmos.cuboid(target, 0.2F, GizmoStyle.stroke(info.reachable() ? REACHABLE_TARGET_COLOR : PARTIAL_TARGET_COLOR)));
            info.wanted().ifPresent(wanted -> {
                Gizmos.point(wanted, WANTED_COLOR, WANTED_POINT_SIZE);
                Gizmos.line(hunter.getPosition(partialTicks).add(0, NODE_HEIGHT, 0), wanted, WANTED_COLOR);
            });

            HunterSquadDebugInfo squadInfo = debugValues.getEntityValue(ModDebugSubscriptions.HUNTER_SQUADS.get(), hunter);
            HunterDebugInfo hunterInfo = debugValues.getEntityValue(ModDebugSubscriptions.HUNTER_INFO.get(), hunter);
            int offset = (squadInfo != null ? squadInfo.lines().size() : 0) + (hunterInfo != null ? hunterInfo.lines().size() : 0);
            List<String> lines = info.lines();
            for (int i = 0; i < lines.size(); i++) {
                Gizmos.billboardTextOverMob(hunter, offset + lines.size() - 1 - i, lines.get(i), TEXT_COLOR, TEXT_SCALE);
            }
        });
    }

    private static Vec3 nodePoint(BlockPos pos) {
        return new Vec3(pos.getX() + 0.5D, pos.getY() + NODE_HEIGHT, pos.getZ() + 0.5D);
    }

    private static int colorOf(int kind) {
        return switch (kind) {
            case HunterPathDebugInfo.KIND_WATER -> WATER_COLOR;
            case HunterPathDebugInfo.KIND_LADDER -> LADDER_COLOR;
            case HunterPathDebugInfo.KIND_LEAP -> LEAP_COLOR;
            case HunterPathDebugInfo.KIND_DROP -> DROP_COLOR;
            default -> WALK_COLOR;
        };
    }
}
