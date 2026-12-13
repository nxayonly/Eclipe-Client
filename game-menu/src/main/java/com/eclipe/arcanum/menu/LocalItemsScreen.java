package com.eclipe.arcanum.menu;

import com.eclipe.arcanum.menu.Modules.Feature;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;

final class LocalItemsScreen extends GameplayScreen {
    private final Feature feature;
    private int left, top, w, h, page;
    private String input = "";
    private String status = "";

    LocalItemsScreen(Screen parent, Feature feature) { super(parent, feature.title); this.feature = feature; }

    @Override
    protected void init() {
        w = Math.min(width - 20, 365);
        h = Math.min(height - 16, 274);
        left = (width - w) / 2;
        top = (height - h) / 2;
        button(left + 8, top + 8, 45, 17, "< Back", -1, this::onClose);
        if (feature == Feature.SCREENSHOTS) {
            button(left + 8, top + 33, 91, 17, "Take screenshot", 3, () -> {
                if (!Modules.enabled(Feature.SCREENSHOTS)) Modules.toggle(Feature.SCREENSHOTS);
                minecraft.setScreen(null);
                GameplayEffects.captureScreenshot();
            });
            button(left + 104, top + 33, 82, 17, "Open folder", 3, () -> {
                try { Util.getPlatform().openPath(Files.createDirectories(screenshotDir())); }
                catch (IOException e) { status = "Could not open screenshots"; }
            });
        } else {
            EditBox box = addRenderableWidget(new EditBox(font, left + 8, top + 33, w - 106, 17, Component.literal("Name")));
            box.setHint(Component.literal(feature == Feature.FRIENDS ? "Minecraft username" : "Waypoint label"));
            box.setMaxLength(feature == Feature.FRIENDS ? 16 : 40);
            box.setValue(input);
            box.setResponder(value -> input = value);
            button(left + w - 92, top + 33, 84, 17, feature == Feature.FRIENDS ? "Add friend" : "Save position", -1, this::add);
        }
        List<Row> entries = switch (feature) {
            case WAYPOINTS -> ClientSettings.data().waypoints.stream().map(this::waypoint).toList();
            case FRIENDS -> ClientSettings.data().friends.stream().map(this::friend).toList();
            case SCREENSHOTS -> screenshots();
            default -> throw new IllegalStateException("No local list for " + feature);
        };
        int rows = Math.max(1, (h - 96) / 21);
        int pages = Math.max(1, (entries.size() + rows - 1) / rows);
        page = Math.clamp(page, 0, pages - 1);
        for (int line = 0; line < rows && page * rows + line < entries.size(); line++) {
            Row entry = entries.get(page * rows + line);
            int y = top + 58 + line * 21;
            if (entry.action == null) addRenderableOnly((graphics, mx, my, delta) -> {
                GameplayUi.frame(graphics, left + 8, y, w - 78, 18, GameplayUi.CARD, GameplayUi.BORDER);
                GameplayUi.text(graphics, entry.label, left + 13, y + 5, w - 87, GameplayUi.WHITE);
            });
            else button(left + 8, y, w - 16, 18, entry.label, 3, entry.action);
            if (entry.remove != null) button(left + w - 65, y, 57, 18, "Remove", -1, entry.remove);
        }
        if (pages > 1) {
            var back = button(left + 8, top + h - 28, 22, 17, "<", -1, () -> { page--; rebuildWidgets(); });
            var next = button(left + w - 30, top + h - 28, 22, 17, ">", -1, () -> { page++; rebuildWidgets(); });
            back.active = page > 0;
            next.active = page < pages - 1;
        }
    }

    private void add() {
        String label = input.strip();
        if (feature == Feature.FRIENDS) {
            var friends = ClientSettings.data().friends;
            if (!label.matches("[A-Za-z0-9_]{1,16}")) { status = "Enter a Minecraft username"; return; }
            if (friends.size() >= 100 || friends.stream().anyMatch(name -> name.equalsIgnoreCase(label))) { status = "Friend already listed or list is full"; return; }
            friends.add(label);
        } else {
            var player = minecraft.player;
            if (player == null || label.isEmpty() || ClientSettings.data().waypoints.size() >= 100) { status = "Enter a waypoint label"; return; }
            ClientSettings.data().waypoints.add(new ClientSettings.Waypoint(label, GameplayEffects.worldKey(minecraft),
                player.level().dimension().identifier().toString(), player.getX(), player.getY(), player.getZ()));
        }
        if (!Modules.enabled(feature)) Modules.toggle(feature);
        status = ClientSettings.save() ? "Saved" : "Could not save";
        input = "";
        rebuildWidgets();
    }

    private Row friend(String name) {
        boolean online = minecraft.getConnection() != null && minecraft.getConnection().getPlayerInfoIgnoreCase(name) != null;
        return new Row(name + (online ? " · Online" : " · Offline"), null, () -> {
            ClientSettings.data().friends.remove(name);
            saveAndRefresh();
        });
    }

    private Row waypoint(ClientSettings.Waypoint point) {
        return new Row(point.name() + " · " + (int) Math.floor(point.x()) + " / " + (int) Math.floor(point.y()) + " / "
            + (int) Math.floor(point.z()), null, () -> { ClientSettings.data().waypoints.remove(point); saveAndRefresh(); });
    }

    private void saveAndRefresh() { status = ClientSettings.save() ? "Saved" : "Could not save"; rebuildWidgets(); }

    private Path screenshotDir() { return minecraft.gameDirectory.toPath().resolve("screenshots"); }

    private List<Row> screenshots() {
        if (!Files.isDirectory(screenshotDir())) return List.of();
        try (var files = Files.list(screenshotDir())) {
            return files.filter(path -> Files.isRegularFile(path, java.nio.file.LinkOption.NOFOLLOW_LINKS))
                .filter(path -> path.getFileName().toString().endsWith(".png")).sorted(Comparator.reverseOrder())
                .map(path -> new Row(path.getFileName().toString(), () -> Util.getPlatform().openPath(path), null)).toList();
        } catch (IOException e) { status = "Could not read screenshots"; return List.of(); }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        GameplayUi.frame(graphics, left, top, w, h, GameplayUi.PANEL, GameplayUi.BORDER);
        GameplayUi.centered(graphics, feature.title, width / 2, top + 13, GameplayUi.WHITE);
        GameplayUi.centered(graphics, status, width / 2, top + h - 22, GameplayUi.MUTED);
        super.render(graphics, mouseX, mouseY, delta);
        transition(graphics);
    }

    private record Row(String label, Runnable action, Runnable remove) { }
}
