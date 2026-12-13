package com.eclipe.arcanum.menu;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;

final class ClientOptionsScreen extends GameplayScreen {
    private int left, top, paneWidth, paneHeight;
    private String profile = "Default";
    private String status = "";
    private boolean dirty;

    ClientOptionsScreen(Screen parent) { super(parent, "Eclipe Client Settings"); }

    @Override
    protected void init() {
        paneWidth = Math.min(width - 16, 460);
        paneHeight = Math.min(height - 16, 246);
        left = (width - paneWidth) / 2;
        top = (height - paneHeight) / 2;
        int x = left + 9;
        int w = (paneWidth - 25) / 2;
        int r = x + w + 7;
        var global = ClientSettings.global();

        button(x, top + 8, 49, 17, "< Back", -1, this::onClose);
        button(x, top + 36, w, 17, recording() ? "Press a key or button" : "Hub key · " + GameplayClient.hubKeyLabel(), -1,
            () -> record(code -> { if (code != -1) GameplayClient.bindHub(code); }));
        int guiScale = minecraft.options.guiScale().get();
        button(r, top + 36, w, 17, "GUI scale · " + (guiScale == 0 ? "Auto" : guiScale), -1, () -> {
            int max = minecraft.getWindow().calculateScale(0, minecraft.isEnforceUnicode());
            minecraft.options.guiScale().set((guiScale + 1) % (max + 1));
            minecraft.options.save();
            minecraft.resizeDisplay();
        });
        addRenderableWidget(new SettingsControls.Slider(x, top + 58, w, "Panel opacity", global.opacity, .45, 1, amount -> {
            global.opacity = (float) amount;
            dirty = true;
        }));
        button(r, top + 58, w, 17, "Background blur · " + (global.blur ? "On" : "Off"), -1, () -> {
            global.blur = !global.blur;
            apply();
        });
        addRenderableWidget(new SettingsControls.Slider(x, top + 80, w, "Animation speed", global.animation, 0, 2, amount -> {
            global.animation = (float) amount;
            dirty = true;
        }));
        button(r, top + 80, w, 17, "Accent · " + global.accent, -1, () -> minecraft.setScreen(
            new SettingsControls.ColorPicker(this, "Accent color", global.accent, hex -> { global.accent = hex; ClientSettings.save(); })));
        button(x, top + 102, w, 17, "Font · " + global.font, -1, () -> minecraft.setScreen(
            new SettingsControls.Choice(this, "Font", List.of("Minecraft", "Uniform"), global.font, font -> { global.font = font; ClientSettings.save(); })));
        button(r, top + 102, w, 17, "Notifications · " + (global.notifications ? "On" : "Off"), -1, () -> {
            global.notifications = !global.notifications;
            apply();
        });
        addRenderableOnly((graphics, mouseX, mouseY, delta) -> GameplayUi.text(graphics, "Configuration profiles", x, top + 130, w, GameplayUi.MUTED));
        EditBox name = addRenderableWidget(new EditBox(font, x, top + 142, w, 17, Component.literal("Profile name")));
        name.setMaxLength(40);
        name.setFilter(value -> value.matches("[a-zA-Z0-9_-]*"));
        name.setValue(profile);
        name.setResponder(value -> profile = value);
        button(r, top + 142, w, 17, "Load profile", -1, this::chooseProfile);
        button(x, top + 164, w, 17, "Save / export profile", -1, () -> operation(() -> ClientSettings.saveProfile(profile), "Profile saved"));
        button(r, top + 164, w, 17, "Open profile folder", -1, () -> operation(() -> Util.getPlatform().openPath(ClientSettings.profileDirectory()), "Drag a JSON profile here to import it"));
        button(x, top + 186, w, 17, "Reset settings", -1, () -> minecraft.setScreen(new ConfirmScreen(confirmed -> {
            if (confirmed) operation(ClientSettings::resetAll, "Client settings reset");
            minecraft.setScreen(this);
        }, Component.literal("Reset Eclipe settings?"), Component.literal("The active module, HUD, friend and waypoint settings will be reset."))));
        button(r, top + 186, w, 17, "Import JSON file", -1, () -> minecraft.setScreen(new ProfileImport(this, this::importPath)));
    }

