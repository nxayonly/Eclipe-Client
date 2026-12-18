package com.eclipe.arcanum.menu;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;

final class GameplayUi {
    static final int BLACK = 0xff0b0910;
    static final int PANEL = 0xff121019;
    static final int CARD = 0xff17131f;
    static final int HOVER = 0xff241831;
    static final int BORDER = 0xff393044;
    static final int WHITE = 0xffffffff;
    static final int MUTED = 0xffa1a1aa;
    static final int OFF = 0xff45404d;
    private static final FontDescription UNIFORM = new FontDescription.Resource(Identifier.withDefaultNamespace("uniform"));

    static int accent() { return ClientSettings.parseColor(ClientSettings.global().accent); }
    static int chroma(float shift) { return 0xff000000 | Mth.hsvToRgb(((Util.getMillis() % 5000) / 5000f + shift) % 1f, .57f, 1f); }

    static Component text(String label) {
        var component = Component.literal(label);
        return ClientSettings.global().font.equals("Uniform") ? component.withStyle(style -> style.withFont(UNIFORM)) : component;
    }

    static void frame(GuiGraphics graphics, int x, int y, int width, int height, int background, int border) {
        graphics.fill(x, y, x + width, y + height, MenuArt.opacity(background, ClientSettings.global().opacity));
        graphics.renderOutline(x, y, width, height, border);
    }

    static void surface(GuiGraphics graphics, int x, int y, int w, int h, int fill, int edge) {
        rounded(graphics, x, y, w, h, edge);
        rounded(graphics, x + 1, y + 1, w - 2, h - 2, fill);
    }

    static void rounded(GuiGraphics graphics, int x, int y, int w, int h, int color) {
        graphics.fill(x + 2, y, x + w - 2, y + 1, color);
        graphics.fill(x + 1, y + 1, x + w - 1, y + 2, color);
        graphics.fill(x, y + 2, x + w, y + h - 2, color);
        graphics.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, color);
        graphics.fill(x + 2, y + h - 1, x + w - 2, y + h, color);
    }

    static void text(GuiGraphics graphics, String label, int x, int y, int width, int color) {
        Font font = Minecraft.getInstance().font;
        graphics.drawString(font, text(font.plainSubstrByWidth(label, Math.max(0, width))), x, y, color, false);
    }

    static void centered(GuiGraphics graphics, String label, int x, int y, int color) {
        graphics.drawCenteredString(Minecraft.getInstance().font, text(label), x, y, color);
    }

    static void fitted(GuiGraphics graphics, String label, int x, int y, int width, int color) {
        Font font = Minecraft.getInstance().font;
        float scale = Math.clamp(width / (float) Math.max(1, font.width(text(label))), .74f, 1f);
        graphics.pose().pushMatrix();
        graphics.pose().translate(x, y + (1 - scale) * font.lineHeight / 2).scale(scale);
        text(graphics, label, 0, 0, Math.round(width / scale), color);
        graphics.pose().popMatrix();
    }

    static void toggle(GuiGraphics graphics, int x, int y, float enabled) {
        graphics.fill(x, y, x + 18, y + 8, ARGB.srgbLerp(enabled, OFF, accent()));
        int knob = x + 2 + Math.round(9 * enabled);
        graphics.fill(knob, y + 2, knob + 5, y + 6, 0xfff0e9f7);
    }

    static final class Fade {
        private float value;
        private float from;
        private float goal;
        private long start;

        Fade(float value) { this.value = this.from = this.goal = value; }

        float to(float target, int milliseconds) {
            long time = Util.getMillis();
            if (target != goal) {
                from = value;
                goal = target;
                start = time;
            }
            float speed = ClientSettings.global().animation;
            if (speed <= 0) return value = goal;
            float t = Math.clamp((time - start) * speed / milliseconds, 0, 1);
            return value = Mth.lerp(1 - (1 - t) * (1 - t) * (1 - t), from, goal);
        }
    }

    static class Button extends AbstractButton {
        final Fade hover = new Fade(0);
        private final Runnable action;
        private final int icon;

        Button(int x, int y, int width, int height, String label, int icon, Runnable action) {
            super(x, y, width, height, text(label));
            this.icon = icon;
            this.action = action;
        }

        @Override
        public void onPress(InputWithModifiers input) { action.run(); }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) { defaultButtonNarrationText(output); }

        @Override
        protected void renderContents(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
            float glow = hover.to(active && isHoveredOrFocused() ? 1 : 0, 180);
            int x = getX();
            int y = getY();
            int w = getWidth();
            int h = getHeight();
            frame(graphics, x, y, w, h, ARGB.srgbLerp(glow, CARD, HOVER), ARGB.srgbLerp(glow, BORDER, accent()));
            if (glow > 0) graphics.renderOutline(x - 1, y - 1, w + 2, h + 2, MenuArt.opacity(accent(), glow * .24f));
            Font font = Minecraft.getInstance().font;
            int image = icon < 0 ? 0 : 12;
            String label = getMessage().getString();
            int iconWidth = image == 0 ? 0 : image + 3;
            int labelWidth = Math.min(w - iconWidth - 5, font.width(text(label)));
            int group = labelWidth + iconWidth;
            int left = x + (w - group) / 2;
            if (icon >= 0) MenuArt.icon(graphics, icon, left, y + (h - image) / 2, image, WHITE);
            fitted(graphics, label, left + iconWidth, y + (h - font.lineHeight) / 2, labelWidth, active ? WHITE : MUTED);
        }
    }

    private GameplayUi() { }
}
