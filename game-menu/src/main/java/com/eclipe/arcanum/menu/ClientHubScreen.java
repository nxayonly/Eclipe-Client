package com.eclipe.arcanum.menu;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;

final class ClientHubScreen extends GameplayScreen {
    private static final Identifier BANNER = MenuArt.texture("hub-modules-banner");
    private static final int BANNER_WIDTH = 2170;
    private static final int BANNER_HEIGHT = 725;
    private static final int BUTTON_HEIGHT = 17;

    private int returnHintY;

    ClientHubScreen() { super(null, "Eclipe Client Hub"); }

    @Override
    protected void init() {
        int center = width / 2;
        int cardWidth = Math.min(160, width - 20);
        int cardHeight = Math.round(cardWidth * BANNER_HEIGHT / (float) BANNER_WIDTH);
        int top = Math.max(8, (height - cardHeight - 84) / 2);
        addRenderableWidget(new GameplayUi.Button(center - cardWidth / 2, top, cardWidth, cardHeight, "Modules", -1,
            () -> minecraft.setScreen(new ModulesScreen(this))) {
            @Override
            protected void renderContents(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
                renderModulesCard(graphics, this, hover.to(isHoveredOrFocused() ? 1 : 0, 190));
            }
        });

        int buttonWidth = Math.min(136, width - 20);
        int buttonX = center - buttonWidth / 2;
        int cosmeticsY = top + cardHeight + 7;
        int shopY = cosmeticsY + BUTTON_HEIGHT + 5;
        int editorY = shopY + BUTTON_HEIGHT + 5;
        button(buttonX, cosmeticsY, buttonWidth, BUTTON_HEIGHT, "COSMETICS", 4,
            () -> minecraft.setScreen(new GameplayWardrobeScreen(this)));
        button(buttonX, shopY, buttonWidth, BUTTON_HEIGHT, "SHOP", 5,
            () -> minecraft.setScreen(new ShopScreen(this)));
        button(buttonX, editorY, buttonWidth, BUTTON_HEIGHT, "HUD EDITOR", 3,
            () -> minecraft.setScreen(new HudEditorScreen(this)));
        returnHintY = editorY + BUTTON_HEIGHT + 8;
    }

    private void renderModulesCard(GuiGraphics graphics, GameplayUi.Button card, float hover) {
        int cardWidth = card.getWidth();
        int cardHeight = card.getHeight();
        int accent = GameplayUi.accent();
        float speed = ClientSettings.global().animation;
        float phase = (Util.getMillis() % 240_000L * speed % 2_400f) / 2_400f;
        float pulse = 0.5f - 0.5f * Mth.cos(phase * Mth.TWO_PI);
        float glow = 0.08f + pulse * 0.10f + hover * 0.30f;

        graphics.pose().pushMatrix();
        try {
            graphics.pose().translate(card.getX() + cardWidth / 2f, card.getY() + cardHeight / 2f)
                .scale(1 + hover * (speed > 0 ? 0.012f : 0)).translate(-cardWidth / 2f, -cardHeight / 2f);
            graphics.blit(RenderPipelines.GUI_TEXTURED, BANNER, 0, 0, 0, 0, cardWidth, cardHeight,
                BANNER_WIDTH, BANNER_HEIGHT, BANNER_WIDTH, BANNER_HEIGHT, GameplayUi.WHITE);

            int flareSize = Math.max(15, cardHeight / 3);
            int starX = Math.round(cardWidth * 0.529f);
            int starY = Math.round(cardHeight * 0.386f);
            MenuArt.rim(graphics, starX - flareSize / 2, starY - flareSize / 2, flareSize, flareSize, glow);

            int border = ARGB.srgbLerp(0.28f + 0.64f * hover + 0.08f * pulse, 0xff66478b, accent);
            graphics.renderOutline(0, 0, cardWidth, cardHeight, border);
            graphics.renderOutline(-1, -1, cardWidth + 2, cardHeight + 2, MenuArt.opacity(accent, glow * 0.46f));
            graphics.fill(0, 0, 13, 1, accent);
            graphics.fill(cardWidth - 13, cardHeight - 1, cardWidth, cardHeight, accent);
            if (hover > 0 && speed > 0) drawSweep(graphics, cardWidth, cardHeight, border, phase, hover);

            String count = Modules.count();
            int countWidth = font.width(GameplayUi.text(count));
            int countX = cardWidth - countWidth - 9;
            int countY = cardHeight - font.lineHeight - 6;
            graphics.fill(countX - 4, countY - 3, cardWidth - 5, countY + font.lineHeight + 2, 0xd3120a1c);
            graphics.drawString(font, GameplayUi.text(count), countX, countY,
                ARGB.srgbLerp(0.52f, accent, GameplayUi.WHITE), false);
        } finally {
            graphics.pose().popMatrix();
        }
    }

    private static void drawSweep(GuiGraphics graphics, int width, int height, int color, float phase, float hover) {
        int travel = Math.round(phase * (width - 1));
        int shine = ARGB.srgbLerp(0.62f, color, GameplayUi.WHITE);
        for (int i = -2; i <= 2; i++) {
            int start = Math.max(0, travel + i * 4);
            int end = Math.min(width, travel + (i + 1) * 4);
            if (start >= end) continue;
            int tint = MenuArt.opacity(shine, hover * (0.82f - Math.abs(i) * 0.24f));
            graphics.fill(start, 0, end, 1, tint);
            graphics.fill(width - end, height - 1, width - start, height, tint);
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        super.render(graphics, mouseX, mouseY, delta);
        GameplayUi.centered(graphics, "[ESC] Return to Game", width / 2, returnHintY, GameplayUi.MUTED);
        transition(graphics);
    }
}
