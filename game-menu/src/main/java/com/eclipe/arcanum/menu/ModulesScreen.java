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
    private static final List<String> SECTIONS = List.of("All", "Favorites", "HUD", "Combat", "Visual", "Performance", "Utility");
    private static final int[] ICONS = {3, 4, 3, 7, 2, 5, 0};
    private static final int CARD_HEIGHT = 54;
    private static final int CARD_BODY = 33;
    private static final int GAP = 7;
    private static final int SURFACE = 0xff14121e;
    private static final int MUTED = 0xffb4abc1;
    private static final int LINE = 0xff30293e;
    private static final int WHITE = 0xfff7f2fc;
    private final List<Card> cards = new ArrayList<>();
    private GameplayUi.Fade scroll = new GameplayUi.Fade(0);
    private String query = "";
    private String section = "All";
    private int left, top, paneWidth, paneHeight, sidebar, gridLeft, gridWidth, gridTop, gridBottom, columns;
    private int searchWidth, countWidth, sidebarDividerY, contentHeight, positionedOffset;
    private float scrollTarget;
    private EditBox search;
    private Feature bindingFeature;

    ModulesScreen(Screen parent) { super(parent, "Eclipe Modules"); }

    @Override
    protected void init() {
        cards.clear();
        paneWidth = Math.min(width - 20, 602);
        paneHeight = Math.min(height - 20, 350);
        left = (width - paneWidth) / 2;
        top = (height - paneHeight) / 2;
        sidebar = paneWidth >= 424 ? 100 : 82;
        gridLeft = left + sidebar + 20;
        gridWidth = left + paneWidth - 15 - gridLeft;
        gridTop = top + 89;
        gridBottom = top + paneHeight - 12;
        columns = Math.clamp((gridWidth + GAP) / (112 + GAP), 1, 3);

        toolbarButton(left + 10, top + 11, 48, "< Hub", -1, this::onClose);
        toolbarButton(left + paneWidth - 153, top + 11, 69, "FPS Boost", 5,
            () -> minecraft.setScreen(new PerformanceScreen(this)));
        toolbarButton(left + paneWidth - 80, top + 11, 70, "HUD Editor", 3,
            () -> minecraft.setScreen(new HudEditorScreen(this)));

        countWidth = gridWidth >= 240 ? 100 : 66;
        searchWidth = gridWidth - countWidth - GAP;
        search = addRenderableWidget(new EditBox(font, gridLeft + 21, top + 56, searchWidth - 26, 12, GameplayUi.text("Search modules")));
        search.setBordered(false);
        search.setTextShadow(false);
        search.setTextColor(WHITE);
        search.setMaxLength(80);
        search.setHint(GameplayUi.text("Search modules"));
        search.setValue(query);
        search.setResponder(value -> {
            query = value;
            scrollTarget = 0;
            rebuildCards();
        });

        int row = Math.clamp((paneHeight - 68) / (SECTIONS.size() + 1), 15, 23);
        for (int index = 0; index < SECTIONS.size(); index++) {
            String label = SECTIONS.get(index);
            navigationButton(top + 51 + index * row, row - 2, label, ICONS[index], () -> {
                if (!section.equals(label)) {
                    section = label;
                    scrollTarget = 0;
                    rebuildCards();
                }
            });
        }
        int settingsY = top + 54 + SECTIONS.size() * row;
        sidebarDividerY = settingsY - 4;
        navigationButton(settingsY, row - 2, "Client Settings", 6,
            () -> minecraft.setScreen(new ClientOptionsScreen(this)));
        rebuildCards();
    }

    private void toolbarButton(int x, int y, int w, String label, int icon, Runnable action) {
        addRenderableWidget(new GameplayUi.Button(x, y, w, 20, label, icon, action) {
            @Override
            protected void renderContents(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
                float focus = hover.to(isHoveredOrFocused() ? 1 : 0, 150);
                int accent = GameplayUi.accent();
                surface(graphics, x, y, w, 20, ARGB.srgbLerp(focus * .22f, SURFACE, accent),
                    ARGB.srgbLerp(focus * .65f, LINE, accent));
                int iconSpace = icon < 0 ? 0 : 14;
                int textWidth = Math.min(w - iconSpace - 8, font.width(GameplayUi.text(label)));
                int start = x + (w - iconSpace - textWidth) / 2;
                if (icon >= 0) MenuArt.icon(graphics, icon, start, y + 4, 12, WHITE);
                GameplayUi.fitted(graphics, label, start + iconSpace, y + 6, textWidth, WHITE);
            }
        });
    }

    private void navigationButton(int y, int h, String label, int icon, Runnable action) {
        int x = left + 13;
        int w = sidebar - 5;
        addRenderableWidget(new GameplayUi.Button(x, y, w, h, label, icon, action) {
            @Override
            protected void renderContents(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
                boolean selected = section.equals(label);
                float focus = hover.to(isHoveredOrFocused() ? 1 : 0, 160);
                int accent = GameplayUi.accent();
                if (selected || focus > 0) {
                    rounded(graphics, x, y, w, h, ARGB.srgbLerp(selected ? .21f : focus * .12f, SURFACE, accent));
                }
                if (selected) graphics.fill(x + 1, y + 4, x + 3, y + h - 4, accent);
                MenuArt.icon(graphics, icon, x + 7, y + (h - 12) / 2, 12, WHITE);
                GameplayUi.fitted(graphics, label, x + 22, y + (h - font.lineHeight) / 2, w - 25, selected ? WHITE : MUTED);
            }
        });
    }

    private void rebuildCards() {
        if (getFocused() instanceof CardButton) setFocused(null);
        for (Card card : cards) for (CardButton button : card.buttons) removeWidget(button);
        cards.clear();

        List<Feature> matches = Modules.find(section, query);
        int available = gridWidth - GAP * (columns - 1);
        for (int i = 0; i < matches.size(); i++) {
            int col = i % columns;
            int x = gridLeft + col * GAP + col * available / columns;
            int y = gridTop + i / columns * (CARD_HEIGHT + GAP);
            int cardWidth = (col + 1) * available / columns - col * available / columns;
            cards.add(new Card(matches.get(i), x, y, cardWidth));
        }
        contentHeight = Math.max(0, (matches.size() + columns - 1) / columns * (CARD_HEIGHT + GAP) - GAP);
        scrollTarget = Math.min(scrollTarget, maxScroll());
        scroll = new GameplayUi.Fade(scrollTarget);
        positionedOffset = Integer.MIN_VALUE;
        position(Math.round(scrollTarget));
    }

    private int maxScroll() { return Math.max(0, contentHeight - (gridBottom - gridTop)); }

    private void position(int offset) {
        if (offset == positionedOffset) return;
        positionedOffset = offset;
        for (Card card : cards) card.position(offset);
    }

    private boolean inGrid(double x, double y) {
        return x >= gridLeft && x < gridLeft + gridWidth && y >= gridTop && y < gridBottom;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        if (x >= gridLeft && x < gridLeft + gridWidth + 6 && y >= gridTop && y < gridBottom) {
            scrollTarget = Math.clamp(scrollTarget - (float) vertical * 31, 0, maxScroll());
            return true;
        }
        return super.mouseScrolled(x, y, horizontal, vertical);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (!recording() && event.button() == 1 && inGrid(event.x(), event.y())) {
            for (Card card : cards) {
                if (card.contains(event.x(), event.y())) {
                    minecraft.setScreen(new ModuleSettingsScreen(this, card.feature));
                    return true;
                }
            }
        }
        boolean handled = super.mouseClicked(event, doubleClick);
        if (getFocused() instanceof CardButton && !children().contains(getFocused())) setFocused(null);
        return handled;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        int accent = GameplayUi.accent();
        int right = left + paneWidth;
        rounded(graphics, left - 2, top + 3, paneWidth + 4, paneHeight, 0x44080510);
        rounded(graphics, left, top, paneWidth, paneHeight, MenuArt.opacity(SURFACE, ClientSettings.global().opacity));
        graphics.fill(left + 8, top, right - 8, top + 1, ARGB.srgbLerp(.48f, LINE, accent));
        graphics.fill(left + 10, top + 40, right - 10, top + 41, LINE);
        rounded(graphics, left + 10, top + 47, sidebar + 1, paneHeight - 59, 0xe9110f1a);
        graphics.fill(left + 18, sidebarDividerY, left + sidebar + 3, sidebarDividerY + 1, LINE);

        float titleScale = paneWidth >= 355 ? 1.35f : 1f;
        graphics.pose().pushMatrix();
        graphics.pose().translate(left + 68, top + (titleScale > 1 ? 15 : 17)).scale(titleScale);
        GameplayUi.fitted(graphics, "Modules", 0, 0, (int) ((paneWidth - 229) / titleScale), WHITE);
        graphics.pose().popMatrix();

        surface(graphics, gridLeft, top + 49, searchWidth, 21, 0xff100e19, search.isFocused() ? accent : LINE);
        ModuleIcons.draw(graphics, Feature.ZOOM, gridLeft + 5, top + 53, 12);
        int countX = gridLeft + searchWidth + GAP;
        rounded(graphics, countX, top + 49, countWidth, 21, ARGB.srgbLerp(.17f, SURFACE, accent));
        rounded(graphics, countX + 7, top + 57, 5, 5, accent);
        String count = Modules.count() + (countWidth > 66 ? " enabled" : " on");
        GameplayUi.fitted(graphics, count, countX + 17, top + 55, countWidth - 22, WHITE);

        String category = section.equals("All") ? "All modules" : section;
        String results = cards.size() + (cards.size() == 1 ? " result" : " results");
        int resultsWidth = font.width(GameplayUi.text(results));
        GameplayUi.text(graphics, category, gridLeft, top + 76, gridWidth - resultsWidth - GAP, WHITE);
        GameplayUi.text(graphics, results, gridLeft + gridWidth - resultsWidth, top + 76, resultsWidth, MUTED);

        super.render(graphics, mouseX, mouseY, delta);
        int offset = Math.round(scroll.to(scrollTarget, 175));
        position(offset);
        graphics.enableScissor(gridLeft, gridTop, gridLeft + gridWidth, gridBottom);
        for (Card card : cards) if (card.visible()) card.render(graphics, mouseX, mouseY, delta);
        graphics.disableScissor();
        if (cards.isEmpty()) renderEmpty(graphics);
        if (maxScroll() > 0) {
            int gridHeight = gridBottom - gridTop;
            int thumbHeight = Math.max(8, gridHeight * gridHeight / contentHeight);
            int y = gridTop + offset * (gridHeight - thumbHeight) / maxScroll();
            graphics.fill(gridLeft + gridWidth + 4, gridTop, gridLeft + gridWidth + 6, gridBottom, LINE);
            graphics.fill(gridLeft + gridWidth + 4, y, gridLeft + gridWidth + 6, y + thumbHeight,
                ARGB.srgbLerp(.7f, LINE, accent));
        }
        if (recording()) renderBinding(graphics);
        transition(graphics);
    }

    private void renderEmpty(GuiGraphics graphics) {
        boolean emptyFavorites = section.equals("Favorites") && query.isBlank();
        int y = gridTop + Math.min(30, (gridBottom - gridTop) / 4);
        int center = gridLeft + gridWidth / 2;
        MenuArt.icon(graphics, emptyFavorites ? 4 : 3, center - 9, y, 18, WHITE);
        GameplayUi.centered(graphics, emptyFavorites ? "No favorites yet" : "No matching modules", center, y + 24, WHITE);
        String hint = emptyFavorites ? "Star a module to save it here." : "Try another search or category.";
        int hintWidth = Math.min(gridWidth - 4, font.width(GameplayUi.text(hint)));
        GameplayUi.fitted(graphics, hint, center - hintWidth / 2, y + 38, hintWidth, MUTED);
    }

    private void renderBinding(GuiGraphics graphics) {
        graphics.nextStratum();
        graphics.fill(left, top, left + paneWidth, top + paneHeight, 0x85090711);
        int w = Math.min(236, paneWidth - 20);
        int x = left + (paneWidth - w) / 2;
        int y = top + (paneHeight - 58) / 2;
        surface(graphics, x, y, w, 58, SURFACE, GameplayUi.accent());
        String title = "Bind " + bindingFeature.title;
        int titleWidth = Math.min(w - 16, font.width(GameplayUi.text(title)));
        GameplayUi.fitted(graphics, title, x + (w - titleWidth) / 2, y + 9, titleWidth, WHITE);
        GameplayUi.centered(graphics, "Press a key or mouse button", x + w / 2, y + 25, WHITE);
        GameplayUi.centered(graphics, "Backspace clears  /  Esc cancels", x + w / 2, y + 41, MUTED);
    }

    private static void surface(GuiGraphics graphics, int x, int y, int w, int h, int fill, int edge) {
        rounded(graphics, x, y, w, h, edge);
        rounded(graphics, x + 1, y + 1, w - 2, h - 2, fill);
    }

    private static void rounded(GuiGraphics graphics, int x, int y, int w, int h, int color) {
        graphics.fill(x + 2, y, x + w - 2, y + 1, color);
        graphics.fill(x + 1, y + 1, x + w - 1, y + 2, color);
        graphics.fill(x, y + 2, x + w, y + h - 2, color);
        graphics.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, color);
        graphics.fill(x + 2, y + h - 1, x + w - 2, y + h, color);
    }

    private enum Action { TOGGLE, FAVORITE, BIND, SETTINGS }

    private final class Card {
        private final Feature feature;
        private final int x, w, unscrolled;
        private final List<CardButton> buttons;
        private final GameplayUi.Fade toggled;
        private final GameplayUi.Fade hovered = new GameplayUi.Fade(0);
        private final List<FormattedCharSequence> titleLines;
        private final float titleScale;
        private int y;

        Card(Feature feature, int x, int y, int width) {
            this.feature = feature;
            this.x = x;
            w = width;
            unscrolled = y;
            toggled = new GameplayUi.Fade(Modules.enabled(feature) ? 1 : 0);
            Component title = GameplayUi.text(feature.title);
            int titleWidth = w - 62;
            titleScale = Math.clamp(titleWidth / (float) Math.max(1, font.width(title)), .82f, 1f);
            titleLines = font.split(title, Math.max(1, (int) (titleWidth / titleScale)));
            buttons = List.of(
                addWidget(new CardButton(this, Action.TOGGLE, x + 1, 1, w - 2, CARD_BODY - 1, feature.title,
                    feature.title + "\n" + feature.description)),
                addWidget(new CardButton(this, Action.FAVORITE, x + 6, 36, 17, 15, "Favorite " + feature.title, "Toggle favorite")),
                addWidget(new CardButton(this, Action.BIND, x + 27, 36, Math.min(66, w - 53), 15, "Bind " + feature.title, "Change keybind")),
                addWidget(new CardButton(this, Action.SETTINGS, x + w - 23, 36, 17, 15, feature.title + " settings", "Module settings"))
            );
        }

        void position(int offset) {
            y = unscrolled - offset;
            for (CardButton button : buttons) {
                button.setY(y + button.relativeY);
                button.visible = button.getY() < gridBottom && button.getY() + button.getHeight() > gridTop;
            }
        }

        boolean visible() { return y < gridBottom && y + CARD_HEIGHT > gridTop; }

        boolean contains(double mouseX, double mouseY) {
            return mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + CARD_HEIGHT;
        }

        void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
            var state = ClientSettings.module(feature);
            float on = toggled.to(state.enabled ? 1 : 0, 165);
            float over = hovered.to(inGrid(mouseX, mouseY) && contains(mouseX, mouseY) ? 1 : 0, 150);
            int accent = GameplayUi.accent();
            int fill = ARGB.srgbLerp(.10f * on + .08f * over, 0xff191623, accent);
            int border = ARGB.srgbLerp(.32f * on + .24f * over, LINE, accent);
            surface(graphics, x, y, w, CARD_HEIGHT, fill, border);
            graphics.fill(x + 6, y + CARD_BODY, x + w - 6, y + CARD_BODY + 1, border);

            for (CardButton button : buttons) if (button.visible) button.render(graphics, mouseX, mouseY, delta);

            int tile = ARGB.srgbLerp(.16f + .13f * on, SURFACE, accent);
            rounded(graphics, x + 7, y + 6, 21, 21, tile);
            ModuleIcons.draw(graphics, feature, x + 9, y + 8, 17);
            graphics.pose().pushMatrix();
            graphics.pose().translate(x + 33, y + (titleLines.size() > 1 ? 4 : 8)).scale(titleScale);
            for (int line = 0; line < Math.min(2, titleLines.size()); line++) {
                graphics.drawString(font, titleLines.get(line), 0, line * 9, WHITE, false);
            }
            graphics.pose().popMatrix();
            GameplayUi.fitted(graphics, feature.category.label, x + 33, y + 21, w - 62, MUTED);

            int switchX = x + w - 26;
            rounded(graphics, switchX, y + 12, 19, 9, ARGB.srgbLerp(on, 0xff4c445a, accent));
            int knob = switchX + 2 + Math.round(9 * on);
            graphics.fill(knob, y + 14, knob + 6, y + 19, WHITE);
        }
    }

    private final class CardButton extends AbstractButton {
        private final Card card;
        private final Action action;
        private final int relativeY;

        CardButton(Card card, Action action, int x, int y, int width, int height, String label, String tooltip) {
            super(x, card.unscrolled + y, width, height, GameplayUi.text(label));
            this.card = card;
            this.action = action;
            relativeY = y;
            setTooltip(Tooltip.create(GameplayUi.text(tooltip)));
            setTooltipDelay(Duration.ofMillis(500));
        }

        @Override
        public boolean isMouseOver(double x, double y) {
            return inGrid(x, y) && super.isMouseOver(x, y);
        }

        @Override
        public boolean mouseClicked(MouseButtonEvent input, boolean doubleClick) {
            return inGrid(input.x(), input.y()) && super.mouseClicked(input, doubleClick);
        }

        @Override
        public void onPress(InputWithModifiers input) {
            Feature feature = card.feature;
            switch (action) {
                case TOGGLE -> Modules.toggle(feature);
                case FAVORITE -> {
                    var state = ClientSettings.module(feature);
                    state.favorite = !state.favorite;
                    ClientSettings.save();
                    if (section.equals("Favorites")) rebuildCards();
                }
                case BIND -> {
                    bindingFeature = feature;
                    record(key -> Modules.bind(feature, key));
                }
                case SETTINGS -> minecraft.setScreen(new ModuleSettingsScreen(ModulesScreen.this, feature));
            }
        }

        @Override
        protected void renderContents(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
            int x = getX(), y = getY(), w = getWidth(), h = getHeight();
            boolean highlight = isMouseOver(mouseX, mouseY) || isFocused();
            int accent = GameplayUi.accent();
            var state = ClientSettings.module(card.feature);
            if (action == Action.TOGGLE) {
                if (isFocused()) graphics.renderOutline(x + 2, y + 2, w - 4, h - 3, accent);
                return;
            }
            if (highlight || action == Action.BIND) {
                rounded(graphics, x, y, w, h, highlight ? ARGB.srgbLerp(.25f, SURFACE, accent) : 0xff272233);
            }
            switch (action) {
                case FAVORITE -> GameplayUi.centered(graphics, state.favorite ? "★" : "☆", x + w / 2, y + 3,
                    state.favorite ? 0xffffd68d : MUTED);
                case SETTINGS -> MenuArt.icon(graphics, 6, x + 2, y + 1, 13, highlight ? WHITE : MUTED);
                case BIND -> {
                    String key = Modules.keyLabel(state.key);
                    int textWidth = Math.min(w - 6, font.width(GameplayUi.text(key)));
                    GameplayUi.fitted(graphics, key, x + (w - textWidth) / 2, y + 3, textWidth, state.key == -1 ? MUTED : WHITE);
                }
                default -> { }
            }
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) { defaultButtonNarrationText(output); }
    }
}
