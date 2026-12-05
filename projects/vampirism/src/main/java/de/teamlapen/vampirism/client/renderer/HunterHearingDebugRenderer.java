package de.teamlapen.vampirism.client.renderer;

import de.teamlapen.vampirism.common.core.ModDebugSubscriptions;
import de.teamlapen.vampirism.common.world.entity.hunter.HunterHearingDebugInfo;
import de.teamlapen.vampirism.common.world.entity.hunter.hearing.SoundKind;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.debug.DebugRenderer;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.gizmos.TextGizmo;
import net.minecraft.util.ARGB;
import net.minecraft.util.debug.DebugValueAccess;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;

public class HunterHearingDebugRenderer implements DebugRenderer.SimpleDebugRenderer {

    private static final int[] KIND_COLORS = new int[SoundKind.values().length];
    private static final int TEXT_COLOR = ARGB.color(255, 200, 230, 255);
    private static final int CHECK_COLOR = ARGB.color(255, 255, 255, 255);
    private static final int CHECKED_COLOR = ARGB.color(160, 150, 150, 150);
    private static final int HEARER_ALPHA = 110;
    private static final float TEXT_SCALE = 0.32F;
    private static final float SOURCE_SIZE = 8.0F;
    private static final float MIN_CIRCLE = 0.3F;
    private static final float CHECKED_RADIUS = 5.0F;
    private static final double LABEL_LIFT = 0.6D;
    private static final double GROUND_LIFT = 0.05D;

    static {
        color(SoundKind.STEPS, 200, 200, 200);
        color(SoundKind.WATER, 60, 140, 255);
        color(SoundKind.FIGHT, 255, 120, 60);
        color(SoundKind.DEATH, 160, 20, 20);
        color(SoundKind.SHOT, 255, 210, 0);
        color(SoundKind.PROJECTILE_HIT, 255, 170, 0);
        color(SoundKind.EXPLOSION, 255, 40, 40);
        color(SoundKind.HISS, 90, 230, 60);
        color(SoundKind.BUILD, 170, 110, 60);
        color(SoundKind.DOOR, 0, 220, 220);
        color(SoundKind.ROAR, 120, 40, 200);
        color(SoundKind.VOICE, 255, 100, 220);
    }

    private final Minecraft minecraft;

    public HunterHearingDebugRenderer(Minecraft minecraft) {
        this.minecraft = minecraft;
    }

    private static void color(SoundKind kind, int red, int green, int blue) {
        KIND_COLORS[kind.ordinal()] = ARGB.color(255, red, green, blue);
    }

    private static int colorOf(int kind) {
        return kind >= 0 && kind < KIND_COLORS.length ? KIND_COLORS[kind] : TEXT_COLOR;
    }

    @Override
    public void emitGizmos(double camX, double camY, double camZ, DebugValueAccess debugValues, Frustum frustum, float partialTicks) {
        ClientLevel level = this.minecraft.level;
        if (level == null) return;

        debugValues.forEachEntity(ModDebugSubscriptions.HUNTER_HEARING.get(), (hunter, info) -> {
            List<String> lines = info.lines();
            for (int i = 0; i < lines.size(); i++) {
                Gizmos.billboardTextOverMob(hunter, lines.size() - 1 - i, lines.get(i), TEXT_COLOR, TEXT_SCALE);
            }
            if (!info.leader()) return;

            for (HunterHearingDebugInfo.SourceMark source : info.sources()) {
                renderSource(level, source, partialTicks);
            }
            for (Vec3 place : info.checked()) {
                Gizmos.circle(place.add(0.0D, GROUND_LIFT, 0.0D), CHECKED_RADIUS, GizmoStyle.stroke(CHECKED_COLOR));
            }
            info.check().ifPresent(check -> renderCheck(level, check, partialTicks));
        });
    }

    private static void renderSource(ClientLevel level, HunterHearingDebugInfo.SourceMark source, float partialTicks) {
        int color = colorOf(source.kind());
        Vec3 position = source.position();
        Gizmos.circle(position.add(0.0D, GROUND_LIFT, 0.0D), Math.max(MIN_CIRCLE, source.error()), GizmoStyle.stroke(color));
        Gizmos.point(position, color, SOURCE_SIZE);
        Gizmos.billboardText(source.label(), position.add(0.0D, LABEL_LIFT, 0.0D), TextGizmo.Style.forColorAndCentered(color).withScale(TEXT_SCALE));
        int hearerColor = ARGB.color(HEARER_ALPHA, ARGB.red(color), ARGB.green(color), ARGB.blue(color));
        for (int id : source.hearers()) {
            Entity hearer = level.getEntity(id);
            if (hearer != null) Gizmos.line(hearer.getEyePosition(partialTicks), position, hearerColor);
        }
    }

    private static void renderCheck(ClientLevel level, HunterHearingDebugInfo.CheckMark check, float partialTicks) {
        Vec3 point = check.point();
        Gizmos.cuboid(new AABB(point.subtract(0.5D, 0.0D, 0.5D), point.add(0.5D, 0.1D, 0.5D)), GizmoStyle.stroke(CHECK_COLOR));
        Gizmos.billboardText(check.label(), point.add(0.0D, LABEL_LIFT * 2.0D, 0.0D), TextGizmo.Style.forColorAndCentered(CHECK_COLOR).withScale(TEXT_SCALE));
        for (int i = 0; i < check.investigators().size(); i++) {
            Entity investigator = level.getEntity(check.investigators().get(i));
            if (investigator == null) continue;
            Vec3 spot = i < check.spots().size() ? check.spots().get(i) : point;
            Gizmos.arrow(investigator.getPosition(partialTicks), spot, CHECK_COLOR);
        }
        check.searchSpot().ifPresent(spot -> Gizmos.point(spot, CHECK_COLOR, SOURCE_SIZE));
    }
}
