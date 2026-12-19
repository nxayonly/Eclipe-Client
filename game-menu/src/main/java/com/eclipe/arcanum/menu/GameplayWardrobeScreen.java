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
import net.minecraft.util.Util;
import net.minecraft.util.ARGB;
import net.minecraft.util.FormattedCharSequence;

final class GameplayWardrobeScreen extends GameplayScreen {
    private static final List<String> SECTIONS = List.of("Capes", "Wings", "Hats", "Accessories", "Particles", "Badges");
    private static final int[] TAB_ICONS = {4, 3, 6, 2, 5, 0};
    private static final String[] RARITIES = {"Common", "Rare", "Epic", "Legendary", "Mythic", "EXCLUSIVE"};
    private static final int[] RARITY_COLORS = {0xffbab5c4, 0xff7edbec, 0xffc084fc, 0xffffce69, 0xffff8296, 0xffc084fc};
    private static final int COLS = 3;
    private static final int GAP = 6;
    private static final int PANEL = 0xff15121f;
    private static final int SURFACE = 0xff100e18;
    private static final int LINE = 0xff30273e;
    private static final int MUTED = 0xffb6acc6;
    private static final float BACK_VIEW = 0;
    private static final float FRONT_VIEW = 180;

    private final List<CosmeticButton> cards = new ArrayList<>();
    private GameplayUi.Fade scroll = new GameplayUi.Fade(0);
    private String section = "Capes";
    private String status = "";
    private PlayerPreview preview;
    private ParticleCosmetic selectedParticle;
    private int left, top, paneWidth, paneHeight, sectionTop, sectionBottom;
    private int previewLeft, previewWidth, collectionLeft, gridX, gridWidth, gridTop, gridBottom;
    private int artHeight, cardHeight, contentHeight, positionedOffset;
    private float scrollTarget;
    private int ownershipVersion;

    GameplayWardrobeScreen(Screen parent) { super(parent, "Eclipe Cosmetics Wardrobe"); }

    @Override public void tick() {
        super.tick();
        if (ownershipVersion != CosmeticOwnershipManager.version()) rebuildWidgets();
    }

    @Override
    protected void init() {
        CosmeticOwnershipManager.refresh();
        ownershipVersion = CosmeticOwnershipManager.version();
        if (selectedParticle != null && CosmeticUnlockRegistry.locked(selectedParticle.equipmentId()))
            selectedParticle = null;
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
        cardHeight = artHeight + (section.equals("Particles") ? 54 : 43);

        addNavigation();
        addPreview();
        addCards();
    }

    private void addNavigation() {
        int right = left + paneWidth;
        control(left + 9, top + 9, 44, 19, "< Back", -1, () -> false, this::onClose);
        addRenderableWidget(new RedeemCodeButton(right - 151, top + 9, this::redeem));
        if (!section.equals("Particles")) {
            control(right - 217, top + 9, 61, 19, ClientSettings.global().chroma ? "Chroma ON" : "Chroma OFF", -1,
                () -> ClientSettings.global().chroma, () -> {
                    ClientSettings.global().chroma = !ClientSettings.global().chroma;
                    ClientSettings.save();
                    rebuildWidgets();
                });
        }
        control(right - 60, top + 9, 51, 19, "Clear All", -1, () -> false, () -> {
            if (MenuPreferences.get().clearEquipment()) {
                selectParticle(null);
                status = "Equipment cleared";
            } else status = "Could not save equipment";
        });

        int available = paneWidth - 18 - (SECTIONS.size() - 1) * 4;
        for (int i = 0; i < SECTIONS.size(); i++) {
            String tab = SECTIONS.get(i);
            int x = left + 9 + i * 4 + i * available / SECTIONS.size();
            int w = (i + 1) * available / SECTIONS.size() - i * available / SECTIONS.size();
            control(x, top + 34, w, 17, tab, w >= 58 ? TAB_ICONS[i] : -1, () -> section.equals(tab), () -> {
                if (section.equals(tab)) return;
                section = tab;
                selectedParticle = null;
                status = "";
                scrollTarget = 0;
                preview.face(rearView(tab) ? BACK_VIEW : FRONT_VIEW);
                rebuildWidgets();
            });
        }
    }

    private void redeem() { minecraft.setScreen(new RedeemCodeScreen(this, this::showReward, this::equipReward)); }

    private ParticleCosmetic reward(List<String> ids) {
        return selectedParticle != null && ids.contains(selectedParticle.equipmentId())
            ? selectedParticle : ParticleRegistry.find(ids.getFirst());
    }

