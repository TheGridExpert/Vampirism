package de.teamlapen.vampirism.client.renderer.entities.face;

public class HunterFaceState {

    public float yaw;
    public float pitch;
    public float distance;
    public float blink;
    public float pupilScale;
    public final float[] pupilX = new float[2];
    public final float[] pupilY = new float[2];
    public final float[] upperLid = new float[2];
    public final float[] lowerLid = new float[2];

    public void reset() {
        this.yaw = 0.0F;
        this.pitch = 0.0F;
        this.distance = Float.POSITIVE_INFINITY;
        this.blink = 0.0F;
        this.pupilScale = 1.0F;
        for (int side = 0; side < 2; side++) {
            this.pupilX[side] = 0.0F;
            this.pupilY[side] = 0.0F;
            this.upperLid[side] = 0.0F;
            this.lowerLid[side] = 0.0F;
        }
    }
}
