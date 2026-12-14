package com.eclipe.arcanum.menu;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.RenderPipelines;

final class GameplayWardrobeScreen extends GameplayScreen {
    private static final List<String> SECTIONS = List.of("Capes", "Wings", "Hats", "Accessories", "Particles", "Badges");
    private static final String[] RARITIES = {"Common", "Rare", "Epic", "Legendary", "Mythic"};
    private static final int[] RARITY_COLORS = {0xffb3b3b7, 0xff62d5e7, 0xffc084fc, 0xffffce69, 0xffff627b};
    private static final int CARD_H = 66;
    private String section = "Capes";
    private String status = "";
    private PlayerPreview preview;
    private final List<CosmeticButton> cards = new ArrayList<>();
    private final GameplayUi.Fade scroll = new GameplayUi.Fade(0);
    private int scrollTarget, gridX, gridWidth, gridTop, gridBottom, leftWidth, rows;

    GameplayWardrobeScreen(Screen parent) { super(parent, "Eclipe Cosmetics Wardrobe"); }

    @Override
    protected void init() {
        cards.clear();
        leftWidth = Math.clamp(width * 31 / 100, 87, 245);
        gridX = leftWidth + 13;
        gridWidth = width - gridX - 10;
        gridTop = 52;
        gridBottom = height - 21;
        button(8, 7, 42, 17, "< Back", -1, this::onClose);
        button(width - 126, 7, 61, 17, ClientSettings.global().chroma ? "Chroma ON" : "Chroma OFF", -1, () -> {
            ClientSettings.global().chroma = !ClientSettings.global().chroma;
            ClientSettings.save();
            rebuildWidgets();
        });
        button(width - 62, 7, 53, 17, "Clear All", -1, () -> {
            status = MenuPreferences.get().clearEquipment() ? "Equipment cleared" : "Could not save equipment";
            rebuildWidgets();
        });
        int tabWidth = (width - 16 - 5 * 3) / SECTIONS.size();
        for (int i = 0; i < SECTIONS.size(); i++) {
            String name = SECTIONS.get(i);
            int[] icons = {4, 3, 6, 2, 5, 0};
            addRenderableWidget(new GameplayUi.Button(8 + i * (tabWidth + 3), 29, tabWidth, 17, name, width > 410 ? icons[i] : -1, () -> {
                if (!section.equals(name)) {
                    section = name;
                    scrollTarget = 0;
                    if (name.equals("Capes")) preview.face(22);
                    rebuildWidgets();
                }
            }) {
                @Override
                protected void renderContents(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
                    super.renderContents(graphics, mouseX, mouseY, delta);
                    if (section.equals(name)) graphics.fill(getX() + 2, getY() + 15, getX() + getWidth() - 2, getY() + 16, GameplayUi.accent());
                }
            });
        }

        PlayerPreview replacement = new PlayerPreview(8, gridTop + 7, leftWidth - 5, Math.max(55, height - 133), 22);
        if (preview != null) replacement.copyView(preview);
        preview = addRenderableWidget(replacement);
        int w = (leftWidth - 8) / 3;
        int y = height - 53;
        button(9, y, w - 2, 15, "Front", -1, () -> preview.face(192));
        button(9 + w, y, w - 2, 15, "Back", -1, () -> preview.face(22));
        button(9 + 2 * w, y, w - 2, 15, "Spin", -1, () -> preview.spin());
        button(9, y + 18, w - 2, 15, "Zoom -", -1, () -> preview.zoom(-.1f));
        button(9 + w, y + 18, w - 2, 15, "Zoom +", -1, () -> preview.zoom(.1f));
        button(9 + 2 * w, y + 18, w - 2, 15, "Reset 1x", -1, () -> { preview.resetZoom(); preview.face(192); });

        List<WardrobeCatalog.Extra> items = items();
        int wCard = (gridWidth - 3 * 4) / 4;
        for (int i = 0; i < items.size(); i++) {
            var entry = items.get(i);
            var widget = new CosmeticButton(entry, gridX + i % 4 * (wCard + 4), gridTop + i / 4 * (CARD_H + 4), wCard);
            cards.add(addWidget(widget));
        }
        rows = (items.size() + 3) / 4;
        scrollTarget = Math.min(scrollTarget, maxScroll());
        position(scrollTarget);
    }

