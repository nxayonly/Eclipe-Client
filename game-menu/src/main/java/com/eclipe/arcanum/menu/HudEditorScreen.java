package com.eclipe.arcanum.menu;

import com.eclipe.arcanum.menu.Modules.Feature;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;

final class HudEditorScreen extends GameplayScreen {
    private Feature selected;
    private boolean moving;
    private double grabX, grabY;
    private int guideX = -1, guideY = -1;

    HudEditorScreen(Screen parent) { super(parent, "HUD Editor"); }

    @Override
    protected void init() {
        int x = width / 2 - 105;
        int y = 8;
        button(x, y, 47, 18, ClientSettings.global().snap ? "Snap ON" : "Snap OFF", -1, () -> {
            ClientSettings.global().snap = !ClientSettings.global().snap;
            ClientSettings.save();
            rebuildWidgets();
        });
        button(x + 50, y, 34, 18, "Scale +", -1, () -> resize(.1f));
        button(x + 87, y, 34, 18, "Scale -", -1, () -> resize(-.1f));
        button(x + 124, y, 32, 18, "Reset", -1, ClientSettings::resetHud);
        button(x + 159, y, 57, 18, "Save & Exit", -1, this::closeGame);
        button(8, height - 27, 48, 17, "< Back", -1, this::onClose);
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        super.renderBackground(graphics, mouseX, mouseY, delta);
        for (int x = 0; x < width; x += 8) graphics.fill(x, 0, x + 1, height, 0x1ab684e4);
        for (int y = 0; y < height; y += 8) graphics.fill(0, y, width, y + 1, 0x1ab684e4);
        graphics.fill(width / 2, 0, width / 2 + 1, height, 0x60c084fc);
        graphics.fill(0, height / 2, width, height / 2 + 1, 0x60c084fc);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        List<HudRenderer.Placed> boxes = HudRenderer.layout(width, height);
        for (var box : boxes) {
            HudRenderer.draw(graphics, box);
            if (box.feature() == selected) {
                graphics.renderOutline(box.x() - 1, box.y() - 1, box.width() + 2, box.height() + 2, GameplayUi.accent());
                GameplayUi.text(graphics, selected.title + "  " + Math.round(box.scale() * 100) + "%",
                    box.x(), Math.max(0, box.y() - 11), Math.max(60, width - box.x()), 0xffddadff);
            } else if (box.contains(mouseX, mouseY)) {
                graphics.renderOutline(box.x() - 1, box.y() - 1, box.width() + 2, box.height() + 2, 0xff665475);
            }
        }
        if (guideX >= 0) graphics.fill(guideX, 0, guideX + 1, height, 0xaac084fc);
        if (guideY >= 0) graphics.fill(0, guideY, width, guideY + 1, 0xaac084fc);
        if (boxes.isEmpty()) GameplayUi.centered(graphics, "Enable HUD modules in Modules to edit their positions", width / 2, height / 2 + 12, GameplayUi.MUTED);
        graphics.nextStratum();
        super.render(graphics, mouseX, mouseY, delta);
        String hint = "Left-Click to Drag | Scroll to Scale | Right-Click to Hide | ESC to Save";
        if (font.width(hint) > width - 8) hint = "Drag · Scroll to scale · Right-click to hide · Esc saves";
        GameplayUi.centered(graphics, hint, width / 2, height - 11, GameplayUi.WHITE);
        transition(graphics);
    }

    private HudRenderer.Placed at(double x, double y) {
        return HudRenderer.layout(width, height).reversed().stream().filter(box -> box.contains(x, y)).findFirst().orElse(null);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (super.mouseClicked(event, doubleClick)) return true;
        var box = at(event.x(), event.y());
        if (box == null) {
            selected = null;
            return false;
        }
        selected = box.feature();
        if (event.button() == 1) {
            ClientSettings.module(selected).enabled = false;
            selected = null;
            ClientSettings.save();
            return true;
        }
        if (event.button() != 0) return false;
        grabX = event.x() - box.x();
        grabY = event.y() - box.y();
        moving = true;
        return true;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (event.button() != 0 || !moving || selected == null) return super.mouseDragged(event, dx, dy);
        var boxes = HudRenderer.layout(width, height);
        var box = boxes.stream().filter(candidate -> candidate.feature() == selected).findFirst().orElse(null);
        if (box == null) return false;
        int maxX = Math.max(0, width - box.width());
        int maxY = Math.max(0, height - box.height());
        int x = Math.clamp((int) Math.round(event.x() - grabX), 0, maxX);
        int y = Math.clamp((int) Math.round(event.y() - grabY), 0, maxY);
        if (ClientSettings.global().snap) {
            guideX = nearest(x, box.width(), width, boxes, true);
            guideY = nearest(y, box.height(), height, boxes, false);
            x = guideX >= 0 ? guideX : Math.clamp(Math.round(x / 8f) * 8, 0, maxX);
            y = guideY >= 0 ? guideY : Math.clamp(Math.round(y / 8f) * 8, 0, maxY);
        }
        var settings = ClientSettings.module(selected);
        settings.x = maxX == 0 ? 0 : x / (float) maxX;
        settings.y = maxY == 0 ? 0 : y / (float) maxY;
        return true;
    }

    private int nearest(int target, int objectSize, int canvasSize, List<HudRenderer.Placed> boxes, boolean horizontal) {
        int best = -1;
        int distance = 5;
        for (int anchor : new int[] {0, (canvasSize - objectSize) / 2, canvasSize - objectSize}) {
            int delta = Math.abs(target - anchor);
            if (delta < distance) { best = anchor; distance = delta; }
        }
        for (var other : boxes) {
            if (other.feature() == selected) continue;
            int start = horizontal ? other.x() : other.y();
            int end = start + (horizontal ? other.width() : other.height());
            for (int anchor : new int[] {start, end, start - objectSize, end - objectSize}) {
                int delta = Math.abs(target - anchor);
                if (anchor >= 0 && anchor <= canvasSize - objectSize && delta < distance) { best = anchor; distance = delta; }
            }
        }
        return best;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (moving && event.button() == 0) {
            moving = false;
            guideX = guideY = -1;
            ClientSettings.save();
            return true;
        }
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        var hovered = at(x, y);
        if (hovered != null) selected = hovered.feature();
        if (selected == null || vertical == 0) return false;
        resize(vertical > 0 ? .1f : -.1f);
        return true;
    }

    private void resize(float delta) {
        if (selected != null) {
            var settings = ClientSettings.module(selected);
            settings.scale = Math.clamp(settings.scale + delta, .4f, 3f);
            ClientSettings.save();
        }
    }

    @Override
    void leaveGameUi() { ClientSettings.save(); }
}
