package de.teamlapen.vampirism.client.renderer.entities.face;

import de.teamlapen.vampirism.client.renderer.entities.face.HunterFaceDefinition.Pixel;
import de.teamlapen.vampirism.client.renderer.entities.face.HunterFaceDefinition.PixelRect;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

public record HunterFace(Identifier texture, int textureWidth, int textureHeight, @Nullable Eye right, @Nullable Eye left) {

    public static final int FACE_SIZE = 8;
    public static final int RIGHT = 0;
    public static final int LEFT = 1;

    public @Nullable Eye eye(int side) {
        return side == RIGHT ? this.right : this.left;
    }

    public record Eye(PixelRect rect, Pixel anchor, Pixel pupilUv, Pixel pupilSize, float pupilScale, float depth, boolean flipped, boolean[] white) {

        public Eye mirrored() {
            PixelRect mirroredRect = new PixelRect(FACE_SIZE - this.rect.x() - this.rect.width(), this.rect.y(), this.rect.width(), this.rect.height());
            int width = this.rect.width();
            boolean[] mirroredWhite = new boolean[this.white.length];
            for (int index = 0; index < this.white.length; index++) {
                int row = index / width;
                int column = index % width;
                mirroredWhite[index] = this.white[row * width + width - 1 - column];
            }
            return new Eye(mirroredRect, this.anchor, this.pupilUv, this.pupilSize, this.pupilScale, this.depth, !this.flipped, mirroredWhite);
        }

        public boolean isWhite(int column, int row) {
            return this.white[row * this.rect.width() + column];
        }

        public float centerX() {
            return this.rect.x() + this.rect.width() * 0.5F;
        }

        public float centerY() {
            return this.rect.y() + this.rect.height() * 0.5F;
        }
    }
}