    private int maxScroll() { return Math.max(0, rows * (CARD_H + 4) - (gridBottom - gridTop)); }

    private List<String> slots() {
        return switch (section) {
            case "Hats" -> List.of("Hats", "Crowns");
            case "Accessories" -> List.of("Accessories", "Back Accessories");
            case "Particles" -> List.of("Particles", "Auras");
            default -> List.of(section);
        };
    }

    private List<WardrobeCatalog.Extra> items() {
        List<String> slots = slots();
        List<WardrobeCatalog.Extra> result = new ArrayList<>();
        for (var slot : WardrobeCatalog.SLOTS) {
            if (slots.contains(slot.name())) for (var item : slot.items()) result.add(new WardrobeCatalog.Extra(slot.name(), item));
        }
        for (var extra : WardrobeCatalog.EXTRA) if (slots.contains(extra.slot())) result.add(extra);
        return result;
    }

    private static String label(WardrobeCatalog.Item item) {
        return switch (item.id()) {
            case "cape-arcanum" -> "Eclipe Arcanum Cape";
            case "cape-galaxy" -> "Galaxy Nebula Cape";
            default -> item.label();
        };
    }

    private void position(int offset) {
        for (var card : cards) {
            card.setY(card.unscrolled - offset);
            card.visible = card.getY() < gridBottom && card.getY() + CARD_H > gridTop;
        }
    }

    @Override
    public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        if (y >= gridTop && y < gridBottom) {
            if (x >= gridX) scrollTarget = Math.clamp(scrollTarget - (int) (vertical * 30), 0, maxScroll());
            else preview.zoom((float) vertical * .09f);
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
        graphics.fill(0, 0, width, height, 0xa9121019);
        GameplayUi.frame(graphics, 7, gridTop, leftWidth - 1, height - gridTop - 11, GameplayUi.PANEL, GameplayUi.BORDER);
        int heading = width - 193;
        float titleScale = Math.min(1, heading / (float) font.width("ECLIPE COSMETICS WARDROBE"));
        graphics.pose().pushMatrix();
        graphics.pose().translate(54, 12).scale(titleScale);
        GameplayUi.text(graphics, "ECLIPE COSMETICS WARDROBE", 0, 0, Math.round(heading / titleScale), GameplayUi.WHITE);
        graphics.pose().popMatrix();
        super.render(graphics, mouseX, mouseY, delta);
        var equipped = slots().stream().map(WardrobeCatalog::active).filter(java.util.Objects::nonNull).findFirst();
        GameplayUi.text(graphics, equipped.map(GameplayWardrobeScreen::label).orElse("No item equipped"), 11, height - 69, leftWidth - 10, GameplayUi.MUTED);
        GameplayUi.text(graphics, preview.zoomPercent() + "% zoom", 11, height - 16, leftWidth - 10, GameplayUi.MUTED);
        position(Math.round(scroll.to(scrollTarget, 180)));
        graphics.enableScissor(gridX, gridTop, gridX + gridWidth, gridBottom);
        for (var card : cards) if (card.visible) card.render(graphics, mouseX, mouseY, delta);
        graphics.disableScissor();
        GameplayUi.text(graphics, status, gridX, height - 15, gridWidth, GameplayUi.MUTED);
        transition(graphics);
    }

    private final class CosmeticButton extends GameplayUi.Button {
        private final WardrobeCatalog.Extra entry;
        private final int unscrolled;
        private final GameplayUi.Fade equippedGlow = new GameplayUi.Fade(0);

