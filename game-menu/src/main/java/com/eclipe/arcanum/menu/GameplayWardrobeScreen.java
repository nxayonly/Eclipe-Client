package com.eclipe.arcanum.menu;

import static com.eclipe.arcanum.menu.GameplayUi.rounded;
import static com.eclipe.arcanum.menu.GameplayUi.surface;

import com.eclipe.arcanum.menu.WardrobeCatalog.Extra;
import com.eclipe.arcanum.menu.WardrobeCatalog.Item;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.BooleanSupplier;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.util.ARGB;
import net.minecraft.util.FormattedCharSequence;

final class GameplayWardrobeScreen extends GameplayScreen {
    private static final List<String> SECTIONS = List.of("Capes", "Wings", "Hats", "Accessories", "Particles", "Badges");
    private static final int[] TAB_ICONS = {4, 3, 6, 2, 5, 0};
    private static final String[] RARITIES = {"Common", "Rare", "Epic", "Legendary", "Mythic"};
    private static final int[] RARITY_COLORS = {0xffbab5c4, 0xff7edbec, 0xffc084fc, 0xffffce69, 0xffff8296};
    private static final int COLS = 3;
    private static final int GAP = 6;
    private static final int PANEL = 0xff15121f;
    private static final int SURFACE = 0xff100e18;
    private static final int LINE = 0xff30273e;
    private static final int MUTED = 0xffb6acc6;

    private final List<CosmeticButton> cards = new ArrayList<>();
    private GameplayUi.Fade scroll = new GameplayUi.Fade(0);
    private String section = "Capes";
    private String status = "";
    private PlayerPreview preview;
    private int left, top, paneWidth, paneHeight, sectionTop, sectionBottom;
    private int previewLeft, previewWidth, collectionLeft, gridX, gridWidth, gridTop, gridBottom;
    private int artHeight, cardHeight, contentHeight, positionedOffset;
    private float scrollTarget;

    GameplayWardrobeScreen(Screen parent) { super(parent, "Eclipe Cosmetics Wardrobe"); }

    @Override
    protected void init() {
        cards.clear();
        paneWidth = Math.min(width - 18, 742);
        paneHeight = Math.min(height - 18, 448);
        left = (width - paneWidth) / 2;
        top = (height - paneHeight) / 2;
        sectionTop = top + 57;
        sectionBottom = top + paneHeight - 9;
        previewLeft = left + 9;
        previewWidth = Math.clamp(paneWidth * 26 / 100, 83, 185);
        collectionLeft = previewLeft + previewWidth + 8;
        gridX = collectionLeft + 8;
        gridWidth = left + paneWidth - 23 - gridX;
        gridTop = sectionTop + 23;
        gridBottom = sectionBottom - 17;
        artHeight = Math.clamp(paneHeight / 7, 32, 58);
        cardHeight = artHeight + 43;

        addNavigation();
        addPreview();
        addCards();
    }

    private void addNavigation() {
        int right = left + paneWidth;
        control(left + 9, top + 9, 44, 19, "< Back", -1, () -> false, this::onClose);
        control(right - 126, top + 9, 61, 19, ClientSettings.global().chroma ? "Chroma ON" : "Chroma OFF", -1,
            () -> ClientSettings.global().chroma, () -> {
                ClientSettings.global().chroma = !ClientSettings.global().chroma;
                ClientSettings.save();
                rebuildWidgets();
            });
        control(right - 60, top + 9, 51, 19, "Clear All", -1, () -> false, () ->
            status = MenuPreferences.get().clearEquipment() ? "Equipment cleared" : "Could not save equipment");

        int available = paneWidth - 18 - (SECTIONS.size() - 1) * 4;
        for (int i = 0; i < SECTIONS.size(); i++) {
            String tab = SECTIONS.get(i);
            int x = left + 9 + i * 4 + i * available / SECTIONS.size();
            int w = (i + 1) * available / SECTIONS.size() - i * available / SECTIONS.size();
            control(x, top + 34, w, 17, tab, w >= 58 ? TAB_ICONS[i] : -1, () -> section.equals(tab), () -> {
                if (section.equals(tab)) return;
                section = tab;
                status = "";
                scrollTarget = 0;
                if (tab.equals("Capes")) preview.face(22);
                rebuildWidgets();
            });
        }
    }

