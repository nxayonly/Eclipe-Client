package com.eclipe.arcanum.menu;

import java.util.function.IntConsumer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.util.Util;
import org.lwjgl.glfw.GLFW;

abstract class GameplayScreen extends Screen {
    final Screen parent;
    private IntConsumer binding;
    private long opened = Util.getMillis();
    private long closing = -1;

    GameplayScreen(Screen parent, String title) {
        super(GameplayUi.text(title));
        this.parent = parent;
    }

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    public boolean isInGameUi() { return true; }

    @Override
    public void added() {
        super.added();
        opened = Util.getMillis();
        closing = -1;
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        if (ClientSettings.global().blur) renderBlurredBackground(graphics);
        graphics.fill(0, 0, width, height, 0x770b0910);
    }

    void transition(GuiGraphics graphics) {
        long now = Util.getMillis();
        float fade = closing < 0 ? 1 - Math.clamp((now - opened) * ClientSettings.global().animation / 190f, 0, 1)
            : Math.clamp((now - closing) * ClientSettings.global().animation / 170f, 0, 1) * .62f;
        if (ClientSettings.global().animation > 0 && fade > 0) {
            graphics.nextStratum();
            graphics.fill(0, 0, width, height, MenuArt.opacity(GameplayUi.BLACK, fade * .50f));
        }
    }

    GameplayUi.Button button(int x, int y, int w, int h, String label, int icon, Runnable action) {
        return addRenderableWidget(new GameplayUi.Button(x, y, w, h, label, icon, action));
    }

    @Override
    public void onClose() {
        if (recording()) {
            binding = null;
            rebuildWidgets();
            return;
        }
        if (parent == null) closeGame();
        else {
            leaveGameUi();
            minecraft.setScreen(parent);
        }
    }

    void closeGame() {
        if (closing >= 0) return;
        leaveGameUi();
        if (ClientSettings.global().animation == 0) minecraft.setScreen(null);
        else closing = Util.getMillis();
    }

    @Override
    public void tick() {
        if (closing >= 0 && (Util.getMillis() - closing) * ClientSettings.global().animation >= 170) minecraft.setScreen(null);
    }

    void leaveGameUi() { }

    boolean recording() { return binding != null; }

    void record(IntConsumer receiver) {
        binding = receiver;
        rebuildWidgets();
    }

    private void accept(int key) {
        IntConsumer receiver = binding;
        binding = null;
        receiver.accept(key);
        rebuildWidgets();
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (closing >= 0) return true;
        if (binding == null) return super.keyPressed(event);
        if (event.key() == GLFW.GLFW_KEY_ESCAPE) onClose();
        else if (ClientSettings.validKey(event.key())) accept(event.key() == GLFW.GLFW_KEY_BACKSPACE ? -1 : event.key());
        return true;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (closing >= 0) return true;
        if (binding == null) return super.mouseClicked(event, doubleClick);
        int key = -100 - event.button();
        if (ClientSettings.validKey(key)) accept(key);
        return true;
    }
}
