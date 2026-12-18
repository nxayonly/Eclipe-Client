package com.eclipe.arcanum.menu;

import java.util.Arrays;
import java.util.function.BooleanSupplier;
import net.minecraft.client.gui.GuiGraphics;

final class ParticleSettingsScreen extends GameplayScreen {
    private static final int GAP = 6;
    private final ParticleCosmetic cosmetic;
    private ParticleSettings draft;
    private int left, top, panelWidth, panelHeight;
    private boolean dirty;

    ParticleSettingsScreen(GameplayWardrobeScreen parent, ParticleCosmetic cosmetic) {
        super(parent, cosmetic.name() + " particle settings");
        this.cosmetic = cosmetic;
        draft = MenuPreferences.get().particleSettings(cosmetic).copy(cosmetic);
    }

    @Override
    protected void init() {
        panelWidth = Math.min(560, width - 16);
        panelHeight = Math.min(221, height - 14);
        left = (width - panelWidth) / 2;
        top = (height - panelHeight) / 2;
        int previewWidth = panelWidth >= 378 ? Math.min(155, panelWidth / 3) : 0;
        int x = left + 9 + previewWidth;
        int y = top + 34;
        int w = (left + panelWidth - 9 - x - GAP) / 2;
        int step = Math.clamp((panelHeight - 58) / 8, 17, 20);

        button(left + 9, top + 8, 44, 17, "< Back", -1, this::onClose);
        button(left + panelWidth - 64, top + 8, 55, 17, "Reset", -1, () -> {
            draft = ParticleSettings.defaults(cosmetic);
            dirty = true;
            saveDraft();
            rebuildWidgets();
        });
        if (previewWidth > 0) {
            var preview = new PlayerPreview(left + 8, y, previewWidth - 12, panelHeight - 50, 22);
            preview.previewParticle(cosmetic, draft);
            addRenderableWidget(preview);
        }
        var modes = Arrays.stream(ParticleAnimation.values()).map(mode -> mode.label).toList();
        button(x, y, w, 17, "Pattern: " + draft.animation.label, -1, () -> minecraft.setScreen(new SettingsControls.Choice(
            this, "Animation pattern", modes, draft.animation.label, selection -> {
                draft.animation = Arrays.stream(ParticleAnimation.values()).filter(mode -> mode.label.equals(selection)).findFirst().orElseThrow();
                dirty = true;
                saveDraft();
            })));
        button(x + w + GAP, y, w, 17, "Particle color", -1, () -> minecraft.setScreen(new SettingsControls.ColorPicker(
            this, "Particle color", String.format("#%06X", draft.color < 0 ? cosmetic.color() : draft.color), value -> {
                draft.color = Integer.parseInt(value.substring(1), 16);
                draft.chroma = false;
                dirty = true;
                saveDraft();
            })));

        var sliders = ParticleSettings.Slider.values();
        for (int i = 0; i < sliders.length; i++) {
            var setting = sliders[i];
            addRenderableWidget(new SettingsControls.Slider(x + (i % 2) * (w + GAP), y + (1 + i / 2) * step,
                w, setting.label, draft.get(setting), setting.min, setting.max, amount -> {
                    draft.set(setting, (float) amount);
                    dirty = true;
                }));
        }
        addToggle(x + w + GAP, y + 5 * step, w, "Chroma", () -> draft.chroma, () -> draft.chroma = !draft.chroma);
        addToggle(x, y + 6 * step, w, "Movement trail", () -> draft.trail, () -> draft.trail = !draft.trail);
        addToggle(x + w + GAP, y + 6 * step, w, "First person", () -> draft.firstPerson, () -> draft.firstPerson = !draft.firstPerson);
        addToggle(x, y + 7 * step, w, "Third person", () -> draft.thirdPerson, () -> draft.thirdPerson = !draft.thirdPerson);
    }

    private void addToggle(int x, int y, int w, String label, BooleanSupplier enabled, Runnable toggle) {
        button(x, y, w, 17, label + (enabled.getAsBoolean() ? "  On" : "  Off"), -1, () -> {
            toggle.run();
            dirty = true;
            saveDraft();
            rebuildWidgets();
        });
    }

    @Override
    public void removed() {
        saveDraft();
        super.removed();
    }

    private void saveDraft() {
        if (dirty) {
            if (MenuPreferences.get().saveParticleSettings(cosmetic, draft)) dirty = false;
            else GameplayClient.notify(GameplayUi.text("Could not save particle settings"));
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        GameplayUi.surface(graphics, left, top, panelWidth, panelHeight, GameplayUi.PANEL, GameplayUi.BORDER);
        GameplayUi.fitted(graphics, getTitle().getString(), left + 63, top + 12, panelWidth - 133, GameplayUi.WHITE);
        super.render(graphics, mouseX, mouseY, delta);
        transition(graphics);
    }
}