        CosmeticButton(WardrobeCatalog.Extra entry, int x, int y, int w) {
            super(x, y, w, CARD_H, label(entry.item()), -1, () -> GameplayWardrobeScreen.this.equip(entry));
            this.entry = entry;
            this.unscrolled = y;
        }

        @Override
        public boolean isMouseOver(double x, double y) { return y >= gridTop && y < gridBottom && super.isMouseOver(x, y); }

        @Override
        protected void renderContents(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
            int x = getX(), y = getY(), w = getWidth();
            var item = entry.item();
            boolean equipped = equipped(entry);
            float selected = equippedGlow.to(equipped ? 1 : 0, 180);
            float glow = hover.to(isMouseOver(mouseX, mouseY) || isFocused() ? 1 : 0, 180);
            int rarity = rarity(entry);
            int color = RARITY_COLORS[rarity];
            GameplayUi.frame(graphics, x, y, w, CARD_H, net.minecraft.util.ARGB.srgbLerp(glow * .45f + selected * .55f, GameplayUi.CARD, GameplayUi.HOVER),
                net.minecraft.util.ARGB.srgbLerp(Math.max(glow * .68f, selected), GameplayUi.BORDER, color));
            if (item.cape() != null) {
                graphics.blit(RenderPipelines.GUI_TEXTURED, item.cape().texturePath(), x + w / 2 - 8, y + 4, 1, 1, 16, 23,
                    10, 16, 64, 32, GameplayUi.WHITE);
            } else {
                int icon = previewIndex(entry);
                graphics.blit(RenderPipelines.GUI_TEXTURED, MenuArt.texture("wardrobe-icons"), x + w / 2 - 12, y + 3,
                    icon * 24, 0, 24, 24, 24, 24, 216, 24, CosmeticsManager.color(item));
            }
            if (equipped) GameplayUi.text(graphics, "EQUIPPED", x + 3, y + 4, w - 4, 0xffe2b6ff);
            float textScale = Math.clamp((w - 7) / (float) Math.max(1, font.width(label(item))), .73f, 1f);
            var nameLines = font.split(GameplayUi.text(label(item)), (int) ((w - 7) / textScale));
            graphics.pose().pushMatrix();
            graphics.pose().translate(x + 4, y + (nameLines.size() > 1 ? 26 : 29)).scale(textScale);
            for (int line = 0; line < Math.min(2, nameLines.size()); line++) {
                graphics.drawString(font, nameLines.get(line), 0, line * 9, GameplayUi.WHITE, false);
            }
            graphics.pose().popMatrix();
            GameplayUi.fitted(graphics, RARITIES[rarity] + " · " + entry.slot(), x + 4, y + 41, w - 7, color);
            graphics.fill(x + 3, y + 51, x + w - 3, y + 63, equipped ? 0xff48335d : 0xff241a32);
            GameplayUi.centered(graphics, equipped ? "Unequip" : "Equip", x + w / 2, y + 53, GameplayUi.WHITE);
        }
    }

    private static boolean equipped(WardrobeCatalog.Extra entry) {
        return entry.item().id().equals(MenuPreferences.get().equipment(entry.slot()));
    }

    private void equip(WardrobeCatalog.Extra entry) {
        boolean equipped = equipped(entry);
        if (MenuPreferences.get().equip(entry.slot(), equipped ? "" : entry.item().id())) {
            status = label(entry.item()) + (equipped ? " unequipped" : " equipped");
            if (entry.slot().equals("Capes") || entry.slot().equals("Back Accessories")) preview.face(22);
        } else status = "Could not save equipment";
    }

    private static int rarity(WardrobeCatalog.Extra entry) {
        String id = entry.item().id().toLowerCase(java.util.Locale.ROOT);
        if (id.contains("eclipse") || id.contains("galaxy")) return 4;
        if (id.contains("arcanum")) return 3;
        if (id.contains("void") || id.contains("shadow")) return 2;
        return entry.item().index() > 0 ? 1 : 0;
    }

    private static int previewIndex(WardrobeCatalog.Extra entry) {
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
