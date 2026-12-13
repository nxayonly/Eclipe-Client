package com.eclipe.arcanum.menu;

import com.eclipe.arcanum.menu.ClientSettings.KeyTile;
import com.eclipe.arcanum.menu.Modules.Feature;
import java.util.function.IntConsumer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

final class KeyLayoutScreen extends GameplayScreen {
    private KeyTile selected;
    private int left, top, paneWidth, paneHeight, canvasX, canvasY, canvasWidth, canvasHeight;
    private float scale;
    private boolean moving;
    private double grabX, grabY;

    KeyLayoutScreen(Screen parent) { super(parent, "Keystrokes Layout"); }

    @Override
    protected void init() {
        paneWidth = Math.min(width - 18, 510);
        paneHeight = Math.min(height - 18, 290);
        left = (width - paneWidth) / 2;
        top = (height - paneHeight) / 2;
        canvasX = left + 9;
        canvasY = top + 41;
        canvasWidth = paneWidth - 132;
        canvasHeight = paneHeight - 72;
        scale = Math.min(canvasWidth / 308f, canvasHeight / 218f);
        button(left + 8, top + 7, 47, 18, "< Back", -1, this::onClose);
        button(left + paneWidth - 77, top + 7, 68, 18, "Reset layout", -1, () -> {
            ClientSettings.module(Feature.KEYS).keys = ClientSettings.defaultKeys();
            selected = null;
            ClientSettings.save();
            rebuildWidgets();
        });
        int x = left + paneWidth - 114;
        button(x, canvasY, 104, 17, recording() ? "Press key or click" : "Add key or button", -1, () -> record(code -> {
            if (code == -1 || ClientSettings.module(Feature.KEYS).keys.size() >= 30) return;
            int bottom = ClientSettings.module(Feature.KEYS).keys.stream().mapToInt(key -> key.y + key.height).max().orElse(0);
            selected = new KeyTile(code, Modules.keyLabel(code), 0, Math.min(160, bottom + 3), 32, 19);
            ClientSettings.module(Feature.KEYS).keys.add(selected);
            ClientSettings.save();
        }));
        if (selected == null) return;
        button(x, canvasY + 21, 104, 17, "Change binding", -1, () -> record(code -> {
            if (code != -1) { selected.code = code; ClientSettings.save(); }
        }));
        EditBox label = addRenderableWidget(new EditBox(font, x, canvasY + 42, 104, 17, Component.literal("Key label")));
        label.setMaxLength(18);
        label.setValue(selected.label);
        label.setResponder(value -> selected.label = value);
        sizeField(x, canvasY + 67, "Width", selected.width, 12, 80, amount -> selected.width = amount);
        sizeField(x, canvasY + 88, "Height", selected.height, 10, 50, amount -> selected.height = amount);
        button(x, canvasY + 111, 104, 17, "Remove key", -1, () -> {
            ClientSettings.module(Feature.KEYS).keys.remove(selected);
            selected = null;
            ClientSettings.save();
            rebuildWidgets();
        });
    }

    private void sizeField(int x, int y, String label, int value, int minimum, int maximum, IntConsumer change) {
        addRenderableOnly((graphics, mouseX, mouseY, delta) -> GameplayUi.text(graphics, label, x, y + 4, 48, GameplayUi.MUTED));
        EditBox box = addRenderableWidget(new EditBox(font, x + 52, y, 51, 17, Component.literal(label)));
        box.setFilter(input -> input.matches("[0-9]{0,2}"));
        box.setValue(Integer.toString(value));
        box.setResponder(input -> {
            if (!input.isEmpty()) change.accept(Math.clamp(Integer.parseInt(input), minimum, maximum));
        });
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        GameplayUi.frame(graphics, left, top, paneWidth, paneHeight, GameplayUi.PANEL, GameplayUi.BORDER);
        GameplayUi.centered(graphics, "Keystrokes Layout", width / 2, top + 12, GameplayUi.WHITE);
        GameplayUi.frame(graphics, canvasX, canvasY, canvasWidth, canvasHeight, GameplayUi.BLACK, GameplayUi.BORDER);
        graphics.enableScissor(canvasX + 1, canvasY + 1, canvasX + canvasWidth, canvasY + canvasHeight);
        graphics.pose().pushMatrix();
        graphics.pose().translate(canvasX + 3, canvasY + 3).scale(scale);
        for (int x = 0; x < 308; x += 10) graphics.fill(x, 0, x + 1, 218, 0x282b2341);
        for (int y = 0; y < 218; y += 10) graphics.fill(0, y, 308, y + 1, 0x282b2341);
        for (KeyTile tile : ClientSettings.module(Feature.KEYS).keys) {
            int x = HudRenderer.tileX(tile), y = HudRenderer.tileY(tile);
            HudRenderer.drawKey(graphics, tile, x, y);
            if (tile == selected) graphics.renderOutline(x - 1, y - 1, tile.width + 2, tile.height + 2, GameplayUi.accent());
        }
        graphics.pose().popMatrix();
        graphics.disableScissor();
        super.render(graphics, mouseX, mouseY, delta);
        GameplayUi.centered(graphics, recording() ? "Press a physical key or mouse button · Esc cancels" : "Drag keys in the preview · Press keys to test them",
            width / 2, top + paneHeight - 17, GameplayUi.MUTED);
        transition(graphics);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (super.mouseClicked(event, doubleClick)) return true;
        if (event.button() != 0 || event.x() < canvasX || event.x() >= canvasX + canvasWidth || event.y() < canvasY || event.y() >= canvasY + canvasHeight) return false;
        double x = (event.x() - canvasX - 3) / scale;
        double y = (event.y() - canvasY - 3) / scale;
        selected = ClientSettings.module(Feature.KEYS).keys.reversed().stream().filter(tile -> x >= HudRenderer.tileX(tile)
            && x < HudRenderer.tileX(tile) + tile.width && y >= HudRenderer.tileY(tile) && y < HudRenderer.tileY(tile) + tile.height).findFirst().orElse(null);
        moving = selected != null;
        if (moving) {
            grabX = x - selected.x;
            grabY = y - selected.y;
        }
        rebuildWidgets();
        return true;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (!moving || selected == null) return super.mouseDragged(event, dx, dy);
        selected.x = Math.clamp((int) Math.round((event.x() - canvasX - 3) / scale - grabX), 0, 220);
        selected.y = Math.clamp((int) Math.round((event.y() - canvasY - 3) / scale - grabY), 0, 160);
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (!moving) return super.mouseReleased(event);
        moving = false;
        ClientSettings.save();
        return true;
    }

    @Override
    void leaveGameUi() { ClientSettings.save(); }
}
