package de.teamlapen.vampirism.client.renderer;

import de.teamlapen.vampirism.common.core.ModDebugSubscriptions;
import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import de.teamlapen.vampirism.common.world.entity.hunter.HunterDebugInfo;
import de.teamlapen.vampirism.common.world.entity.hunter.HunterGazeDebugInfo;
import de.teamlapen.vampirism.common.world.entity.hunter.HunterPathDebugInfo;
import de.teamlapen.vampirism.common.world.entity.hunter.gaze.GazeKind;
import de.teamlapen.vampirism.common.world.entity.hunter.gaze.GazeSectors;
import de.teamlapen.vampirism.common.world.entity.hunter.gaze.HunterEyes;
import de.teamlapen.vampirism.common.world.entity.hunter.squad.HunterSquadDebugInfo;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.debug.DebugRenderer;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.gizmos.TextGizmo;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.util.debug.DebugValueAccess;
import net.minecraft.world.phys.Vec3;

import java.util.List;

public class HunterGazeDebugRenderer implements DebugRenderer.SimpleDebugRenderer {

    private static final int[] KIND_COLORS = new int[GazeKind.values().length];
    private static final int NO_KIND_COLOR = ARGB.color(255, 255, 255, 255);
    private static final int AHEAD_COLOR = ARGB.color(255, 80, 200, 255);
    private static final int KEY_COLOR = ARGB.color(255, 0, 255, 255);
    private static final int FEET_COLOR = ARGB.color(255, 170, 110, 60);
    private static final int TEXT_COLOR = ARGB.color(255, 255, 200, 140);
    private static final int FACE_TEXT_COLOR = ARGB.color(255, 255, 170, 210);
    private static final int HEAD_COLOR = ARGB.color(255, 90, 90, 90);
    private static final int EYES_COLOR = ARGB.color(255, 255, 255, 220);
    private static final double DEFAULT_LINE_LENGTH = 2.0D;
    private static final double TERRAIN_LIFT = 0.1D;
    private static final int[] TERRAIN_COLORS = {
            ARGB.color(255, 200, 200, 200),
            ARGB.color(255, 255, 240, 80),
            ARGB.color(255, 60, 220, 60),
            ARGB.color(255, 255, 60, 60),
            ARGB.color(255, 255, 150, 40),
            ARGB.color(255, 200, 80, 255)
    };
    private static final float TEXT_SCALE = 0.32F;
    private static final float CANDIDATE_SIZE = 5.0F;
    private static final float MARKER_SIZE = 8.0F;
    private static final float LOOK_SIZE = 10.0F;
    private static final int CANDIDATE_ALPHA = 140;
    private static final double RING_RADIUS = 1.2D;
    private static final double RING_LIFT = 0.15D;
    private static final int RING_SEGMENTS = 3;
    private static final double WATCH_LENGTH = 3.0D;
    private static final int WATCH_COLOR = ARGB.color(255, 255, 255, 255);
    private static final int CREATURE_TEXT_COLOR = ARGB.color(255, 210, 200, 130);
    private static final int RING_FRESH_COLOR = ARGB.color(255, 60, 220, 60);
    private static final int RING_STALE_COLOR = ARGB.color(255, 255, 50, 50);

    static {
        color(GazeKind.PATH, 80, 200, 255);
        color(GazeKind.KEY_POINT, 0, 255, 255);
        color(GazeKind.TRAIL, 120, 230, 160);
        color(GazeKind.FEET, 170, 110, 60);
        color(GazeKind.TARGET, 255, 40, 40);
        color(GazeKind.THREAT, 255, 140, 0);
        color(GazeKind.LAST_SEEN, 180, 100, 40);
        color(GazeKind.UNREACHABLE, 200, 90, 160);
        color(GazeKind.OVER_SHOULDER, 255, 210, 0);
        color(GazeKind.LOOK_BACK, 255, 80, 140);
        color(GazeKind.SCAN, 100, 170, 170);
        color(GazeKind.ALLY, 60, 220, 60);
        color(GazeKind.PASSERBY, 160, 255, 160);
        color(GazeKind.CREATURE, 210, 200, 130);
        color(GazeKind.PARTNER, 255, 110, 255);
        color(GazeKind.AVERT, 200, 160, 200);
        color(GazeKind.EVENT, 255, 255, 90);
        color(GazeKind.TASK, 130, 130, 255);
        color(GazeKind.LOOK_AROUND, 140, 140, 140);
        color(GazeKind.FRONT, 190, 140, 255);
        color(GazeKind.AIM, 255, 255, 255);
    }

    private static void color(GazeKind kind, int red, int green, int blue) {
        KIND_COLORS[kind.ordinal()] = ARGB.color(255, red, green, blue);
    }

    private static int colorOf(int kind) {
        return kind >= 0 && kind < KIND_COLORS.length ? KIND_COLORS[kind] : NO_KIND_COLOR;
    }

