package com.eclipe.arcanum.menu;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderPipelines;

final class ParticlePreviewRenderer {
    enum Layer { ALL, BEHIND, FRONT }

    static void draw(GuiGraphics graphics, ParticleEmitter.Frame frame, int center, int feet, float scale, float glow, Layer layer) {
        for (var line : frame.lines()) {
            if (!visible(layer, (line.z() + line.endZ()) / 2)) continue;
            float x = px(center, scale, line.x(), line.z()), y = py(feet, scale, line.y(), line.z());
            float dx = px(center, scale, line.endX(), line.endZ()) - x, dy = py(feet, scale, line.endY(), line.endZ()) - y;
            int length = (int) Math.ceil(Math.hypot(dx, dy));
            int width = Math.max(1, Math.round(line.width() * scale));
            graphics.pose().pushMatrix();
            graphics.pose().translate(x, y).rotate((float) Math.atan2(dy, dx));
            graphics.fill(0, -width / 2, length, -width / 2 + width, line.color());
            graphics.pose().popMatrix();
        }
        for (var sprite : frame.sprites()) {
            if (!visible(layer, sprite.z())) continue;
            float x = px(center, scale, sprite.x(), sprite.z()), y = py(feet, scale, sprite.y(), sprite.z());
            int size = Math.max(2, Math.round(sprite.size() * scale));
            if (glow > 0) {
                int tone = Math.round((sprite.color() >>> 24) * glow * .65f) << 24 | sprite.color() & 0xffffff;
                blit(graphics, x, y, (int) (size * (1.8f + glow)), 0, ParticleEmitter.GLOW, tone);
            }
            blit(graphics, x, y, size, -sprite.angle(), sprite.glyph(), sprite.color());
        }
    }

    private static boolean visible(Layer layer, double z) {
        return layer == Layer.ALL || (layer == Layer.BEHIND ? z < 0 : z >= 0);
    }
    private static float px(int x, float scale, double worldX, double z) { return x + (float) (worldX + z * .20) * scale; }
    private static float py(int y, float scale, double worldY, double z) { return y - (float) (worldY - z * .25) * scale; }

    private static void blit(GuiGraphics graphics, float x, float y, int size, float rotation, int glyph, int color) {
        int tile = ParticleRenderer.TILE;
        graphics.pose().pushMatrix();
        graphics.pose().translate(x, y).rotate(rotation);
        graphics.blit(RenderPipelines.GUI_TEXTURED, ParticleRenderer.TEXTURE, -size / 2, -size / 2,
            glyph % ParticleRenderer.COLS * tile, glyph / ParticleRenderer.COLS * tile, size, size,
            tile, tile, ParticleRenderer.WIDTH, ParticleRenderer.HEIGHT, color);
        graphics.pose().popMatrix();
    }
    private ParticlePreviewRenderer() { }
}
