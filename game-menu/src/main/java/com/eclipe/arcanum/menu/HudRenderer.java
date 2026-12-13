package com.eclipe.arcanum.menu;

import com.eclipe.arcanum.menu.ClientSettings.KeyTile;
import com.eclipe.arcanum.menu.Modules.Feature;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;

public final class HudRenderer {
    private static final DateTimeFormatter CLOCK_FORMAT = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final EquipmentSlot[] ARMOR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
    private static final List<Feature> HUD = Modules.catalog().stream().filter(Feature::hud).toList();
    private static final Map<KeyTile, Press> PRESSES = new WeakHashMap<>();

    @FunctionalInterface
    interface Painter { void draw(GuiGraphics graphics); }

    record Content(int width, int height, Painter painter) { }

    record Placed(Feature feature, Content content, int x, int y, int width, int height, float scale) {
        boolean contains(double px, double py) { return px >= x && py >= y && px < x + width && py < y + height; }
    }

    public static void render(GuiGraphics graphics) {
        var client = Minecraft.getInstance();
        if (client.player == null || client.level == null || client.options.hideGui || client.screen instanceof HudEditorScreen) return;
        graphics.nextStratum();
        for (Placed box : layout(graphics.guiWidth(), graphics.guiHeight())) draw(graphics, box);
        GameplayEffects.renderHud(graphics);
    }

    static List<Placed> layout(int width, int height) {
        List<Placed> boxes = new ArrayList<>();
        for (Feature feature : HUD) {
            if (!Modules.enabled(feature)) continue;
            Content content = content(feature);
            var config = ClientSettings.module(feature);
            float scale = fit(content, config.scale, width, height);
            int scaledWidth = Math.round(content.width * scale);
            int scaledHeight = Math.round(content.height * scale);
            int x = Math.round(config.x * Math.max(0, width - scaledWidth));
            int y = Math.round(config.y * Math.max(0, height - scaledHeight));
            boxes.add(new Placed(feature, content, x, y, scaledWidth, scaledHeight, scale));
        }
        return boxes;
    }

    static void draw(GuiGraphics graphics, Placed box) {
        drawContent(graphics, box.content, box.x, box.y, box.scale);
    }

    static void drawContent(GuiGraphics graphics, Content content, int x, int y, float scale) {
        graphics.pose().pushMatrix();
        graphics.pose().translate(x, y).scale(scale);
        try {
            content.painter.draw(graphics);
        } finally {
            graphics.pose().popMatrix();
        }
    }

    static float fit(Content content, float max, int width, int height) {
        return Math.max(.1f, Math.min(max, Math.min(width / (float) content.width, height / (float) content.height)));
    }

    static Content content(Feature feature) {
        Minecraft client = Minecraft.getInstance();
        LocalPlayer player = client.player;
        if (feature == Feature.KEYS) return keystrokes();
        if (feature == Feature.ARMOR && player != null) return armor(player);
        if (feature == Feature.INVENTORY && player != null) return inventory(player);
        if (player == null || client.level == null) return lines(feature, List.of(feature.title));
        return lines(feature, switch (feature) {
            case FPS -> List.of(ClientSettings.text(feature, "format").replace("{fps}", Integer.toString(client.getFps())));
            case CPS -> List.of(clickText());
            case POSITION -> position(player);
            case PING -> {
                var info = client.getConnection() == null ? null : client.getConnection().getPlayerInfo(player.getUUID());
                yield List.of(info == null ? "Ping —" : info.getLatency() + " ms");
            }
            case EFFECTS -> effects(player);
            case DIRECTION -> List.of(direction(player) + "  " + Math.round(Mth.wrapDegrees(player.getYRot())) + "°");
            case SPEED -> List.of(String.format(Locale.ROOT, "%.1f b/s", GameplayClient.speed()));
            case CLOCK -> List.of(LocalTime.now().format(CLOCK_FORMAT));
            case SESSION -> List.of("Session " + duration(GameplayClient.sessionSeconds()));
            case BIOME -> List.of(biome(player));
            case ITEM_COUNT -> List.of(itemCount(player));
            case MEMORY -> {
                Runtime runtime = Runtime.getRuntime();
                long used = (runtime.totalMemory() - runtime.freeMemory()) / (1024 * 1024);
                yield List.of("RAM " + used + " / " + runtime.maxMemory() / (1024 * 1024) + " MiB");
            }
            case SERVER -> {
                var server = client.getCurrentServer();
                String name = server == null ? "Singleplayer" : server.name;
                int players = client.getConnection() == null ? 1 : client.getConnection().getListedOnlinePlayers().size();
                yield List.of(name + "  ·  " + players + (players == 1 ? " player" : " players"));
            }
            case DAY -> List.of("Day " + (Math.floorDiv(client.level.getDayTime(), 24_000L) + 1));
            case COMBO -> List.of("Combo " + GameplayClient.combo());
            default -> throw new IllegalArgumentException("Missing HUD renderer for " + feature);
        });
    }