    @Override
    public void emitGizmos(double camX, double camY, double camZ, DebugValueAccess debugValues, Frustum frustum, float partialTicks) {
        debugValues.forEachEntity(ModDebugSubscriptions.HUNTER_GAZE.get(), (hunter, info) -> {
            Vec3 eye = hunter.getEyePosition(partialTicks);
            info.look().ifPresent(look -> {
                int color = colorOf(info.kind());
                Gizmos.line(eye, look, color);
                Gizmos.point(look, color, LOOK_SIZE);
            });
            if (hunter instanceof Hunter living) {
                double length = info.look().map(look -> look.distanceTo(eye)).orElse(DEFAULT_LINE_LENGTH);
                float headYaw = Mth.rotLerp(partialTicks, living.yHeadRotO, living.yHeadRot);
                float headPitch = Mth.lerp(partialTicks, living.xRotO, living.getXRot());
                Gizmos.line(eye, eye.add(Vec3.directionFromRotation(headPitch, headYaw).scale(length)), HEAD_COLOR);
                HunterEyes.State eyes = living.getEyes().state(partialTicks);
                if (!eyes.closed()) {
                    Gizmos.line(eye, eye.add(Vec3.directionFromRotation(headPitch + eyes.pitch(), headYaw + eyes.yaw()).scale(length)), EYES_COLOR);
                }
            }
            for (int i = 0; i < info.candidates().size(); i++) {
                Gizmos.point(info.candidates().get(i), ARGB.color(CANDIDATE_ALPHA, colorOf(info.candidateKinds().get(i))), CANDIDATE_SIZE);
            }
            for (HunterGazeDebugInfo.TerrainSegment segment : info.segments()) {
                int color = segment.type() >= 0 && segment.type() < TERRAIN_COLORS.length ? TERRAIN_COLORS[segment.type()] : NO_KIND_COLOR;
                List<Vec3> points = segment.points();
                for (int i = 0; i + 1 < points.size(); i++) {
                    Gizmos.line(points.get(i).add(0.0D, TERRAIN_LIFT, 0.0D), points.get(i + 1).add(0.0D, TERRAIN_LIFT, 0.0D), color);
                }
                if (!points.isEmpty()) Gizmos.point(points.getFirst().add(0.0D, TERRAIN_LIFT, 0.0D), color, MARKER_SIZE);
                segment.peak().ifPresent(peak -> Gizmos.point(peak.add(0.0D, TERRAIN_LIFT, 0.0D), color, LOOK_SIZE));
            }
            Vec3 ring = hunter.getPosition(partialTicks).add(0.0D, RING_LIFT, 0.0D);
            List<Float> sectors = info.sectors();
            for (int i = 0; i < sectors.size(); i++) {
                int color = ARGB.srgbLerp(sectors.get(i), RING_FRESH_COLOR, RING_STALE_COLOR);
                float from = GazeSectors.center(i) - GazeSectors.WIDTH / 2.0F;
                for (int j = 0; j < RING_SEGMENTS; j++) {
                    float a = from + GazeSectors.WIDTH * j / RING_SEGMENTS;
                    float b = from + GazeSectors.WIDTH * (j + 1) / RING_SEGMENTS;
                    Gizmos.line(ring.add(Vec3.directionFromRotation(0.0F, a).scale(RING_RADIUS)), ring.add(Vec3.directionFromRotation(0.0F, b).scale(RING_RADIUS)), color);
                }
            }
            info.watch().ifPresent(watch -> Gizmos.line(ring.add(Vec3.directionFromRotation(0.0F, watch).scale(RING_RADIUS)),
                    ring.add(Vec3.directionFromRotation(0.0F, watch).scale(RING_RADIUS + WATCH_LENGTH)), WATCH_COLOR));
            for (HunterGazeDebugInfo.CreatureMark mark : info.creatures()) {
                Gizmos.billboardText(mark.text(), mark.position(), TextGizmo.Style.forColorAndCentered(CREATURE_TEXT_COLOR).withScale(TEXT_SCALE));
            }
            info.ahead().ifPresent(ahead -> Gizmos.point(ahead, AHEAD_COLOR, MARKER_SIZE));
            info.key().ifPresent(key -> Gizmos.point(key, KEY_COLOR, MARKER_SIZE));
            info.feet().ifPresent(feet -> Gizmos.point(feet, FEET_COLOR, MARKER_SIZE));

            HunterSquadDebugInfo squadInfo = debugValues.getEntityValue(ModDebugSubscriptions.HUNTER_SQUADS.get(), hunter);
            HunterDebugInfo hunterInfo = debugValues.getEntityValue(ModDebugSubscriptions.HUNTER_INFO.get(), hunter);
            HunterPathDebugInfo pathInfo = debugValues.getEntityValue(ModDebugSubscriptions.HUNTER_PATHS.get(), hunter);
            int offset = (squadInfo != null ? squadInfo.lines().size() : 0) + (hunterInfo != null ? hunterInfo.lines().size() : 0) + (pathInfo != null ? pathInfo.lines().size() : 0);
            List<String> lines = info.lines();
            for (int i = 0; i < lines.size(); i++) {
                Gizmos.billboardTextOverMob(hunter, offset + lines.size() - 1 - i, lines.get(i), TEXT_COLOR, TEXT_SCALE);
            }
            if (hunter instanceof Hunter living) {
                Gizmos.billboardTextOverMob(hunter, offset + lines.size(), living.getExpressions().describe(), FACE_TEXT_COLOR, TEXT_SCALE);
            }
        });
    }
}