    void showReward(List<String> ids) {
        var item = reward(ids);
        section = "Particles";
        selectParticle(item);
        scrollTarget = 0;
        status = item.name() + " unlocked";
        rebuildWidgets();
        for (var card : cards) if (item.equals(card.particle)) {
            scrollTarget = Math.min(maxScroll(), card.unscrolled - gridTop);
            scroll = new GameplayUi.Fade(scrollTarget);
            position(Math.round(scrollTarget));
        }
    }

    void equipReward(List<String> ids) {
        var item = reward(ids);
        status = MenuPreferences.get().equip("Particles", item.equipmentId())
            ? item.name() + " equipped" : "Could not save equipment";
    }

    private static boolean rearView(String slot) {
        return slot.equals("Capes") || slot.equals("Wings");
    }

    private void addPreview() {
        int x = previewLeft + 7;
        int y = sectionTop + 22;
        int w = previewWidth - 14;
        boolean capes = rearView(section);
        PlayerPreview replacement = new PlayerPreview(x + 1, y + 1, w - 2, sectionBottom - y - 62, capes ? BACK_VIEW : FRONT_VIEW);
        replacement.lookAtMouse(!capes);
        if (preview != null) replacement.copyView(preview);
        preview = addRenderableWidget(replacement);
        preview.previewParticle(selectedParticle, null);

        int available = w - 6;
        int controlsY = sectionBottom - 42;
        String[] labels = {"Front", "Back", "Spin", "Zoom -", "Zoom +", "Reset"};
        Runnable[] actions = {() -> preview.face(FRONT_VIEW), () -> preview.face(BACK_VIEW), preview::spin,
            () -> preview.zoom(-.1f), () -> preview.zoom(.1f), () -> { preview.resetZoom(); preview.face(capes ? BACK_VIEW : FRONT_VIEW); }};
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
        int columns = section.equals("Particles") ? Math.clamp(gridWidth / 80, 2, 4) : COLS;
        int available = gridWidth - (columns - 1) * GAP;
        for (int i = 0; i < items.size(); i++) {
            int col = i % columns;
            int x = gridX + col * GAP + col * available / columns;
            int y = gridTop + i / columns * (cardHeight + GAP);
            int w = (col + 1) * available / columns - col * available / columns;
            cards.add(addWidget(new CosmeticButton(items.get(i), x, y, w)));
        }
        int rows = (items.size() + columns - 1) / columns;
        contentHeight = Math.max(0, rows * (cardHeight + GAP) - GAP);
        scrollTarget = Math.clamp(scrollTarget, 0, maxScroll());
        scroll = new GameplayUi.Fade(scrollTarget);
        positionedOffset = Integer.MIN_VALUE;
        position(Math.round(scrollTarget));
    }

    private List<String> slots() {
        return section.equals("Hats") ? List.of("Hats", "Crowns") : List.of(section);
    }

    private List<Extra> items() {
        List<String> slots = slots();
        List<Extra> result = new ArrayList<>();
        for (var slot : WardrobeCatalog.SLOTS) {
            if (slots.contains(slot.name())) for (var item : slot.items()) result.add(new Extra(slot.name(), item));
        }
        for (var extra : WardrobeCatalog.EXTRA) if (slots.contains(extra.slot())) result.add(extra);
        result.removeIf(entry -> CosmeticUnlockRegistry.locked(entry.item().id()));
        return result;
    }

    private void selectParticle(ParticleCosmetic cosmetic) {
        selectedParticle = cosmetic;
        preview.previewParticle(cosmetic, null);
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
        String count = cards.size() + (cards.size() == 1 ? " item" : " items");
        int countWidth = font.width(GameplayUi.text(count));
        GameplayUi.fitted(graphics, section, gridX, sectionTop + 8, gridWidth - countWidth - 6, GameplayUi.WHITE);
        if (cards.isEmpty()) {
            GameplayUi.centered(graphics, "No items owned yet", gridX + gridWidth / 2, (gridTop + gridBottom) / 2, MUTED);
        } else {
            GameplayUi.text(graphics, count, gridX + gridWidth - countWidth, sectionTop + 8, countWidth, MUTED);
        }

        super.render(graphics, mouseX, mouseY, delta);
        int offset = Math.round(scroll.to(scrollTarget, 180));
        position(offset);
        graphics.enableScissor(gridX, gridTop, gridX + gridWidth, gridBottom);
        for (var card : cards) if (card.visible) card.render(graphics, mouseX, mouseY, delta);
        graphics.disableScissor();
        drawScrollBar(graphics, offset, accent);
        GameplayUi.fitted(graphics, status,
            gridX, gridBottom + 5, gridWidth, MUTED);
        transition(graphics);
    }

