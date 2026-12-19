package com.eclipe.arcanum.menu;

import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Util;

final class MenuScreens {
    static void openMods(Screen parent) {
        Minecraft client = Minecraft.getInstance();
        if (FabricLoader.getInstance().isModLoaded("modmenu")) {
            try {
                Class<? extends Screen> type = Class.forName("com.terraformersmc.modmenu.gui.ModsScreen").asSubclass(Screen.class);
                client.setScreen(type.getConstructor(Screen.class).newInstance(parent));
                return;
            } catch (ReflectiveOperationException | LinkageError e) {
                LogUtils.getLogger().debug("Could not open the installed Mod Menu screen", e);
            }
        }
        client.setScreen(new Mods(parent));
    }

    private abstract static class Panel extends Screen {
        final Screen parent;
        final MenuPreferences preferences = MenuPreferences.get();
        String status = "";
        int left;
        int panelWidth;
        long openedAt;

        Panel(Screen parent, String title) {
            super(Component.literal(title));
            this.parent = parent;
        }

        @Override
        protected void init() {
            panelWidth = Math.min(width - 26, 356);
            left = (width - panelWidth) / 2;
            openedAt = Util.getMillis();
        }

        @Override
        public void onClose() {
            minecraft.setScreen(parent);
        }

        MenuButton button(int x, int y, int w, String label, int icon, Runnable action) {
            return addRenderableWidget(new MenuButton(x, y, w, 19, Component.literal(label), icon, input -> action.run()));
        }

        void back() {
            button(left, height - 32, Math.min(100, panelWidth), "Back", -1, this::onClose);
        }

        @Override
        public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
            MenuArt.background(graphics, width, height, preferences.options.originalBackdrop);
        }