    private static Content lines(Feature feature, List<String> values) {
        Font font = Minecraft.getInstance().font;
        float textScale = ClientSettings.number(feature, "fontSize");
        int width = Math.min(360, 8 + Math.round(values.stream().mapToInt(font::width).max().orElse(8) * textScale));
        int lineHeight = Math.round(11 * textScale);
        int height = 6 + values.size() * lineHeight;
        return new Content(width, height, graphics -> {
            backdrop(graphics, feature, width, height);
            graphics.pose().pushMatrix();
            graphics.pose().translate(4, 3).scale(textScale);
            try {
                for (int line = 0; line < values.size(); line++) {
                    String value = font.plainSubstrByWidth(values.get(line), (int) ((width - 8) / textScale));
                    graphics.drawString(font, GameplayUi.text(value), 0, Math.round(line * lineHeight / textScale), ClientSettings.color(feature, "text"));
                }
            } finally {
                graphics.pose().popMatrix();
            }
        });
    }

    private static void backdrop(GuiGraphics graphics, Feature feature, int width, int height) {
        graphics.fill(0, 0, width, height, MenuArt.opacity(ClientSettings.color(feature, "background"), ClientSettings.number(feature, "opacity")));
        if (ClientSettings.flag(feature, "border")) graphics.renderOutline(0, 0, width, height, GameplayUi.BORDER);
    }

    private static Content armor(LocalPlayer player) {
        var feature = Feature.ARMOR;
        boolean vertical = ClientSettings.text(feature, "layout").equals("Vertical");
        boolean icons = ClientSettings.flag(feature, "icons");
        String mode = ClientSettings.text(feature, "durability");
        List<ArmorPiece> pieces = new ArrayList<>();
        for (EquipmentSlot slot : ARMOR) {
            ItemStack stack = player.getItemBySlot(slot);
            if (stack.isEmpty()) continue;
            int max = stack.getMaxDamage();
            int remaining = Math.max(0, max - stack.getDamageValue());
            int percent = max == 0 ? 100 : remaining * 100 / max;
            String text = switch (mode) {
                case "Hidden" -> "";
                case "Remaining" -> Integer.toString(remaining);
                default -> percent + "%";
            };
            boolean warn = ClientSettings.flag(feature, "warning") && stack.isDamageableItem() && percent <= 15;
            pieces.add(new ArmorPiece(stack, text, warn));
        }
        if (pieces.isEmpty()) return lines(feature, List.of("No armor equipped"));
        Font font = Minecraft.getInstance().font;
        float textScale = ClientSettings.number(feature, "fontSize");
        int textHeight = Math.round(font.lineHeight * textScale);
        int textSpace = pieces.stream().mapToInt(piece -> Math.round(font.width(piece.text) * textScale)).max().orElse(0);
        int stackWidth = Math.max(16, textSpace) + 5;
        int stackHeight = (icons ? 18 : 0) + (textSpace > 0 ? textHeight + 3 : 1);
        int width = (vertical ? stackWidth : stackWidth * pieces.size()) + 6;
        int height = (vertical ? stackHeight * pieces.size() : stackHeight) + 6;
        return new Content(width, height, graphics -> {
            backdrop(graphics, feature, width, height);
            for (int i = 0; i < pieces.size(); i++) {
                ArmorPiece piece = pieces.get(i);
                int x = 3 + (vertical ? 0 : i * stackWidth);
                int y = 3 + (vertical ? i * stackHeight : 0);
                if (piece.warn) graphics.fill(x, y, x + stackWidth - 1, y + stackHeight - 1, 0x55f04464);
                if (icons) graphics.renderItem(piece.stack, x + (stackWidth - 16) / 2, y);
                if (!piece.text.isEmpty()) scaledText(graphics, font, piece.text, x + stackWidth / 2, y + (icons ? 18 : 0), textScale,
                    piece.warn ? 0xffff7488 : ClientSettings.color(feature, "text"));
            }
        });
    }

