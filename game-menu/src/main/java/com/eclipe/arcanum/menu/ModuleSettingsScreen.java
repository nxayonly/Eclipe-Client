package com.eclipe.arcanum.menu;

import com.eclipe.arcanum.menu.ClientSettings.Control;
import com.eclipe.arcanum.menu.Modules.Feature;
import com.google.gson.JsonPrimitive;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

final class ModuleSettingsScreen extends GameplayScreen {
    private final Feature feature;
    private int page;
    private int left, top, paneWidth, paneHeight, formWidth, rowStart, rows, previewWidth;
    private boolean dirty;

    ModuleSettingsScreen(Screen parent, Feature feature) {
        super(parent, feature.title);
        this.feature = feature;
    }

    @Override
    protected void init() {
        paneWidth = Math.min(width - 18, 483);
        paneHeight = Math.min(height - 18, 290);
        left = (width - paneWidth) / 2;
        top = (height - paneHeight) / 2;
        previewWidth = feature.hud() ? Math.max(95, paneWidth / 3) : 0;
        formWidth = paneWidth - 16 - (previewWidth == 0 ? 0 : previewWidth + 9);
        rowStart = top + 68;
        rows = Math.max(1, (paneHeight - 104) / 22);
        button(left + 8, top + 7, 43, 17, "< Back", -1, this::onClose);
        button(left + paneWidth - 83, top + 7, 75, 17, "Reset to Default", -1, () -> {
            ClientSettings.reset(feature);
            rebuildWidgets();
        });
        var state = ClientSettings.module(feature);
        button(left + 8, top + 43, 73, 17, state.enabled ? "Enabled" : "Disabled", -1, () -> {
            Modules.toggle(feature);
            rebuildWidgets();
        });
        button(left + 86, top + 43, 91, 17, recording() ? "Press a key" : "Key: " + Modules.keyLabel(state.key), -1,
            () -> record(code -> Modules.bind(feature, code)));

        List<Control> controls = ClientSettings.settings(feature);
        int pages = Math.max(1, (controls.size() + rows - 1) / rows);
        page = Math.clamp(page, 0, pages - 1);
        for (int row = 0; row < rows && page * rows + row < controls.size(); row++) {
            addControl(controls.get(page * rows + row), rowStart + row * 22);
        }

        if (previewWidth > 0) {
            int x = left + paneWidth - previewWidth - 8;
            addRenderableWidget(new SettingsControls.Slider(x, top + paneHeight - 31, previewWidth, "HUD scale", state.scale, .4, 3, amount -> {
                state.scale = (float) amount;
                dirty = true;
            }));
            if (feature == Feature.KEYS) {
                button(x, top + paneHeight - 53, previewWidth, 17, "Edit key layout", 3,
                    () -> open(new KeyLayoutScreen(this)));
            }
        }
        if (pages > 1) {
            var previous = button(left + 8, top + paneHeight - 29, 24, 17, "<", -1, () -> turn(-1));
            var next = button(left + 82, top + paneHeight - 29, 24, 17, ">", -1, () -> turn(1));
            previous.active = page > 0;
            next.active = page + 1 < pages;
        }
        if (feature == Feature.WAYPOINTS || feature == Feature.FRIENDS || feature == Feature.SCREENSHOTS) {
            button(left + 8, top + paneHeight - 31, Math.min(140, formWidth), 17, "Open " + feature.title, 3,
                () -> open(new LocalItemsScreen(this, feature)));
        }
    }

