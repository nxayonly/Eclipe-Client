package com.eclipe.arcanum.menu;

import com.mojang.logging.LogUtils;
import java.io.IOException;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Options;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import org.lwjgl.glfw.GLFW;

final class PerformanceScreen extends GameplayScreen {
    private static final int HEIGHT = 212;
    private static final int UNLIMITED = Options.UNLIMITED_FRAMERATE_CUTOFF;
    private static WindowSize previousWindow;
    private int left, top, paneWidth;
    private String status = "";

    private record WindowSize(int width, int height, boolean maximized) { }

    PerformanceScreen(Screen parent) { super(parent, "FPS Boost"); }

    @Override
    protected void init() {
        paneWidth = Math.min(width - 16, 350);
        left = (width - paneWidth) / 2;
        top = (height - HEIGHT) / 2;
        button(left + 8, top + 7, 49, 17, "< Back", -1, this::onClose);
        button(left + 8, top + 45, paneWidth - 16, 18, "Apply Balanced", 5, () -> apply(PerformancePresets.BALANCED));
        button(left + 8, top + 77, paneWidth - 16, 18, "Apply Max FPS", 5, () -> apply(PerformancePresets.MAX_FPS));
        button(left + 8, top + 109, paneWidth - 16, 18, "Apply Low-spec", 5, () -> apply(PerformancePresets.LOW_SPEC));
        int half = (paneWidth - 21) / 2;
        button(left + 8, top + 151, half, 17, "Frame cap · " + frameCap(), -1, this::cycleFrameCap);
        var window = minecraft.getWindow();
        button(left + 13 + half, top + 151, paneWidth - 21 - half, 17,
            previousWindow != null ? "Restore window size" : "Fit window to 540p", -1, this::toggleWindowSize).active =
            !window.isFullscreen() && (previousWindow != null || window.getScreenWidth() > 960 || window.getScreenHeight() > 540);
        button(left + 8, top + 174, paneWidth - 16, 17, "Restore previous video settings", -1,
            () -> apply(null)).active = PerformancePresets.canRestore();
    }

    private String frameCap() {
        int cap = minecraft.options.framerateLimit().get();
        return cap == UNLIMITED ? "Unlimited" : Integer.toString(cap);
    }

    private void cycleFrameCap() {
        int limit = switch (minecraft.options.framerateLimit().get()) {
            case 60 -> 120;
            case 120 -> UNLIMITED;
            default -> 60;
        };
        try {
            PerformancePresets.setFrameLimit(minecraft.options, limit);
            status = limit == UNLIMITED ? "Gameplay frame cap removed" : "Gameplay capped at " + limit + " FPS";
        } catch (IOException e) {
            status = "Could not update the frame cap";
            LogUtils.getLogger().warn(status, e);
        }
        rebuildWidgets();
    }

    private void toggleWindowSize() {
        var window = minecraft.getWindow();
        long handle = window.handle();
        if (previousWindow == null) {
            int width = window.getScreenWidth(), height = window.getScreenHeight();
            double scale = Math.min(960.0 / width, 540.0 / height);
            if (scale >= 1) return;
            boolean maximized = GLFW.glfwGetWindowAttrib(handle, GLFW.GLFW_MAXIMIZED) == GLFW.GLFW_TRUE;
            if (maximized) GLFW.glfwRestoreWindow(handle);
            previousWindow = new WindowSize(window.getScreenWidth(), window.getScreenHeight(), maximized);
            GLFW.glfwSetWindowSize(handle, Math.max(320, (int) Math.round(width * scale)), Math.max(240, (int) Math.round(height * scale)));
            status = "Reduced the game window for this session";
        } else {
            WindowSize size = previousWindow;
            previousWindow = null;
            GLFW.glfwSetWindowSize(handle, size.width, size.height);
            if (size.maximized) GLFW.glfwMaximizeWindow(handle);
            status = "Previous window size restored";
        }
        rebuildWidgets();
    }

    private void apply(PerformancePresets preset) {
        try {
            if (preset == null) {
                PerformancePresets.restore(minecraft.options);
                status = "Previous video settings restored";
            } else {
                preset.apply(minecraft.options);
                status = preset.label + " applied";
            }
        } catch (IOException e) {
            status = "Could not update video settings";
            LogUtils.getLogger().warn(status, e);
        }
        rebuildWidgets();
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        if (minecraft.level == null) {
            MenuArt.background(graphics, width, height, MenuPreferences.get().options.originalBackdrop);
        } else {
            super.renderBackground(graphics, mouseX, mouseY, delta);
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        GameplayUi.frame(graphics, left, top, paneWidth, HEIGHT, GameplayUi.PANEL, GameplayUi.BORDER);
        GameplayUi.centered(graphics, "FPS BOOST", width / 2, top + 12, GameplayUi.WHITE);
        String renderer = FabricLoader.getInstance().isModLoaded("sodium") ? "Sodium" : "Minecraft";
        String stats = minecraft.getFps() + " FPS  /  " + minecraft.options.getEffectiveRenderDistance() + " chunks  /  " + renderer;
        GameplayUi.fitted(graphics, stats, left + 9, top + 31, paneWidth - 18, GameplayUi.WHITE);
        GameplayUi.fitted(graphics, "Up to 10 chunks, lighter effects, 120 FPS cap", left + 9, top + 66, paneWidth - 18, GameplayUi.MUTED);
        GameplayUi.fitted(graphics, "Up to 6 chunks, minimal effects, uncapped", left + 9, top + 98, paneWidth - 18, GameplayUi.MUTED);
        GameplayUi.fitted(graphics, "Up to 4 chunks, shorter entity distance, uncapped", left + 9, top + 130, paneWidth - 18, GameplayUi.MUTED);
        GameplayUi.fitted(graphics, "Pauses Motion Blur and Dynamic Lights", left + 9, top + 140, paneWidth - 18, GameplayUi.MUTED);
        GameplayUi.fitted(graphics, status.isEmpty() && PerformancePresets.lowSpecActive() ? "Low-spec is active" : status,
            left + 9, top + 197, paneWidth - 18, GameplayUi.MUTED);
        super.render(graphics, mouseX, mouseY, delta);
        transition(graphics);
    }
}