    private static Content inventory(LocalPlayer player) {
        return new Content(168, 60, graphics -> {
            backdrop(graphics, Feature.INVENTORY, 168, 60);
            for (int slot = 0; slot < 27; slot++) {
                int x = 3 + slot % 9 * 18;
                int y = 3 + slot / 9 * 18;
                graphics.renderOutline(x, y, 17, 17, 0x665f4a70);
                ItemStack stack = player.getInventory().getItem(slot + 9);
                if (!stack.isEmpty()) {
                    graphics.renderItem(stack, x, y);
                    graphics.renderItemDecorations(Minecraft.getInstance().font, stack, x, y);
                }
            }
        });
    }

    static int tileX(KeyTile tile) {
        return Math.max(0, tile.x + tile.x / 22 * (ClientSettings.integer(Feature.KEYS, "spacing") - 2));
    }

    static int tileY(KeyTile tile) {
        return Math.max(0, tile.y + tile.y / 20 * (ClientSettings.integer(Feature.KEYS, "spacing") - 2));
    }

    static Content keystrokes() {
        var feature = Feature.KEYS;
        boolean showMouse = ClientSettings.flag(feature, "mouse");
        boolean movement = ClientSettings.flag(feature, "movement");
        List<KeyTile> tiles = ClientSettings.module(feature).keys;
        int width = 16;
        int height = 10;
        for (KeyTile tile : tiles) {
            if (!showMouse && tile.code <= -100) continue;
            width = Math.max(width, tileX(tile) + tile.width);
            height = Math.max(height, tileY(tile) + tile.height);
        }
        int tileWidth = width;
        int tileHeight = height;
        return new Content(width, height + (movement ? 19 : 0), graphics -> {
            for (KeyTile tile : tiles) {
                if (showMouse || tile.code > -100) drawKey(graphics, tile, tileX(tile), tileY(tile));
            }
            if (movement) {
                graphics.fill(0, tileHeight + 2, tileWidth, tileHeight + 19, 0xc0181224);
                int center = tileWidth / 2 + Math.round((float) GameplayClient.mouseDx() / 2);
                int y = tileHeight + 10 + Math.round((float) GameplayClient.mouseDy() / 4);
                center = Math.clamp(center, 1, tileWidth - 2);
                y = Math.clamp(y, tileHeight + 3, tileHeight + 17);
                graphics.fill(center - 1, y - 1, center + 2, y + 2, GameplayUi.accent());
            }
        });
    }

    static void drawKey(GuiGraphics graphics, KeyTile tile, int x, int y) {
        var feature = Feature.KEYS;
        float pressed = GameplayClient.down(tile.code) ? 1 : 0;
        if (ClientSettings.flag(feature, "smooth")) {
            Press animation = PRESSES.computeIfAbsent(tile, ignored -> new Press());
            pressed = animation.fade.to(pressed, 160);
        }
        int fill = ARGB.srgbLerp(pressed, ClientSettings.color(feature, "released"), ClientSettings.flag(feature, "chroma")
            ? GameplayUi.chroma(0) : ClientSettings.color(feature, "pressed"));
        graphics.fill(x, y, x + tile.width, y + tile.height, MenuArt.opacity(fill, ClientSettings.number(feature, "opacity")));
        if (ClientSettings.flag(feature, "border")) {
            for (int i = 0; i < ClientSettings.integer(feature, "thickness"); i++) {
                graphics.renderOutline(x + i, y + i, tile.width - 2 * i, tile.height - 2 * i, ClientSettings.color(feature, "line"));
            }
        }
        Font font = Minecraft.getInstance().font;
        float size = ClientSettings.number(feature, "fontSize");
        String label = font.plainSubstrByWidth(tile.label, Math.max(1, Math.round((tile.width - 3) / size)));
        boolean cps = (tile.code == -100 || tile.code == -101) && ClientSettings.flag(feature, "cps") && tile.height >= 18;
        int color = ClientSettings.color(feature, "text");
        int labelY = cps ? y + 2 : y + Math.round((tile.height - font.lineHeight * size) / 2);
        scaledText(graphics, font, label, x + tile.width / 2, labelY, size, color);
        if (cps) scaledText(graphics, font, GameplayClient.cps(-100 - tile.code) + " CPS", x + tile.width / 2,
            y + tile.height - 9, Math.min(size, .8f), color);
    }

    private static void scaledText(GuiGraphics graphics, Font font, String text, int center, int y, float scale, int color) {
        graphics.pose().pushMatrix();
        graphics.pose().translate(center, y).scale(scale);
        graphics.drawCenteredString(font, GameplayUi.text(text), 0, 0, color);
        graphics.pose().popMatrix();
    }