    private void addControl(Control control, int y) {
        int x = left + 8;
        JsonPrimitive value = ClientSettings.value(feature, control);
        switch (control.kind()) {
            case TOGGLE -> button(x, y, formWidth, 17, control.label() + (value.getAsBoolean() ? " · On" : " · Off"), -1, () -> {
                set(control, new JsonPrimitive(!ClientSettings.value(feature, control).getAsBoolean()));
                leaveGameUi();
                rebuildWidgets();
            });
            case RANGE -> addRenderableWidget(new SettingsControls.Slider(x, y, formWidth, control.label(), value.getAsDouble(),
                control.min(), control.max(), amount -> set(control, new JsonPrimitive(amount))));
            case CHOICE -> button(x, y, formWidth, 17, control.label() + " · " + value.getAsString(), -1,
                () -> open(new SettingsControls.Choice(this, control.label(), control.choices(), value.getAsString(), choice -> {
                    set(control, new JsonPrimitive(choice));
                    leaveGameUi();
                })));
            case COLOR -> {
                addRenderableWidget(new GameplayUi.Button(x, y, formWidth, 17, control.label() + "  " + value.getAsString(), -1,
                    () -> open(new SettingsControls.ColorPicker(this, control.label(), value.getAsString(), hex -> {
                        set(control, new JsonPrimitive(hex));
                        leaveGameUi();
                    })) ) {
                    @Override
                    protected void renderContents(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
                        super.renderContents(graphics, mouseX, mouseY, delta);
                        int right = getX() + getWidth() - 4;
                        graphics.fill(right - 8, getY() + 4, right, getY() + 13, ClientSettings.parseColor(value.getAsString()));
                    }
                });
            }
            case TEXT, NUMBER -> {
                int labelSize = Math.min(formWidth / 2, Math.max(61, font.width(control.label()) + 5));
                addRenderableOnly((graphics, mouseX, mouseY, delta) -> GameplayUi.text(graphics, control.label(), x, y + 5, labelSize - 3, GameplayUi.MUTED));
                EditBox box = addRenderableWidget(new EditBox(font, x + labelSize, y, formWidth - labelSize, 17, Component.literal(control.label())));
                box.setMaxLength(control.kind() == ClientSettings.Kind.NUMBER ? 10 : 200);
                if (control.kind() == ClientSettings.Kind.NUMBER) box.setFilter(input -> input.matches("-?[0-9]*"));
                box.setValue(value.getAsString());
                box.setResponder(text -> set(control, control.kind() == ClientSettings.Kind.NUMBER
                    ? SettingsControls.numericInput(text, control, ClientSettings.value(feature, control)) : new JsonPrimitive(text)));
            }
        }
    }

    private void open(Screen next) { leaveGameUi(); minecraft.setScreen(next); }

    private void set(Control control, JsonPrimitive value) { ClientSettings.set(feature, control, value); dirty = true; }

    private void turn(int direction) { leaveGameUi(); page += direction; rebuildWidgets(); }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        GameplayUi.frame(graphics, left, top, paneWidth, paneHeight, GameplayUi.PANEL, GameplayUi.BORDER);
        ModuleIcons.draw(graphics, feature, left + 58, top + 7, 16);
        GameplayUi.fitted(graphics, feature.title, left + 78, top + 11, paneWidth - 168, 0xffe6c8ff);
        var description = font.split(Component.literal(feature.description), paneWidth - 18);
        if (!description.isEmpty()) graphics.drawString(font, description.getFirst(), left + 8, top + 28, GameplayUi.MUTED);
        if (previewWidth > 0) {
            int x = left + paneWidth - previewWidth - 8;
            int y = top + 42;
            int h = paneHeight - (feature == Feature.KEYS ? 100 : 78);
            GameplayUi.frame(graphics, x, y, previewWidth, h, GameplayUi.BLACK, GameplayUi.BORDER);
            GameplayUi.centered(graphics, "Live preview", x + previewWidth / 2, y + 7, GameplayUi.MUTED);
            HudRenderer.Content preview = HudRenderer.content(feature);
            float scale = HudRenderer.fit(preview, ClientSettings.module(feature).scale, previewWidth - 10, h - 24);
            HudRenderer.drawContent(graphics, preview, x + (previewWidth - Math.round(preview.width() * scale)) / 2,
                y + 16 + (h - 19 - Math.round(preview.height() * scale)) / 2, scale);
        }
        super.render(graphics, mouseX, mouseY, delta);
        int pages = Math.max(1, (ClientSettings.settings(feature).size() + rows - 1) / rows);
        if (pages > 1) GameplayUi.centered(graphics, (page + 1) + " / " + pages, left + 57, top + paneHeight - 25, GameplayUi.MUTED);
        if (recording()) GameplayUi.centered(graphics, "Press a key or mouse button · Backspace clears · Esc cancels", width / 2, height - 10, GameplayUi.WHITE);
        transition(graphics);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        boolean consumed = super.mouseReleased(event);
        leaveGameUi();
        return consumed;
    }

    @Override
    void leaveGameUi() { if (dirty && ClientSettings.save()) dirty = false; }
}
