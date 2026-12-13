package com.eclipe.arcanum.menu;

import com.eclipe.arcanum.menu.Modules.Feature;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.ARGB;
import net.minecraft.util.FormattedCharSequence;

final class ModulesScreen extends GameplayScreen {
    private static final List<String> SECTIONS = List.of("All", "Favorites", "HUD", "Combat", "Visual", "Performance", "Utility", "Client Settings");
    private static final int[] ICONS = {3,4,3,7,2,5,0,6};
    private static final int CARD_HEIGHT = 53;
    private static final int CARD_FOOTER = 36;
    private static final int GAP = 5;
    private final List<Card> cards = new ArrayList<>();
    private final GameplayUi.Fade scroll = new GameplayUi.Fade(0);
    private String query = "";
    private String section = "All";
    private int left, top, paneWidth, paneHeight, sidebar, gridLeft, gridWidth, gridTop, gridBottom, columns;
    private float scrollTarget;
    private int contentHeight;
    private int positionedOffset;
    private EditBox search;

    ModulesScreen(Screen parent) { super(parent, "Eclipe Modules"); }

    @Override
    protected void init() {
        cards.clear();
        paneWidth = Math.min(width - 24, 586);
        paneHeight = Math.min(height - 24, 338);
        left = (width - paneWidth) / 2;
        top = (height - paneHeight) / 2;
        sidebar = paneWidth >= 390 ? 91 : 74;
        gridLeft = left + sidebar + 9;
        gridWidth = left + paneWidth - 10 - gridLeft;
        gridTop = top + 53;
        gridBottom = top + paneHeight - 9;
        columns = gridWidth >= 188 ? 3 : 2;

        button(left + 7, top + 7, 54, 17, "< Hub", -1, this::onClose);
        button(left + paneWidth - 150, top + 7, 75, 17, "FPS Boost", 5,
            () -> minecraft.setScreen(new PerformanceScreen(this)));
        button(left + paneWidth - 71, top + 7, 64, 17, "HUD Editor", 3,
            () -> minecraft.setScreen(new HudEditorScreen(this)));
        search = addRenderableWidget(new EditBox(font, gridLeft + 22, top + 34, gridWidth - 27, 14, Component.literal("Search modules")));
        search.setBordered(false);
        search.setTextShadow(false);
        search.setTextColor(GameplayUi.WHITE);
        search.setMaxLength(80);
        search.setHint(GameplayUi.text("Search modules"));
        search.setValue(query);
        search.setResponder(value -> {
            query = value;
            scrollTarget = 0;
            rebuildCards();
        });
        int rowHeight = Math.clamp((paneHeight - 61) / SECTIONS.size(), 15, 23);
        for (int index = 0; index < SECTIONS.size(); index++) {
            String label = SECTIONS.get(index);
            int icon = ICONS[index];
            addRenderableWidget(new GameplayUi.Button(left + 6, gridTop + index * rowHeight, sidebar - 2, rowHeight - 2, label, icon, () -> {
                if (label.equals("Client Settings")) {
                    minecraft.setScreen(new ClientOptionsScreen(this));
                } else if (!section.equals(label)) {
                    section = label;
                    scrollTarget = 0;
                    rebuildCards();
                }
            }) {
                private final GameplayUi.Fade selected = new GameplayUi.Fade(0);

                @Override
                protected void renderContents(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
                    float fill = selected.to(section.equals(label) ? 1 : 0, 170);
                    float hoverFill = hover.to(isHoveredOrFocused() ? 1 : 0, 180);
                    int x = getX();
                    int y = getY();
                    float highlight = Math.max(fill, hoverFill * .55f);
                    if (highlight > 0) graphics.fill(x, y, x + getWidth(), y + getHeight(), MenuArt.opacity(GameplayUi.HOVER, highlight));
                    if (fill > 0) graphics.fill(x, y + 3, x + 2, y + getHeight() - 3, MenuArt.opacity(GameplayUi.accent(), fill));
                    MenuArt.icon(graphics, icon, x + 5, y + (getHeight() - 12) / 2, 12, GameplayUi.WHITE);
                    GameplayUi.fitted(graphics, label, x + 19, y + (getHeight() - 9) / 2, getWidth() - 21,
                        section.equals(label) ? GameplayUi.WHITE : GameplayUi.MUTED);
                }
            });
        }
        rebuildCards();
    }

    private void rebuildCards() {
        for (Card card : cards) removeWidget(card);
        cards.clear();
        List<Feature> matches = Modules.find(section, query);
        int cardWidth = (gridWidth - GAP * (columns - 1)) / columns;
        for (int i = 0; i < matches.size(); i++) {
            int x = gridLeft + i % columns * (cardWidth + GAP);
            int y = gridTop + i / columns * (CARD_HEIGHT + GAP);
            Card card = new Card(matches.get(i), x, y, cardWidth);
            cards.add(addWidget(card));
        }
        contentHeight = Math.max(0, (matches.size() + columns - 1) / columns * (CARD_HEIGHT + GAP) - GAP);
        scrollTarget = Math.min(scrollTarget, maxScroll());
        positionedOffset = Integer.MIN_VALUE;
        position(Math.round(scrollTarget));
    }