    private void addPreview() {
        int x = previewLeft + 7;
        int y = sectionTop + 22;
        int w = previewWidth - 14;
        PlayerPreview replacement = new PlayerPreview(x + 1, y + 1, w - 2, sectionBottom - y - 62, 22);
        if (preview != null) replacement.copyView(preview);
        preview = addRenderableWidget(replacement);

        int available = w - 6;
        int controlsY = sectionBottom - 42;
        String[] labels = {"Front", "Back", "Spin", "Zoom -", "Zoom +", "Reset"};
        Runnable[] actions = {() -> preview.face(192), () -> preview.face(22), preview::spin,
            () -> preview.zoom(-.1f), () -> preview.zoom(.1f), () -> { preview.resetZoom(); preview.face(192); }};
        for (int i = 0; i < labels.length; i++) {
            int col = i % COLS;
            int buttonX = x + col * 3 + col * available / COLS;
            int buttonWidth = (col + 1) * available / COLS - col * available / COLS;
            control(buttonX, controlsY + i / COLS * 17, buttonWidth, 14, labels[i], -1,
                i == 2 ? preview::spinning : () -> false, actions[i]);
        }
    }

    private void control(int x, int y, int w, int h, String label, int icon, BooleanSupplier selected, Runnable action) {
        addRenderableWidget(new GameplayUi.Button(x, y, w, h, label, icon, action) {
            @Override
            protected void renderContents(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
                boolean active = selected.getAsBoolean();
                float focus = hover.to(isHoveredOrFocused() ? 1 : 0, 150);
                int accent = GameplayUi.accent();
                float emphasis = (active ? .23f : .05f) + focus * .16f;
                surface(graphics, x, y, w, h, ARGB.srgbLerp(emphasis, SURFACE, accent), ARGB.srgbLerp(emphasis, LINE, accent));
                int iconWidth = icon < 0 ? 0 : 13;
                int labelWidth = Math.min(w - iconWidth - 5, font.width(GameplayUi.text(label)));
                int start = x + (w - iconWidth - labelWidth) / 2;
                if (icon >= 0) MenuArt.icon(graphics, icon, start, y + (h - 11) / 2, 11, GameplayUi.WHITE);
                GameplayUi.fitted(graphics, label, start + iconWidth, y + (h - font.lineHeight) / 2,
                    labelWidth, active || focus > 0 ? GameplayUi.WHITE : MUTED);
            }
        });
    }

    private void addCards() {
        List<Extra> items = items();
        int available = gridWidth - (COLS - 1) * GAP;
        for (int i = 0; i < items.size(); i++) {
            int col = i % COLS;
            int x = gridX + col * GAP + col * available / COLS;
            int y = gridTop + i / COLS * (cardHeight + GAP);
            int w = (col + 1) * available / COLS - col * available / COLS;
            cards.add(addWidget(new CosmeticButton(items.get(i), x, y, w)));
        }
        int rows = (items.size() + COLS - 1) / COLS;
        contentHeight = Math.max(0, rows * (cardHeight + GAP) - GAP);
        scrollTarget = Math.clamp(scrollTarget, 0, maxScroll());
        scroll = new GameplayUi.Fade(scrollTarget);
        positionedOffset = Integer.MIN_VALUE;
        position(Math.round(scrollTarget));
    }

    private List<String> slots() {
        return switch (section) {
            case "Hats" -> List.of("Hats", "Crowns");
            case "Accessories" -> List.of("Accessories", "Back Accessories");
            case "Particles" -> List.of("Particles", "Auras");
            default -> List.of(section);
        };
    }