    private void drawHeading(GuiGraphics graphics) {
        int room = paneWidth - (section.equals("Particles") ? 218 : 284);
        if (room < 18) return;
        float scale = room >= 165 ? 1.32f : 1;
        graphics.pose().pushMatrix();
        graphics.pose().translate(left + 62, top + (scale > 1 ? 13 : 15)).scale(scale);
        GameplayUi.fitted(graphics, room < 90 ? "Wardrobe" : "Cosmetics Wardrobe", 0, 0, (int) (room / scale), GameplayUi.WHITE);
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
        String equipped = selectedParticle == null
            ? slots().stream().map(WardrobeCatalog::active).filter(Objects::nonNull).findFirst().map(Item::label).orElse("No item equipped")
            : "Preview: " + selectedParticle.name();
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
        private final ParticleCosmetic particle;
        private final int unscrolled;
        private final float titleScale;
        private final List<FormattedCharSequence> titleLines;
        private final GameplayUi.Fade equippedGlow = new GameplayUi.Fade(0);

        CosmeticButton(Extra entry, int x, int y, int w) {
            super(x, y, w, cardHeight, entry.item().label(), -1, () -> GameplayWardrobeScreen.this.equip(entry));
            this.entry = entry;
            this.particle = ParticleRegistry.find(entry.item().id());
            this.unscrolled = y;
            var title = GameplayUi.text(entry.item().label());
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
            if (!isMouseOver(event.x(), event.y())) return false;
            if (particle != null && event.button() == 1) {
                openParticleSettings();
                return true;
            }
            if (particle != null && event.button() == 0 && event.y() < getY() + cardHeight - 20) {
                selectParticle(particle);
                if (overSettings(event.x(), event.y())) openParticleSettings();
                return true;
            }
            return super.mouseClicked(event, doubleClick);
        }

        private void openParticleSettings() {
            selectParticle(particle);
            if (CosmeticUnlockRegistry.locked(particle.equipmentId())) return;
            if (CosmeticUnlockRegistry.exclusive(particle)) minecraft.setScreen(new AuraSettingsScreen(GameplayWardrobeScreen.this, particle));
            else minecraft.setScreen(new ParticleSettingsScreen(GameplayWardrobeScreen.this, particle));
        }

        private boolean overSettings(double x, double y) {
            return x >= getX() + getWidth() - 21 && x < getX() + getWidth() - 4 && y >= getY() + 4 && y < getY() + 21;
        }

        @Override
        protected void renderContents(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
            int x = getX(), y = getY(), w = getWidth();
            boolean equipped = equipped(entry);
            float selected = equippedGlow.to(equipped ? 1 : 0, 170);
            float focus = hover.to(isMouseOver(mouseX, mouseY) || isFocused() ? 1 : 0, 150);
            int accent = GameplayUi.accent();
            int rarity = particle == null ? rarity(entry) : particle.rarity();
            int tint = RARITY_COLORS[rarity];
            boolean previewed = particle != null && particle.equals(selectedParticle);
            int border = ARGB.srgbLerp(Math.max(selected * .59f, previewed ? .66f : 0) + focus * .30f, LINE, accent);
            boolean exclusive = CosmeticUnlockRegistry.exclusive(particle);
            if (exclusive) {
                accent = 0xffa855f7;
                float pulse = .72f + .28f * (float) Math.sin(Util.getMillis() * .005);
                border = ARGB.srgbLerp(equipped ? pulse : previewed ? .64f : .14f + focus * .3f, 0xff593580, 0xffc084fc);
            }
            surface(graphics, x, y, w, cardHeight, ARGB.srgbLerp(selected * .12f + focus * .08f, exclusive ? GameplayUi.CARD : PANEL, accent), border);
            drawArt(graphics, x, y, w, tint);
            if (particle != null) {
                boolean settingsHover = isMouseOver(mouseX, mouseY) && overSettings(mouseX, mouseY);
                surface(graphics, x + w - 21, y + 4, 17, 17, ARGB.srgbLerp(settingsHover ? .25f : .06f, SURFACE, accent), LINE);
                MenuArt.icon(graphics, 6, x + w - 18, y + 7, 11, GameplayUi.WHITE);
                if (exclusive) {
                    RedeemCodeButton.icon(graphics, "redeem_gift", x + 6, y + 6, 11);
                    String badge = equipped ? "EQUIPPED" : "OWNED";
                    int badgeWidth = Math.min(w - 13, font.width(GameplayUi.text(badge)) + 5);
                    rounded(graphics, x + 5, y + artHeight - 9, badgeWidth, 12, 0xe055227d);
                    compact(graphics, badge, x + 7, y + artHeight - 7, badgeWidth - 4, GameplayUi.WHITE);
                } else if (equipped) {
                    graphics.fill(x + 8, y + 10, x + 12, y + 14, accent);
                    if (w > 77) GameplayUi.fitted(graphics, "Equipped", x + 15, y + 7, w - 38, GameplayUi.WHITE);
                }
            }

            if (exclusive) {
                compact(graphics, particle.name(), x + 6, y + artHeight + 5, w - 12, GameplayUi.WHITE);
                compact(graphics, entry.item().id().equals(CosmeticUnlockRegistry.WHITE) ? "White Edition" : "Black Edition",
                    x + 6, y + artHeight + 14, w - 12, MUTED);
            } else {
                graphics.pose().pushMatrix();
                graphics.pose().translate(x + 6, y + artHeight + (titleLines.size() > 1 ? 7 : 11)).scale(titleScale);
                for (int line = 0; line < Math.min(2, titleLines.size()); line++) {
                    graphics.drawString(font, titleLines.get(line), 0, line * 9, GameplayUi.WHITE, false);
                }
                graphics.pose().popMatrix();
            }

            int footer = y + cardHeight - 20;
            graphics.fill(x + 6, footer, x + w - 6, footer + 1, LINE);
            int actionWidth = particle == null ? Math.min(w - 20, equipped ? 52 : 38) : w - 10;
            int actionX = x + w - actionWidth - 5;
            int rarityWidth = actionX - x - 15;
            if (particle != null) {
                compact(graphics, RARITIES[rarity], x + 6, footer - 10, w - 12, tint);
            } else if (rarityWidth >= 21) {
                graphics.fill(x + 7, footer + 9, x + 10, footer + 12, tint);
                GameplayUi.fitted(graphics, RARITIES[rarity], x + 14, footer + 7, rarityWidth, tint);
            }
            rounded(graphics, actionX, footer + 3, actionWidth, 14, ARGB.srgbLerp(.13f + focus * .10f + selected * .20f, SURFACE, accent));
            String action = equipped ? "Unequip" : "Equip";
            int actionText = Math.min(actionWidth - 4, font.width(GameplayUi.text(action)));
            compact(graphics, action, actionX + (actionWidth - actionText) / 2, footer + 6, actionText, GameplayUi.WHITE);
        }

        private void compact(GuiGraphics graphics, String label, int x, int y, int width, int color) {
            float scale = Math.min(1, width / (float) font.width(GameplayUi.text(label)));
            graphics.pose().pushMatrix();
            graphics.pose().translate(x, y + 4 * (1 - scale)).scale(scale);
            graphics.drawString(font, GameplayUi.text(label), 0, 0, color, false);
            graphics.pose().popMatrix();
        }

        private void drawArt(GuiGraphics graphics, int x, int y, int w, int tint) {
            int artY = y + 4;
            int center = x + w / 2;
            int background = ARGB.srgbLerp(.10f, SURFACE, tint);
            rounded(graphics, x + 4, artY, w - 8, artHeight, background);
            if (CosmeticUnlockRegistry.exclusive(particle)) {
                AuraPreviewRenderer.thumbnail(graphics, particle, x + 5, artY + 1, w - 10, artHeight - 2, gridTop, gridBottom);
                return;
            }
            if (particle != null) {
                var settings = MenuPreferences.get().particleSettings(particle);
                graphics.enableScissor(x + 5, artY + 1, x + w - 5, artY + artHeight - 1);
                double time = MenuPreferences.get().motion() ? Util.getMillis() / 1000d : 0;
                float scale = Math.min(artHeight / 2.6f, (w - 10) / 3.3f);
                ParticlePreviewRenderer.draw(graphics, ParticleEmitter.sample(particle, settings, time, 16, null),
                    center, artY + artHeight - 2 - Math.round(scale * .32f), scale, settings.glow,
                    ParticlePreviewRenderer.Layer.ALL);
                graphics.disableScissor();
                return;
            }
            int artSize = Math.min(w - 14, artHeight - 8);
            MenuArt.rim(graphics, center - artSize / 2, artY + (artHeight - artSize) / 2, artSize, artSize, .33f);
            Item item = entry.item();
            if (ShopCatalog.wearable(item.id())) {
                ShopCatalog.icon(graphics, item, center, artY + artHeight / 2, artSize);
            } else if (item.cape() != null) {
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
        if (CosmeticUnlockRegistry.locked(entry.item().id())) return;
        boolean equipped = equipped(entry);
        if (MenuPreferences.get().equip(entry.slot(), equipped ? "" : entry.item().id())) {
            status = entry.item().label() + (equipped ? " unequipped" : " equipped");
            if (rearView(entry.slot())) preview.face(BACK_VIEW);
            if (entry.slot().equals("Particles")) selectParticle(equipped ? null : ParticleRegistry.find(entry.item().id()));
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
            case "Hats" -> entry.item().id().contains("halo") ? 1 : 2;
            case "Crowns" -> 3;
            default -> 8;
        };
    }
}