    private static String clickText() {
        int left = ClientSettings.flag(Feature.CPS, "left") ? GameplayClient.cps(0) : 0;
        int right = ClientSettings.flag(Feature.CPS, "right") ? GameplayClient.cps(1) : 0;
        if (ClientSettings.flag(Feature.CPS, "combined")) return (left + right) + " CPS";
        String format = ClientSettings.text(Feature.CPS, "format");
        if (!ClientSettings.flag(Feature.CPS, "left") && format.equals("{left} | {right} CPS")) format = "{right} CPS";
        if (!ClientSettings.flag(Feature.CPS, "right") && format.equals("{left} | {right} CPS")) format = "{left} CPS";
        return format.replace("{left}", Integer.toString(left)).replace("{right}", Integer.toString(right)).replace("{total}", Integer.toString(left + right));
    }

    private static List<String> position(LocalPlayer player) {
        var feature = Feature.POSITION;
        List<String> lines = new ArrayList<>();
        if (ClientSettings.flag(feature, "coordinates")) {
            if (ClientSettings.text(feature, "format").equals("Decimals")) {
                lines.add(String.format(Locale.ROOT, "XYZ %.1f / %.1f / %.1f", player.getX(), player.getY(), player.getZ()));
            } else {
                lines.add("XYZ " + player.blockPosition().getX() + " / " + player.blockPosition().getY() + " / " + player.blockPosition().getZ());
            }
        }
        if (ClientSettings.flag(feature, "biome")) lines.add(biome(player));
        var dimension = player.level().dimension();
        if (ClientSettings.flag(feature, "dimension")) lines.add(title(dimension.identifier().getPath()));
        if (ClientSettings.flag(feature, "facing")) lines.add(direction(player));
        if (ClientSettings.flag(feature, "nether")) {
            if (dimension.equals(net.minecraft.world.level.Level.NETHER)) {
                lines.add("Overworld " + Mth.floor(player.getX() * 8) + " / " + Mth.floor(player.getZ() * 8));
            } else if (dimension.equals(net.minecraft.world.level.Level.OVERWORLD)) {
                lines.add("Nether " + Mth.floor(player.getX() / 8) + " / " + Mth.floor(player.getZ() / 8));
            }
        }
        return lines.isEmpty() ? List.of("Position") : lines;
    }

    private static List<String> effects(LocalPlayer player) {
        if (player.getActiveEffects().isEmpty()) return List.of("No active effects");
        return player.getActiveEffects().stream().sorted(java.util.Comparator.comparing(MobEffectInstance::getDuration).reversed())
            .limit(12).map(effect -> effect.getEffect().value().getDisplayName().getString() + " " + (effect.getAmplifier() + 1) + "  "
                + (effect.isInfiniteDuration() ? "∞" : duration(effect.getDuration() / 20))).toList();
    }

    static String biome(LocalPlayer player) {
        return player.level().getBiome(player.blockPosition()).unwrapKey().map(key -> {
            var id = key.identifier();
            String name = "biome." + id.getNamespace() + "." + id.getPath();
            return I18n.exists(name) ? I18n.get(name) : title(id.getPath());
        }).orElse("Unknown biome");
    }

    private static String direction(LocalPlayer player) { return title(player.getDirection().getName()); }

    static String title(String id) {
        if (id.isEmpty()) return id;
        return Character.toUpperCase(id.charAt(0)) + id.substring(1).replace('_', ' ');
    }

    private static String itemCount(LocalPlayer player) {
        ItemStack selected = player.getMainHandItem();
        if (selected.isEmpty()) selected = player.getOffhandItem();
        if (selected.isEmpty()) return "No item held";
        int total = 0;
        for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
            ItemStack stack = player.getInventory().getItem(slot);
            if (ItemStack.isSameItem(stack, selected)) total += stack.getCount();
        }
        return selected.getHoverName().getString() + " ×" + total;
    }

    private static String duration(long seconds) {
        if (seconds >= 3600) return String.format(Locale.ROOT, "%d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60);
        return String.format(Locale.ROOT, "%02d:%02d", seconds / 60, seconds % 60);
    }

    private record ArmorPiece(ItemStack stack, String text, boolean warn) { }

    private static final class Press {
        final GameplayUi.Fade fade = new GameplayUi.Fade(0);
    }

    private HudRenderer() { }
}
