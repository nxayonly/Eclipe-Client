package com.eclipe.arcanum.menu;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.util.ARGB;
import net.minecraft.util.Util;

final class RedeemCodeButton extends GameplayUi.Button {
    private long pressed;

    RedeemCodeButton(int x, int y, Runnable action) {
        super(x, y, 86, 19, "Redeem Code", -1, action);
        setTooltip(Tooltip.create(GameplayUi.text("Redeem a code to unlock exclusive cosmetics.")));
    }

    static void icon(GuiGraphics g, String name, int x, int y, int size) {
        g.blit(RenderPipelines.GUI_TEXTURED, MenuArt.texture("aura/" + name), x, y, 0, 0,
            size, size, 32, 32, 32, 32, 0xffffffff);
    }

    @Override public void onPress(InputWithModifiers input) {
        pressed = Util.getMillis();
        super.onPress(input);
    }

    @Override protected void renderContents(GuiGraphics g, int mouseX, int mouseY, float delta) {
        long now = Util.getMillis();
        float focus = hover.to(isHoveredOrFocused() ? 1 : 0, 140);
        int x = getX(), y = getY() + (now - pressed < 120 ? 1 : 0);
        float pulse = .14f + .09f * (float) Math.sin(now * .004) + focus * .23f;
        for (int i = 1; i <= 3; i++) g.renderOutline(x - i, y - i, 86 + i * 2, 19 + i * 2,
            MenuArt.opacity(0xffa855f7, pulse / i));
        GameplayUi.surface(g, x, y, 86, 19, ARGB.srgbLerp(focus, 0xff29153f, 0xff51237e),
            ARGB.srgbLerp(focus, 0xff8341b8, 0xffc084fc));
        icon(g, "redeem_gift", x + 5, y + 3, 13);
        GameplayUi.fitted(g, "Redeem Code", x + 22, y + 6, 60, 0xffffffff);
    }
}