    private int maxScroll() { return Math.max(0, contentHeight - (gridBottom - gridTop)); }

    private void position(int offset) {
        if (offset == positionedOffset) return;
        positionedOffset = offset;
        for (Card card : cards) {
            card.setY(card.unscrolled - offset);
            card.visible = card.getY() < gridBottom && card.getY() + card.getHeight() > gridTop;
        }
    }

    @Override
    public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        if (x >= gridLeft && x <= gridLeft + gridWidth && y >= gridTop && y < gridBottom) {
            scrollTarget = Math.clamp(scrollTarget - (float) vertical * 29, 0, maxScroll());
            return true;
        }
        return super.mouseScrolled(x, y, horizontal, vertical);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        GameplayUi.frame(graphics, left, top, paneWidth, paneHeight, GameplayUi.PANEL, GameplayUi.BORDER);
        int accent = GameplayUi.accent();
        graphics.fill(left + 1, top, left + 29, top + 1, accent);
        graphics.fill(left + 7, top + 28, left + paneWidth - 7, top + 29, GameplayUi.BORDER);
        graphics.fill(left + 6, gridTop, left + sidebar + 4, gridBottom, 0xc30e0b15);
        String count = Modules.count();
        GameplayUi.text(graphics, "MODULES", left + 68, top + 11, 52, GameplayUi.WHITE);
        int badgeWidth = font.width(GameplayUi.text(count)) + 8;
        boolean countFitsHeader = 120 + badgeWidth + 5 <= paneWidth - 150;
        int badgeX = left + (countFitsHeader ? 120 : 7);
        int badgeY = top + (countFitsHeader ? 9 : 33);
        GameplayUi.frame(graphics, badgeX, badgeY, badgeWidth, 13, GameplayUi.HOVER, GameplayUi.BORDER);
        GameplayUi.text(graphics, count, badgeX + 4, badgeY + 2, badgeWidth - 8, 0xffd7b0ff);
        GameplayUi.frame(graphics, gridLeft, top + 31, gridWidth, 17, GameplayUi.BLACK,
            search.isFocused() ? accent : GameplayUi.BORDER);
        ModuleIcons.draw(graphics, Feature.ZOOM, gridLeft + 5, top + 33, 12);
        super.render(graphics, mouseX, mouseY, delta);

