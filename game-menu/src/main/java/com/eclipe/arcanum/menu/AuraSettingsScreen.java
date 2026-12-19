package com.eclipe.arcanum.menu;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.input.MouseButtonEvent;

final class AuraSettingsScreen extends GameplayScreen {
    private final ParticleCosmetic item;
    private final AuraSettings settings;
    private int x, y, w, h, page;
    private boolean dirty;

    AuraSettingsScreen(GameplayWardrobeScreen parent, ParticleCosmetic item) {
        super(parent, item.name());
        this.item = item;
        settings = MenuPreferences.get().aura(item);
    }

    @Override protected void init() {
        if (CosmeticUnlockRegistry.locked(item.equipmentId())) { onClose(); return; }
        w = Math.min(590, width - 12);
        h = Math.min(282, height - 12);
        x = (width - w) / 2;
        y = (height - h) / 2;
        int previewWidth = Math.min(178, w / 3);
        var preview = new PlayerPreview(x + 7, y + 35, previewWidth - 14, h - 48, 180);
        preview.previewParticle(item, null);
        addRenderableWidget(preview);
        button(x + 8, y + 8, 46, 17, "< Back", -1, this::onClose);
        button(x + w - 110, y + 8, 102, 17, "Reset to Default", -1, () -> {
            settings.reset();
            changed();
        });
        int left = x + previewWidth;
        int col = (w - previewWidth - 12) / 2;
        String[] tabs = { "Aura", "Details", "Visibility" };
        int tw = (2 * col + 4) / 3;
        for (int i = 0; i < 3; i++) {
            int index = i;
            button(left + tw * i, y + 34, tw - 2, 17, (i == page ? "> " : "") + tabs[i], -1, () -> {
                save();
                page = index;
                rebuildWidgets();
            });
        }
        int step = Math.clamp((h - 62) / 6, 18, 27);
        for (int i = 0; i < (page == 2 ? 10 : 12); i++) {
            int sx = left + i % 2 * (col + 4), sy = y + 57 + i / 2 * step;
            if (page == 2) {
                var key = AuraSettings.Feature.values()[i];
                button(sx, sy, col, 17, key.label + (settings.on(key) ? " ON" : " OFF"), -1, () -> {
                    settings.toggle(key);
                    changed();
                });
            } else {
                var key = AuraSettings.Value.values()[page * 12 + i];
                addRenderableWidget(new SettingsControls.Slider(sx, sy, col, key.label, settings.get(key), key.min, key.max,
                    value -> { settings.set(key, value); dirty = true; }));
            }
        }
        if (page == 2) {
            int qw = (2 * col + 4) / 4;
            for (var preset : AuraSettings.Quality.values()) {
                button(left + preset.ordinal() * qw, y + 57 + 5 * step, qw - 2, 17,
                    (settings.quality() == preset ? "> " : "") + preset, -1, () -> {
                        settings.quality = preset;
                        changed();
                    });
            }
        }
    }

    private void changed() { dirty = true; save(); rebuildWidgets(); }

    private void save() {
        if (dirty && MenuPreferences.get().save()) dirty = false;
        if (dirty) GameplayClient.notify(GameplayUi.text("Could not save aura settings"));
    }

    @Override public boolean mouseReleased(MouseButtonEvent event) {
        boolean handled = super.mouseReleased(event);
        save();
        return handled;
    }

    @Override public void removed() { save(); super.removed(); }

    @Override public void render(GuiGraphics g, int mx, int my, float delta) {
        GameplayUi.surface(g, x, y, w, h, 0xff140b20, 0xff593580);
        GameplayUi.fitted(g, item.name() + "  /  " + settings.quality(), x + 64, y + 13, w - 180, GameplayUi.WHITE);
        super.render(g, mx, my, delta);
        transition(g);
    }
}