    private List<Extra> items() {
        List<String> slots = slots();
        List<Extra> result = new ArrayList<>();
        for (var slot : WardrobeCatalog.SLOTS) {
            if (slots.contains(slot.name())) for (var item : slot.items()) result.add(new Extra(slot.name(), item));
        }
        for (var extra : WardrobeCatalog.EXTRA) if (slots.contains(extra.slot())) result.add(extra);
        return result;
    }

    private static String label(Item item) {
        return switch (item.id()) {
            case "cape-arcanum" -> "Eclipe Arcanum Cape";
            case "cape-galaxy" -> "Galaxy Nebula Cape";
            default -> item.label();
        };
    }

    private int maxScroll() { return Math.max(0, contentHeight - (gridBottom - gridTop)); }

    private void position(int offset) {
        if (offset == positionedOffset) return;
        positionedOffset = offset;
        for (var card : cards) {
            card.setY(card.unscrolled - offset);
            card.visible = card.getY() < gridBottom && card.getY() + cardHeight > gridTop;
        }
    }

    private boolean inGrid(double x, double y) {
        return x >= gridX && x < gridX + gridWidth && y >= gridTop && y < gridBottom;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        if (inGrid(x, y) || (x >= gridX + gridWidth && x < gridX + gridWidth + 7 && y >= gridTop && y < gridBottom)) {
            scrollTarget = Math.clamp(scrollTarget - (float) vertical * 32, 0, maxScroll());
            return true;
        }
        if (preview.isMouseOver(x, y)) {
            preview.zoom((float) vertical * .09f);
            return true;
        }
        return super.mouseScrolled(x, y, horizontal, vertical);
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        if (minecraft.level == null) {
            MenuArt.background(graphics, width, height, MenuPreferences.get().options.originalBackdrop);
        } else {
            super.renderBackground(graphics, mouseX, mouseY, delta);
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        int accent = GameplayUi.accent();
        int right = left + paneWidth;
        rounded(graphics, left - 2, top + 3, paneWidth + 4, paneHeight, 0x50080511);
        rounded(graphics, left, top, paneWidth, paneHeight, MenuArt.opacity(PANEL, ClientSettings.global().opacity));
        graphics.fill(left + 8, top, right - 8, top + 1, ARGB.srgbLerp(.56f, LINE, accent));
        drawHeading(graphics);
        drawPreviewPanel(graphics, accent);
        rounded(graphics, collectionLeft, sectionTop, right - 9 - collectionLeft, sectionBottom - sectionTop, SURFACE);
        GameplayUi.fitted(graphics, section, gridX, sectionTop + 8, gridWidth - 50, GameplayUi.WHITE);
        String count = cards.size() + (cards.size() == 1 ? " item" : " items");
        int countWidth = font.width(GameplayUi.text(count));
        GameplayUi.text(graphics, count, gridX + gridWidth - countWidth, sectionTop + 8, countWidth, MUTED);

        super.render(graphics, mouseX, mouseY, delta);
        int offset = Math.round(scroll.to(scrollTarget, 180));
        position(offset);
        graphics.enableScissor(gridX, gridTop, gridX + gridWidth, gridBottom);
        for (var card : cards) if (card.visible) card.render(graphics, mouseX, mouseY, delta);
        graphics.disableScissor();
        drawScrollBar(graphics, offset, accent);
        GameplayUi.fitted(graphics, status, gridX, gridBottom + 5, gridWidth, MUTED);
        transition(graphics);
    }

    private void drawHeading(GuiGraphics graphics) {
        float scale = paneWidth >= 380 ? 1.32f : 1;
        graphics.pose().pushMatrix();
        graphics.pose().translate(left + 62, top + (scale > 1 ? 13 : 15)).scale(scale);
        GameplayUi.fitted(graphics, "Cosmetics Wardrobe", 0, 0, (int) ((paneWidth - 191) / scale), GameplayUi.WHITE);
        graphics.pose().popMatrix();
    }

    private void drawPreviewPanel(GuiGraphics graphics, int accent) {
        rounded(graphics, previewLeft, sectionTop, previewWidth, sectionBottom - sectionTop, SURFACE);
        GameplayUi.fitted(graphics, "Player preview", previewLeft + 7, sectionTop + 8, previewWidth - 14, GameplayUi.WHITE);
        int stageX = preview.getX() - 1;
        int stageY = preview.getY() - 1;
        int stageWidth = preview.getWidth() + 2;
        int stageHeight = preview.getHeight() + 2;
        surface(graphics, stageX, stageY, stageWidth, stageHeight, 0xff1a1427, LINE);
        graphics.fillGradient(stageX + 2, stageY + 3, stageX + stageWidth - 2, stageY + stageHeight - 3,
            ARGB.srgbLerp(.17f, 0xff171323, accent), 0xff130f1d);
        String equipped = slots().stream().map(WardrobeCatalog::active).filter(Objects::nonNull).findFirst()
            .map(GameplayWardrobeScreen::label).orElse("No item equipped");
        GameplayUi.fitted(graphics, equipped, previewLeft + 7, sectionBottom - 54, previewWidth - 14, MUTED);
        GameplayUi.centered(graphics, preview.zoomPercent() + "% zoom", previewLeft + previewWidth / 2, sectionBottom - 9, MUTED);
    }

    private void drawScrollBar(GuiGraphics graphics, int offset, int accent) {
        if (maxScroll() <= 0) return;
        int viewport = gridBottom - gridTop;
        int thumb = Math.max(8, viewport * viewport / contentHeight);
        int y = gridTop + offset * (viewport - thumb) / maxScroll();
        int x = gridX + gridWidth + 4;
        graphics.fill(x, gridTop, x + 2, gridBottom, LINE);
        graphics.fill(x, y, x + 2, y + thumb, ARGB.srgbLerp(.74f, LINE, accent));
    }

    private final class CosmeticButton extends GameplayUi.Button {
        private final Extra entry;
        private final int unscrolled;
        private final float titleScale;
        private final List<FormattedCharSequence> titleLines;
        private final GameplayUi.Fade equippedGlow = new GameplayUi.Fade(0);

        CosmeticButton(Extra entry, int x, int y, int w) {
            super(x, y, w, cardHeight, label(entry.item()), -1, () -> GameplayWardrobeScreen.this.equip(entry));
            this.entry = entry;
            this.unscrolled = y;
            var title = GameplayUi.text(label(entry.item()));
            int titleWidth = w - 13;
            titleScale = Math.clamp(titleWidth / (float) Math.max(1, font.width(title)), .78f, 1f);
            titleLines = font.split(title, (int) (titleWidth / titleScale));
            if (titleLines.size() > 2) {
                setTooltip(Tooltip.create(title));
                setTooltipDelay(Duration.ofMillis(450));
            }
        }

        @Override
        public boolean isMouseOver(double x, double y) { return inGrid(x, y) && super.isMouseOver(x, y); }

        @Override
        public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
            return inGrid(event.x(), event.y()) && super.mouseClicked(event, doubleClick);
        }

        @Override
        protected void renderContents(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
            int x = getX(), y = getY(), w = getWidth();
            boolean equipped = equipped(entry);
            float selected = equippedGlow.to(equipped ? 1 : 0, 170);
            float focus = hover.to(isMouseOver(mouseX, mouseY) || isFocused() ? 1 : 0, 150);
            int accent = GameplayUi.accent();
            int rarity = rarity(entry);
            int tint = RARITY_COLORS[rarity];
            int border = ARGB.srgbLerp(selected * .59f + focus * .30f, LINE, accent);
            surface(graphics, x, y, w, cardHeight, ARGB.srgbLerp(selected * .12f + focus * .08f, PANEL, accent), border);
            drawArt(graphics, x, y, w, tint);

            graphics.pose().pushMatrix();
            graphics.pose().translate(x + 6, y + artHeight + (titleLines.size() > 1 ? 7 : 11)).scale(titleScale);
            for (int line = 0; line < Math.min(2, titleLines.size()); line++) {
                graphics.drawString(font, titleLines.get(line), 0, line * 9, GameplayUi.WHITE, false);
            }
            graphics.pose().popMatrix();

            int footer = y + cardHeight - 20;
            graphics.fill(x + 6, footer, x + w - 6, footer + 1, LINE);
            int actionWidth = Math.min(w - 20, equipped ? 52 : 38);
            int actionX = x + w - actionWidth - 5;
            int rarityWidth = actionX - x - 15;
            graphics.fill(x + 7, footer + 9, x + 10, footer + 12, tint);
            if (rarityWidth >= 21) {
                GameplayUi.fitted(graphics, RARITIES[rarity], x + 14, footer + 7, rarityWidth, tint);
            }
            rounded(graphics, actionX, footer + 3, actionWidth, 14, ARGB.srgbLerp(.13f + focus * .10f + selected * .20f, SURFACE, accent));
            String action = equipped ? "Unequip" : "Equip";
            int actionText = Math.min(actionWidth - 4, font.width(GameplayUi.text(action)));
            GameplayUi.fitted(graphics, action, actionX + (actionWidth - actionText) / 2, footer + 6, actionText, GameplayUi.WHITE);
        }

        private void drawArt(GuiGraphics graphics, int x, int y, int w, int tint) {
            int artY = y + 4;
            int center = x + w / 2;
            rounded(graphics, x + 4, artY, w - 8, artHeight, ARGB.srgbLerp(.10f, SURFACE, tint));
            int artSize = Math.min(w - 14, artHeight - 8);
            MenuArt.rim(graphics, center - artSize / 2, artY + (artHeight - artSize) / 2, artSize, artSize, .33f);
            Item item = entry.item();
            if (item.cape() != null) {
                int capeWidth = artSize * 10 / 16;
                int capeY = artY + (artHeight - artSize) / 2;
                graphics.blit(RenderPipelines.GUI_TEXTURED, item.cape().texturePath(), center - capeWidth / 2,
                    capeY, 1, 1, capeWidth, artSize, 10, 16, 64, 32, GameplayUi.WHITE);
            } else {
                int size = Math.min(artSize, 31);
                graphics.blit(RenderPipelines.GUI_TEXTURED, MenuArt.texture("wardrobe-icons"), center - size / 2,
                    artY + (artHeight - size) / 2, previewIndex(entry) * 24, 0, size, size, 24, 24, 216, 24, CosmeticsManager.color(item));
            }
        }
    }