        int position = Math.round(scroll.to(scrollTarget, 175));
        position(position);
        graphics.enableScissor(gridLeft, gridTop, gridLeft + gridWidth, gridBottom);
        for (Card card : cards) if (card.visible) card.render(graphics, mouseX, mouseY, delta);
        graphics.disableScissor();
        if (cards.isEmpty()) GameplayUi.text(graphics, "No matching modules", gridLeft + 4, gridTop + 6, gridWidth - 8, GameplayUi.MUTED);
        if (maxScroll() > 0) {
            int thumbHeight = Math.max(8, (gridBottom - gridTop) * (gridBottom - gridTop) / contentHeight);
            int y = gridTop + position * (gridBottom - gridTop - thumbHeight) / maxScroll();
            graphics.fill(gridLeft + gridWidth + 2, gridTop, gridLeft + gridWidth + 4, gridBottom, GameplayUi.BORDER);
            graphics.fill(gridLeft + gridWidth + 2, y, gridLeft + gridWidth + 4, y + thumbHeight, accent);
        }
        if (recording()) GameplayUi.centered(graphics, "Press a key or mouse button · Backspace clears · Esc cancels", width / 2, height - 12, GameplayUi.WHITE);
        transition(graphics);
    }

    private final class Card extends AbstractButton {
        private final Feature feature;
        private final int unscrolled;
        private final GameplayUi.Fade hovered = new GameplayUi.Fade(0);
        private final GameplayUi.Fade toggled;
        private final boolean compact;
        private final float titleScale;
        private final List<FormattedCharSequence> titleLines;

        Card(Feature feature, int x, int y, int width) {
            super(x, y, width, CARD_HEIGHT, Component.literal(feature.title));
            this.feature = feature;
            unscrolled = y;
            toggled = new GameplayUi.Fade(Modules.enabled(feature) ? 1 : 0);
            compact = width < 86;
            int titleWidth = width - (compact ? 12 : 35);
            var title = GameplayUi.text(feature.title);
            titleScale = Math.clamp(titleWidth / (float) Math.max(1, font.width(title)), .78f, 1f);
            titleLines = font.split(title, Math.max(1, (int) (titleWidth / titleScale)));
            if (titleLines.size() > 2) {
                setTooltip(Tooltip.create(title));
                setTooltipDelay(Duration.ofMillis(450));
            }
        }

        @Override
        public boolean mouseClicked(MouseButtonEvent mouse, boolean doubleClick) {
            if (visible && isMouseOver(mouse.x(), mouse.y()) && mouse.button() == 1) {
                minecraft.setScreen(new ModuleSettingsScreen(ModulesScreen.this, feature));
                return true;
            }
            return super.mouseClicked(mouse, doubleClick);
        }

        @Override
        public boolean isMouseOver(double x, double y) { return y >= gridTop && y < gridBottom && super.isMouseOver(x, y); }

        @Override
        public void onPress(InputWithModifiers input) {
            if (input instanceof MouseButtonEvent mouse) {
                double x = mouse.x() - getX();
                double y = mouse.y() - getY();
                if (y < 16 && x >= getWidth() - 18) {
                    minecraft.setScreen(new ModuleSettingsScreen(ModulesScreen.this, feature));
                    return;
                }
                if (y >= CARD_FOOTER && x < 17) {
                    var state = ClientSettings.module(feature);
                    state.favorite = !state.favorite;
                    ClientSettings.save();
                    if (section.equals("Favorites")) rebuildCards();
                    return;
                }
                if (y >= CARD_FOOTER && x < getWidth() - 27) {
                    record(key -> Modules.bind(feature, key));
                    return;
                }
            }
            Modules.toggle(feature);
        }

        @Override
        protected void renderContents(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
            int x = getX(), y = getY(), w = getWidth();
            var state = ClientSettings.module(feature);
            float activeAmount = toggled.to(state.enabled ? 1 : 0, 165);
            float over = hovered.to((isMouseOver(mouseX, mouseY) || isFocused()) ? 1 : 0, 175);
            int accent = GameplayUi.accent();
            int body = ARGB.srgbLerp(activeAmount * .62f + over * .38f, GameplayUi.CARD, GameplayUi.HOVER);
            int border = ARGB.srgbLerp(activeAmount * .45f + over * .55f, GameplayUi.BORDER, accent);
            GameplayUi.frame(graphics, x, y, w, CARD_HEIGHT, body, border);
            if (activeAmount > 0) graphics.fill(x, y + 2, x + 2, y + CARD_HEIGHT - 2, MenuArt.opacity(accent, activeAmount));
            int tileSize = compact ? 14 : 23;
            int iconSize = compact ? 12 : 16;
            int tileX = x + 6;
            int tileY = y + (compact ? 4 : 7);
            int tileBorder = ARGB.srgbLerp(.15f + .35f * over + .35f * activeAmount, GameplayUi.BORDER, accent);
            GameplayUi.frame(graphics, tileX, tileY, tileSize, tileSize, 0xff271839, tileBorder);
            ModuleIcons.draw(graphics, feature, tileX + (tileSize - iconSize) / 2, tileY + (tileSize - iconSize + 1) / 2, iconSize);
            int labelX = tileX + tileSize + 3;
            GameplayUi.fitted(graphics, feature.category.label, labelX, y + 6, x + w - 19 - labelX, 0xffc2acce);

            int gearX = x + w - 17;
            boolean gearHovered = isMouseOver(mouseX, mouseY) && mouseX >= gearX - 1 && mouseY < y + 16;
            if (gearHovered) GameplayUi.frame(graphics, gearX, y + 3, 14, 13, GameplayUi.HOVER, accent);
            MenuArt.icon(graphics, 6, gearX + 2, y + 4, 10, GameplayUi.WHITE);

            graphics.pose().pushMatrix();
            graphics.pose().translate(compact ? x + 6 : labelX, y + (compact ? 19 : titleLines.size() > 1 ? 16 : 20)).scale(titleScale);
            for (int line = 0; line < Math.min(2, titleLines.size()); line++) {
                graphics.drawString(font, titleLines.get(line), 0, line * 10, GameplayUi.WHITE, false);
            }
            graphics.pose().popMatrix();

            graphics.fill(x + 1, y + CARD_FOOTER, x + w - 1, y + CARD_HEIGHT - 1, 0x600c0912);
            graphics.fill(x + 1, y + CARD_FOOTER, x + w - 1, y + CARD_FOOTER + 1, border);
            GameplayUi.text(graphics, state.favorite ? "★" : "☆", x + 6, y + 41, 10, state.favorite ? 0xffffd284 : GameplayUi.MUTED);
            GameplayUi.fitted(graphics, Modules.keyLabel(state.key), x + 18, y + 41, w - 46, GameplayUi.MUTED);
            GameplayUi.toggle(graphics, x + w - 24, y + 40, activeAmount);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) { defaultButtonNarrationText(output); }
    }
}