    @Override
    public void onFilesDrop(List<Path> paths) {
        paths.stream().filter(path -> path.getFileName().toString().toLowerCase(java.util.Locale.ROOT).endsWith(".json"))
            .findFirst().ifPresent(this::importPath);
    }

    private void importPath(Path path) {
        operation(() -> ClientSettings.importFile(path), "Configuration imported");
        if (minecraft.screen == this) rebuildWidgets();
    }

    private void chooseProfile() {
        try {
            List<String> profiles = ClientSettings.profiles();
            if (profiles.isEmpty()) { status = "No saved profiles"; return; }
            minecraft.setScreen(new SettingsControls.Choice(this, "Load profile", profiles, profile, choice -> {
                profile = choice;
                operation(() -> ClientSettings.loadProfile(choice), "Profile loaded");
            }));
        } catch (IOException e) { status = e.getMessage(); }
    }

    private void operation(IoAction action, String success) {
        try {
            action.run();
            status = success;
        } catch (IOException | RuntimeException e) {
            status = "Could not use configuration";
            if (e.getMessage() != null) status += " · " + e.getMessage();
        }
    }

    private void apply() { ClientSettings.save(); rebuildWidgets(); }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        boolean consumed = super.mouseReleased(event);
        leaveGameUi();
        return consumed;
    }

    @Override
    void leaveGameUi() { if (dirty && ClientSettings.save()) dirty = false; }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        GameplayUi.frame(graphics, left, top, paneWidth, paneHeight, GameplayUi.PANEL, GameplayUi.BORDER);
        GameplayUi.centered(graphics, "ECLIPE CLIENT SETTINGS", width / 2, top + 13, GameplayUi.WHITE);
        GameplayUi.text(graphics, recording() ? "Press a keyboard key or mouse button · Esc cancels" : status,
            left + 10, Math.min(top + 215, height - 12), paneWidth - 20, GameplayUi.MUTED);
        super.render(graphics, mouseX, mouseY, delta);
        transition(graphics);
    }

    @FunctionalInterface
    private interface IoAction { void run() throws IOException; }

    private static final class ProfileImport extends GameplayScreen {
        private final java.util.function.Consumer<Path> client;
        private EditBox path;
        private String status = "";

        ProfileImport(Screen parent, java.util.function.Consumer<Path> load) {
            super(parent, "Import configuration");
            this.client = load;
        }

        @Override
        protected void init() {
            int w = Math.min(width - 20, 310), x = (width - w) / 2, y = height / 2;
            path = addRenderableWidget(new EditBox(font, x + 8, y, w - 16, 18, Component.literal("Path to JSON profile")));
            path.setMaxLength(512);
            path.setHint(Component.literal("Drop a JSON profile or enter its absolute path"));
            button(x + 8, y + 22, 63, 17, "Cancel", -1, this::onClose);
            button(x + w - 71, y + 22, 63, 17, "Import", -1, () -> {
                try {
                    Path file = Path.of(path.getValue().strip());
                    if (!file.isAbsolute()) { status = "Enter an absolute path"; return; }
                    client.accept(file);
                    onClose();
                } catch (java.nio.file.InvalidPathException ignored) { status = "Invalid path"; }
            });
        }

        @Override
        public void onFilesDrop(List<Path> paths) {
            paths.stream().findFirst().ifPresent(file -> path.setValue(file.toAbsolutePath().toString()));
        }

        @Override
        public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
            int w = Math.min(width - 20, 310);
            GameplayUi.frame(graphics, (width - w) / 2, height / 2 - 27, w, 74, GameplayUi.PANEL, GameplayUi.BORDER);
            GameplayUi.centered(graphics, status.isEmpty() ? "Import configuration" : status, width / 2, height / 2 - 17, GameplayUi.WHITE);
            super.render(graphics, mouseX, mouseY, delta);
            transition(graphics);
        }
    }
}
