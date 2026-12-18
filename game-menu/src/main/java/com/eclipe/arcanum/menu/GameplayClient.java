package com.eclipe.arcanum.menu;

import com.eclipe.arcanum.menu.Modules.Feature;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;
import net.minecraft.world.entity.Entity;
import org.lwjgl.glfw.GLFW;

public final class GameplayClient implements ClientModInitializer {
    private static KeyMapping hub;
    private static long lastActivity = Util.getMillis();
    private static final long[][] CLICKS = {new long[128], new long[128]};
    private static final int[] NEXT_CLICK = new int[2];
    private static long sessionStart;
    private static Object world;
    private static double previousX;
    private static double previousZ;
    private static double speed;
    private static int attackTarget = -1;
    private static long attackTime;
    private static int combo;
    private static long comboTime;
    private static double mouseDx;
    private static double mouseDy;
    private static boolean mouseInitialized;
    private static double mouseX;
    private static double mouseY;

    @Override
    public void onInitializeClient() {
        var category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("eclipe_menu", "arcanum"));
        int code = ClientSettings.global().hubKey;
        hub = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.eclipe_menu.hub", type(code), rawCode(code), category));
    }

    private static InputConstants.Type type(int code) {
        return code <= -100 ? InputConstants.Type.MOUSE : InputConstants.Type.KEYSYM;
    }

    private static int rawCode(int code) { return code <= -100 ? -100 - code : code; }

    static void restoreHubKey() {
        if (hub == null) return;
        int code = ClientSettings.global().hubKey;
        hub.setKey(type(code).getOrCreate(rawCode(code)));
        KeyMapping.resetMapping();
        Minecraft.getInstance().options.save();
    }

    static void bindHub(int code) {
        ClientSettings.global().hubKey = code;
        for (Feature feature : Modules.catalog()) {
            if (ClientSettings.module(feature).key == code) ClientSettings.module(feature).key = -1;
        }
        restoreHubKey();
        ClientSettings.save();
    }

    static String hubKeyLabel() { return hub == null ? "Right Shift" : hub.getTranslatedKeyMessage().getString(); }

    static boolean isHubKey(int code) {
        return hub != null && KeyBindingHelper.getBoundKeyOf(hub).equals(type(code).getOrCreate(rawCode(code)));
    }

    public static boolean keyboard(long window, int action, KeyEvent input) {
        Minecraft client = Minecraft.getInstance();
        if (client.getWindow().handle() != window || action != GLFW.GLFW_PRESS) return false;
        lastActivity = Util.getMillis();
        if (hub != null && hub.matches(input) && toggleHub(client)) return true;
        if (client.level != null && client.screen == null) {
            if (client.options.keyScreenshot.matches(input)) {
                GameplayEffects.captureScreenshotSafe(client);
                return true;
            }
            Modules.keyPressed(input.key());
        }
        return false;
    }

    public static boolean mouse(long window, MouseButtonInfo button, int action) {
        Minecraft client = Minecraft.getInstance();
        if (client.getWindow().handle() != window || action != GLFW.GLFW_PRESS) return false;
        lastActivity = Util.getMillis();
        int index = button.button();
        if (client.level != null && (client.screen == null || client.screen instanceof KeyLayoutScreen) && index >= 0 && index <= 1) {
            CLICKS[index][NEXT_CLICK[index]++ & 127] = lastActivity;
        }
        if (hub != null && hub.matchesMouse(new MouseButtonEvent(0, 0, button)) && toggleHub(client)) return true;
        if (client.level != null && client.screen == null) Modules.keyPressed(-100 - index);
        return false;
    }

    public static void cursor(long window, double x, double y) {
        Minecraft client = Minecraft.getInstance();
        if (client.getWindow().handle() != window) return;
        if (mouseInitialized && (x != mouseX || y != mouseY)) {
            lastActivity = Util.getMillis();
            mouseDx = Math.clamp(mouseDx + x - mouseX, -32, 32);
            mouseDy = Math.clamp(mouseDy + y - mouseY, -32, 32);
        }
        mouseInitialized = true;
        mouseX = x;
        mouseY = y;
    }

    private static boolean toggleHub(Minecraft client) {
        if (client.level == null || client.player == null || client.getOverlay() != null) return false;
        if (client.screen instanceof GameplayScreen screen) {
            if (screen.recording()) return false;
            screen.closeGame();
            return true;
        }
        if (client.screen != null) return false;
        client.setScreen(new ClientHubScreen());
        return true;
    }

    public static void tick(Minecraft client) {
        ParticleCosmeticManager.tick(client);
        mouseDx *= .84;
        mouseDy *= .84;
        if (world != client.level) {
            world = client.level;
            GameplayEffects.clearLight();
            sessionStart = Util.getMillis();
            combo = 0;
            attackTarget = -1;
            speed = 0;
            for (long[] clicks : CLICKS) java.util.Arrays.fill(clicks, 0);
            if (client.player != null) {
                previousX = client.player.getX();
                previousZ = client.player.getZ();
            }
        }
        if (hub != null) while (hub.consumeClick()) { }
        if (client.player != null && client.level != null) {
            double dx = client.player.getX() - previousX;
            double dz = client.player.getZ() - previousZ;
            double distance = Math.hypot(dx, dz);
            speed = distance > 6 ? 0 : speed * .65 + distance * 7;
            previousX = client.player.getX();
            previousZ = client.player.getZ();
            if (client.player.hurtTime > 0) combo = 0;
            RemoteCosmetics.tick(client);
            GameplayEffects.tick(client);
        }
        DiscordActivity.tick(client);
    }

    public static void attack(Entity target) {
        attackTarget = target.getId();
        attackTime = Util.getMillis();
    }

    public static void damage(int entityId) {
        long now = Util.getMillis();
        if (entityId != attackTarget || now - attackTime > 900) return;
        if (now - comboTime > 1600) combo = 0;
        combo++;
        comboTime = now;
        attackTarget = -1;
    }

    static void notify(Component message) {
        if (ClientSettings.global().notifications && Modules.enabled(Feature.NOTIFICATIONS)) {
            Minecraft client = Minecraft.getInstance();
            if (client.player != null) client.gui.setOverlayMessage(message, false);
        }
    }

    static int cps(int button) {
        long boundary = Util.getMillis() - 1_000;
        long[] clicks = CLICKS[button];
        int latest = NEXT_CLICK[button] - 1;
        int count = 0;
        while (count < clicks.length) {
            long time = clicks[(latest - count) & 127];
            if (time == 0 || time <= boundary) break;
            count++;
        }
        return count;
    }

    static boolean down(int code) {
        Minecraft client = Minecraft.getInstance();
        if (!client.isWindowActive()) return false;
        return code <= -100 ? GLFW.glfwGetMouseButton(client.getWindow().handle(), rawCode(code)) == GLFW.GLFW_PRESS
            : GLFW.glfwGetKey(client.getWindow().handle(), code) == GLFW.GLFW_PRESS;
    }

    static long sessionSeconds() { return Math.max(0, (Util.getMillis() - sessionStart) / 1000); }
    static int combo() { return Util.getMillis() - comboTime <= 1600 ? combo : 0; }
    static double speed() { return speed; }
    static double mouseDx() { return mouseDx; }
    static double mouseDy() { return mouseDy; }
    public static long idleMillis() { return Util.getMillis() - lastActivity; }

    public static boolean isGameplayScreen(net.minecraft.client.gui.screens.Screen screen) { return screen instanceof GameplayScreen; }
}
