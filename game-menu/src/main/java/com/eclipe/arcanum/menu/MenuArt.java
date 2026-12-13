package com.eclipe.arcanum.menu;

import java.util.Random;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;

final class MenuArt {
    static final int BLACK = 0xff090510;
    static final int WHITE = 0xffffffff;
    static final int MUTED = 0xffb9a8d1;
    static final int PURPLE = 0xffa855f7;
    static final int NEON = 0xffc026ff;
    static final int DEEP = 0xff2e1065;
    static final int PANEL = 0xff160b26;
    private static final Identifier ECLIPSE = texture("eclipse");
    private static final Identifier ORIGINAL = texture("eclipse-original");
    private static final Identifier LOGO = texture("logo");
    private static final Identifier LOGO_GLOW = texture("logo-glow");
    private static final Identifier ICONS = texture("icons");
    private static final Identifier PARTICLE = texture("particle");
    private static final Identifier RIM = texture("rim");
    private static final Particle[] PARTICLES = createParticles();

    static Identifier texture(String name) {
        return Identifier.fromNamespaceAndPath("eclipe_menu", "textures/gui/" + name + ".png");
    }

    static void background(GuiGraphics graphics, int width, int height, boolean original) {
        graphics.fill(0, 0, width, height, BLACK);
        int textureWidth = original ? 1536 : 1672;
        int textureHeight = original ? 1024 : 941;
        double scale = Math.min(width / (double) textureWidth, height / (double) textureHeight);
        int imageWidth = (int) Math.round(textureWidth * scale);
        int imageHeight = (int) Math.round(textureHeight * scale);
        int left = (width - imageWidth) / 2;
        int top = (height - imageHeight) / 2;
        image(graphics, original ? ORIGINAL : ECLIPSE, left, top, imageWidth, imageHeight, textureWidth, textureHeight, WHITE);
        if (left > 0) {
            for (int i = 0, fade = Math.min(18, imageWidth / 8); i < fade; i++) {
                int color = opacity(BLACK, 1f - i / (float) fade);
                graphics.fill(left + i, top, left + i + 1, top + imageHeight, color);
                graphics.fill(left + imageWidth - i - 1, top, left + imageWidth - i, top + imageHeight, color);
            }
        }
        if (top > 0) {
            int fade = Math.min(20, imageHeight / 8);
            graphics.fillGradient(left, top, left + imageWidth, top + fade, BLACK, 0x00090510);
            graphics.fillGradient(left, top + imageHeight - fade, left + imageWidth, top + imageHeight, 0x00090510, BLACK);
        }
        graphics.fillGradient(0, 0, width, Math.max(25, height / 4), 0x98090510, 0x00090510);
        graphics.fillGradient(0, height * 3 / 4, width, height, 0x00090510, 0xe9090510);
    }

    static void logo(GuiGraphics graphics, Font font, int center, int top, int width, float time) {
        int height = Math.round(width * 100f / 530f);
        int left = center - width / 2;
        image(graphics, LOGO_GLOW, left, top, width, height, 530, 100, opacity(WHITE, .70f + .22f * Mth.sin(time * 1.6f)));
        image(graphics, LOGO, left, top, width, height, 530, 100, WHITE);
        int base = top + Math.round(height * .84f);
        String caption = "A R C A N U M   E D I T I O N";
        int half = font.width(caption) / 2;
        graphics.drawCenteredString(font, caption, center, base, 0xffd9acf7);
        rule(graphics, center - half - 29, center - half - 8, base + 4);
        rule(graphics, center + half + 8, center + half + 29, base + 4);
    }

    private static void rule(GuiGraphics graphics, int left, int right, int y) {
        graphics.fill(left, y, right, y + 1, 0xff7939a4);
        int middle = (left + right) / 2;
        graphics.fill(middle - 1, y - 1, middle + 2, y + 2, 0xffc57aef);
    }

    static void icon(GuiGraphics graphics, int index, int left, int top, int size, int color) {
        graphics.blit(RenderPipelines.GUI_TEXTURED, ICONS, left, top, index * 16, 0, size, size, 16, 16, 128, 16, color);
    }

    static void rim(GuiGraphics graphics, int x, int y, int width, int height, float alpha) {
        image(graphics, RIM, x, y, width, height, 64, 64, opacity(WHITE, alpha));
    }

    static void particles(GuiGraphics graphics, int left, int top, int width, int height, float time, int count, int color) {
        for (int index = 0; index < count; index++) {
            Particle particle = PARTICLES[index];
            float phase = (particle.y + time * particle.speed * .022f) % 1f;
            int x = left + Math.round((particle.x + .025f * Mth.sin(time * .7f + index)) * width);
            int y = top + Math.round((1f - phase) * height);
            float alpha = Mth.sin(phase * Mth.PI) * (.28f + .19f * Mth.sin(time * 2f + index));
            int size = index % 5 == 0 ? 9 : 5;
            image(graphics, PARTICLE, x - size / 2, y - size / 2, size, size, 16, 16, opacity(color, alpha));
            graphics.fill(x, y, x + 1, y + 1, opacity(color, alpha));
        }
    }

    private static Particle[] createParticles() {
        Random random = new Random(441841);
        Particle[] particles = new Particle[40];
        for (int i = 0; i < particles.length; i++) {
            particles[i] = new Particle(random.nextFloat(), random.nextFloat(), .6f + random.nextFloat());
        }
        return particles;
    }

    private static void image(GuiGraphics graphics, Identifier texture, int left, int top, int width, int height,
                              int textureWidth, int textureHeight, int color) {
        graphics.blit(RenderPipelines.GUI_TEXTURED, texture, left, top, 0, 0, width, height,
            textureWidth, textureHeight, textureWidth, textureHeight, color);
    }

    static int opacity(int color, float alpha) {
        return ARGB.color(Math.round(Mth.clamp(alpha, 0, 1) * 255), color);
    }

    private record Particle(float x, float y, float speed) { }
}
