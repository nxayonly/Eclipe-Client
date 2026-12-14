package com.eclipe.arcanum.menu;

import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;

class MenuButton extends AbstractButton {
    private final int icon;
    private final Consumer<InputWithModifiers> action;
    private float highlight;
    private long previousFrame;
    private long pressedAt = -1_000;

    MenuButton(int x, int y, int width, int height, Component message, int icon, Consumer<InputWithModifiers> action) {
        super(x, y, width, height, message);
        this.icon = icon;
        this.action = action;
    }

    @Override
    public void onPress(InputWithModifiers input) {
        pressedAt = Util.getMillis();
        action.accept(input);
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        defaultButtonNarrationText(output);
    }

    @Override
    protected void renderContents(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        long now = Util.getMillis();
        boolean animated = MenuPreferences.get().motion();
        float target = active && isHoveredOrFocused() ? 1f : 0f;
        float elapsed = Math.min(50, now - previousFrame);
        highlight = animated ? Mth.lerp(1f - (float) Math.exp(-elapsed / 65f), highlight, target) : target;
        previousFrame = now;
        float press = Math.max(0, 1f - (now - pressedAt) / 140f);
        float pulse = animated ? .85f + .15f * Mth.sin((now % 5000) / 5000f * Mth.TWO_PI) : 1f;
        int x = getX();
        int y = getY();
        int width = getWidth();
        int height = getHeight();
        int border = ARGB.srgbLerp(highlight, 0xff773da5, MenuArt.NEON);
        if (active) {
            for (int i = 3; i >= 1; i--) {
                graphics.renderOutline(x - i, y - i, width + 2 * i, height + 2 * i,
                    MenuArt.opacity(MenuArt.PURPLE, (.09f + highlight * .18f * pulse) / i));
            }
        }
        graphics.fillGradient(x, y, x + width, y + height,
            ARGB.srgbLerp(highlight, 0xea160b26, 0xf1381553), ARGB.srgbLerp(highlight, 0xe90d0719, 0xf1190a2e));
        if (press > 0) graphics.fill(x + 1, y + 1, x + width - 1, y + height - 1, MenuArt.opacity(MenuArt.PURPLE, press * .38f));
        graphics.renderOutline(x, y, width, height, active ? border : 0xff433354);
        int accent = active ? ARGB.srgbLerp(highlight, MenuArt.PURPLE, 0xfff2bcff) : 0xff635475;
        graphics.fill(x, y, x + 5, y + 1, accent);
        graphics.fill(x + width - 5, y + height - 1, x + width, y + height, accent);

        Font font = Minecraft.getInstance().font;
        int iconSize = Math.min(17, height - 4);
        boolean iconOnly = getMessage().getString().isEmpty();
        int iconX = iconOnly ? x + (width - iconSize) / 2 : x + 5;
        int left = x + (icon < 0 ? 6 : iconSize + 11);
        int textY = y + (height - font.lineHeight) / 2 + (press > .34f && animated ? 1 : 0);
        if (icon >= 0) MenuArt.icon(graphics, icon, iconX, y + (height - iconSize) / 2, iconSize,
            active ? MenuArt.WHITE : 0xff8d789f);
        if (iconOnly) return;
        int available = Math.max(1, x + width - left - 4);
        float textScale = Mth.clamp(available / (float) Math.max(1, font.width(getMessage())), .76f, 1f);
        var text = Language.getInstance().getVisualOrder(font.substrByWidth(getMessage(), (int) (available / textScale)));
        graphics.pose().pushMatrix();
        graphics.pose().translate(left, textY + (font.lineHeight * (1 - textScale)) / 2);
        graphics.pose().scale(textScale);
        graphics.drawString(font, text, 0, 0, active ? MenuArt.WHITE : MenuArt.MUTED);
        graphics.pose().popMatrix();
    }
}