        @Override
        public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
            graphics.fill(left - 7, 10, left + panelWidth + 7, height - 8, 0xe6090510);
            graphics.renderOutline(left - 7, 10, panelWidth + 14, height - 18, 0xff553080);
            graphics.drawCenteredString(font, getTitle(), width / 2, 20, MenuArt.WHITE);
            super.render(graphics, mouseX, mouseY, delta);
            if (!status.isEmpty()) graphics.drawCenteredString(font, status, width / 2, height - 48, MenuArt.MUTED);
            if (preferences.motion()) {
                float fade = Math.max(0f, 1f - (Util.getMillis() - openedAt) / 170f);
                if (fade > 0) {
                    graphics.nextStratum();
                    graphics.fill(0, 0, width, height, MenuArt.opacity(MenuArt.BLACK, fade * fade * .56f));
                }
            }
        }
    }

    static final class Settings extends Panel {
        private final Consumer<Screen> language;
        private final Consumer<Screen> accessibility;

        Settings(Screen parent, Consumer<Screen> language, Consumer<Screen> accessibility) {
            super(parent, "Eclipe Settings");
            this.language = language;
            this.accessibility = accessibility;
        }

        @Override
        protected void init() {
            super.init();
            var options = preferences.options;
            button(left, 38, panelWidth, "Menu animations: " + onOff(preferences.motion()), 5, () -> {
                Boolean previous = options.motion;
                options.motion = !preferences.motion();
                save(() -> options.motion = previous);
            });
            button(left, 62, panelWidth, "Purple particles: " + onOff(options.particles), 5, () -> {
                options.particles = !options.particles;
                save(() -> options.particles = !options.particles);
            });
            button(left, 86, panelWidth, "Avatar mouse tracking: " + onOff(options.mouseLook), 1, () -> {
                options.mouseLook = !options.mouseLook;
                save(() -> options.mouseLook = !options.mouseLook);
            });
            button(left, 110, panelWidth, "Eclipse artwork: " + (options.originalBackdrop ? "Original" : "Arcanum"), 2, () -> {
                options.originalBackdrop = !options.originalBackdrop;
                save(() -> options.originalBackdrop = !options.originalBackdrop);
            });
            int half = (panelWidth - 5) / 2;
            button(left, 137, half, "Language", 6, () -> language.accept(this));
            button(left + half + 5, 137, panelWidth - half - 5, "Accessibility", 6, () -> accessibility.accept(this));
            back();
            button(left + panelWidth - 105, height - 32, 105, "FPS Boost", 5, () -> minecraft.setScreen(new PerformanceScreen(this)));
        }

        private void save(Runnable undo) {
            if (preferences.save()) {
                status = "";
                rebuildWidgets();
            } else {
                undo.run();
                status = "Settings could not be saved.";
            }
        }

        private static String onOff(boolean enabled) { return enabled ? "On" : "Off"; }
    }

    static final class Wardrobe extends Panel {
        private int index;
        private PlayerPreview preview;

        Wardrobe(Screen parent) {
            super(parent, "Arcanum Wardrobe");
        }

        @Override
        protected void init() {
            super.init();
            WardrobeCatalog.Slot slot = WardrobeCatalog.SLOTS.get(index);
            int previewWidth = Math.max(60, panelWidth * 35 / 100);
            int x = left + previewWidth + 6;
            int available = panelWidth - previewWidth - 6;
            boolean back = slot.name().equals("Capes") || slot.name().equals("Back Accessories");
            float yaw = preview == null ? (back ? 22 : 192) : preview.targetYaw();
            preview = addRenderableWidget(new PlayerPreview(left, 43, previewWidth, height - 95, yaw));
            button(x, 36, 22, "<", -1, () -> changeCategory(-1));
            button(x + available - 22, 36, 22, ">", -1, () -> changeCategory(1));
            int row = 60;
            for (WardrobeCatalog.Item item : slot.items()) {
                if (CosmeticUnlockRegistry.locked(item.id())) continue;
                boolean selected = item.id().equals(preferences.equipment(slot.name()));
                button(x, row, available, (selected ? "✓ " : "  ") + item.label(), -1, () -> {
                    status = preferences.equip(slot.name(), selected ? "" : item.id()) ? "" : "Equipment could not be saved.";
                    rebuildWidgets();
                });
                row += 21;
            }
            back();
            button(left + panelWidth - 105, height - 32, 105, "Use launcher setup", -1, () -> {
                status = preferences.resetEquipment() ? "" : "Equipment could not be saved.";
                rebuildWidgets();
            });
        }

        private void changeCategory(int direction) {
            index = Math.floorMod(index + direction, WardrobeCatalog.SLOTS.size());
            preview = null;
            rebuildWidgets();
        }

        @Override
        public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
            super.render(graphics, mouseX, mouseY, delta);
            int previewWidth = Math.max(60, panelWidth * 35 / 100);
            graphics.drawCenteredString(font, WardrobeCatalog.SLOTS.get(index).name(),
                left + (panelWidth + previewWidth + 6) / 2, 42, MenuArt.MUTED);
        }
    }

    private static final class Mods extends Panel {
        private final List<ModContainer> installed = FabricLoader.getInstance().getAllMods().stream()
            .filter(mod -> !List.of("java", "minecraft", "fabricloader").contains(mod.getMetadata().getId()))
            .sorted(Comparator.comparing(mod -> mod.getMetadata().getName(), String.CASE_INSENSITIVE_ORDER)).toList();
        private final List<MenuButton> rows = new ArrayList<>();
        private EditBox search;
        private List<ModContainer> matches = installed;
        private MenuButton previous;
        private MenuButton next;
        private int page;
        private String query = "";

        Mods(Screen parent) { super(parent, "Loaded Mods"); }

        @Override
        protected void init() {
            super.init();
            rows.clear();
            search = addRenderableWidget(new EditBox(font, left, 35, panelWidth, 19, Component.literal("Search loaded mods")));
            search.setHint(Component.literal("Search loaded mods"));
            search.setValue(query);
            search.setResponder(this::filter);
            for (int i = 0, count = Math.max(1, (height - 121) / 23); i < count; i++) {
                int index = i;
                rows.add(button(left, 59 + i * 23, panelWidth, "", 3, () ->
                    minecraft.setScreen(new ModDetails(this, matches.get(page * rows.size() + index)))));
            }
            back();
            int right = left + panelWidth;
            button(right - 93, height - 32, 93, "Mods folder", -1, () ->
                Util.getPlatform().openPath(FabricLoader.getInstance().getGameDir().resolve("mods")));
            previous = button(left, height - 57, 28, "<", -1, () -> { page--; updateRows(); });
            next = button(right - 28, height - 57, 28, ">", -1, () -> { page++; updateRows(); });
            updateRows();
        }

        private void filter(String value) {
            query = value;
            String needle = value.strip().toLowerCase(Locale.ROOT);
            matches = installed.stream().filter(mod -> (mod.getMetadata().getName() + " " + mod.getMetadata().getId())
                .toLowerCase(Locale.ROOT).contains(needle)).toList();
            page = 0;
            updateRows();
        }

        private void updateRows() {
            page = Math.min(page, Math.max(0, (matches.size() - 1) / rows.size()));
            for (int i = 0; i < rows.size(); i++) {
                int index = page * rows.size() + i;
                MenuButton row = rows.get(i);
                row.visible = index < matches.size();
                if (row.visible) {
                    var metadata = matches.get(index).getMetadata();
                    row.setMessage(Component.literal(metadata.getName() + "  ·  " + metadata.getVersion().getFriendlyString()));
                }
            }
            previous.active = page > 0;
            next.active = (page + 1) * rows.size() < matches.size();
        }

        @Override
        public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
            super.render(graphics, mouseX, mouseY, delta);
            graphics.drawCenteredString(font, matches.size() + " mods", width / 2, height - 52, MenuArt.MUTED);
        }
    }

    private static final class ModDetails extends Panel {
        private final ModContainer mod;

        ModDetails(Screen parent, ModContainer mod) {
            super(parent, mod.getMetadata().getName());
            this.mod = mod;
        }

        @Override
        protected void init() {
            super.init();
            back();
        }

        @Override
        public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
            super.render(graphics, mouseX, mouseY, delta);
            var metadata = mod.getMetadata();
            graphics.drawString(font, metadata.getId() + "  ·  " + metadata.getVersion().getFriendlyString(), left, 41, MenuArt.MUTED);
            int y = 58;
            for (FormattedCharSequence line : font.split(Component.literal(metadata.getDescription()), panelWidth)) {
                if (y >= height - 43) break;
                graphics.drawString(font, line, left, y, MenuArt.WHITE);
                y += 11;
            }
        }
    }
}