    private static boolean equipped(Extra entry) {
        return entry.item().id().equals(MenuPreferences.get().equipment(entry.slot()));
    }

    private void equip(Extra entry) {
        boolean equipped = equipped(entry);
        if (MenuPreferences.get().equip(entry.slot(), equipped ? "" : entry.item().id())) {
            status = label(entry.item()) + (equipped ? " unequipped" : " equipped");
            if (entry.slot().equals("Capes") || entry.slot().equals("Back Accessories")) preview.face(22);
        } else status = "Could not save equipment";
    }

    private static int rarity(Extra entry) {
        String id = entry.item().id().toLowerCase(Locale.ROOT);
        if (id.contains("eclipse") || id.contains("galaxy")) return 4;
        if (id.contains("arcanum")) return 3;
        if (id.contains("void") || id.contains("shadow")) return 2;
        return entry.item().index() > 0 ? 1 : 0;
    }

    private static int previewIndex(Extra entry) {
        return switch (entry.slot()) {
            case "Wings" -> 0;
            case "Hats" -> entry.item().id().contains("halo") ? 1 : 2;
            case "Crowns" -> 3;
            case "Back Accessories" -> entry.item().id().contains("backpack") ? 5 : 4;
            case "Particles", "Auras" -> 6;
            case "Badges" -> 7;
            default -> 8;
        };
    }
}
