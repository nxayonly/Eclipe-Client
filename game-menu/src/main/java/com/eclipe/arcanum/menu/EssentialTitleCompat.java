package com.eclipe.arcanum.menu;

import com.mojang.logging.LogUtils;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.AlertScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;

public final class EssentialTitleCompat {
    private final TitleScreen screen;
    private boolean sidebarFailed;

    public EssentialTitleCompat(TitleScreen screen) { this.screen = screen; }

    public static boolean isInstalled() {
        FabricLoader loader = FabricLoader.getInstance();
        return loader.isModLoaded("essential") || loader.isModLoaded("essential-container");
    }

    public static boolean supportsMenu() {
        return isInstalled() && EssentialAccess.BRIDGE != null;
    }

    public boolean isProxy(Object widget) {
        return EssentialAccess.BRIDGE.proxy.isInstance(widget);
    }

    public void hideSidebar() {
        if (sidebarFailed) return;
        Bridge bridge = EssentialAccess.BRIDGE;
        try {
            Object layer = bridge.sidebar.find(screen);
            if (layer != null && ((List<?>) bridge.layers.invoke(null)).contains(layer)) {
                bridge.removeLayer.invoke(bridge.gui.get(null), layer);
            }
        } catch (ReflectiveOperationException | LinkageError e) {
            sidebarFailed = true;
            LogUtils.getLogger().warn("Could not hide the Essential title screen sidebar", e);
        }
    }

    static boolean showsShortcut() {
        if (!supportsMenu()) return false;
        try {
            Bridge bridge = EssentialAccess.BRIDGE;
            return Boolean.TRUE.equals(bridge.enabled.invoke(bridge.config.get(null)));
        } catch (ReflectiveOperationException | LinkageError e) {
            LogUtils.getLogger().warn("Could not read whether Essential is enabled", e);
            return false;
        }
    }

    static void open(Screen parent) {
        try {
            Bridge bridge = EssentialAccess.BRIDGE;
            Object manager = bridge.gui.get(null);
            bridge.queue.invoke(manager, bridge.modal.newInstance(manager));
        } catch (ReflectiveOperationException | LinkageError e) {
            LogUtils.getLogger().warn("Could not open Essential Quick Access", e);
            Minecraft client = Minecraft.getInstance();
            client.setScreen(new AlertScreen(() -> client.setScreen(parent), Component.literal("Essential"),
                Component.literal("Essential Quick Access could not be opened.")));
        }
    }

    @FunctionalInterface
    private interface Sidebar {
        Object find(TitleScreen screen) throws ReflectiveOperationException;
    }

    private record Bridge(Field config, Method enabled, Field gui, Constructor<?> modal, Method queue,
                          Class<?> proxy, Sidebar sidebar, Method layers, Method removeLayer) { }

    private static final class EssentialAccess {
        private static final Bridge BRIDGE = findBridge();

        private static Bridge findBridge() {
            try {
                ClassLoader loader = EssentialTitleCompat.class.getClassLoader();
                Class<?> config = Class.forName("gg.essential.config.EssentialConfig", false, loader);
                Class<?> gui = Class.forName("gg.essential.util.GuiUtil", false, loader);
                Class<?> manager = Class.forName("gg.essential.gui.overlay.ModalManager", false, loader);
                Class<?> modal = Class.forName("gg.essential.gui.modals.QuickAccessModal", false, loader);
                Class<?> proxy = Class.forName("gg.essential.gui.proxies.EssentialProxyElement", false, loader);
                Class<?> layer = Class.forName("gg.essential.gui.overlay.Layer", false, loader);
                Class<?> overlays = Class.forName("gg.essential.gui.overlay.OverlayManagerImpl", false, loader);
                Method layers = overlays.getMethod("access$getLayers$p");
                return new Bridge(config.getField("INSTANCE"), config.getMethod("getEssentialEnabled"), gui.getField("INSTANCE"),
                    modal.getConstructor(manager), manager.getMethod("queueModal", modal.getSuperclass()),
                    proxy, findSidebar(loader, layer, layers), layers, gui.getMethod("removeLayer", layer));
            } catch (ReflectiveOperationException | LinkageError e) {
                LogUtils.getLogger().debug("Essential title screen integration is unavailable", e);
                return null;
            }
        }

        private static Sidebar findSidebar(ClassLoader loader, Class<?> layer, Method getLayers) throws ReflectiveOperationException {
            Class<?> screenSupport = Class.forName("gg.essential.gui.proxies.ScreenWithVanillaProxyElementsExt", false, loader);
            Class<?> handlers = Class.forName("gg.essential.gui.proxies.ScreenWithProxiesHandler", false, loader);
            if (screenSupport.isAssignableFrom(TitleScreen.class)) {
                try {
                    Method getHandler = screenSupport.getMethod("essential$getProxyHandler");
                    Method getLayer = handlers.getMethod("getLayer");
                    return screen -> {
                        Object handler = getHandler.invoke(screen);
                        return handler == null ? null : getLayer.invoke(handler);
                    };
                } catch (NoSuchMethodException ignored) {
                    // Older Essential versions store the sidebar only in the overlay manager.
                }
            }
            Class<?> priority = Class.forName("gg.essential.gui.overlay.LayerPriority", false, loader);
            Class<?> component = Class.forName("gg.essential.elementa.UIComponent", false, loader);
            Class<?> sidebar = Class.forName("gg.essential.gui.menu.RightSideBarNew", false, loader);
            Method getPriority = layer.getMethod("getPriority");
            Method getWindow = layer.getMethod("getWindow");
            Method children = component.getMethod("getChildren");
            Object aboveScreen = priority.getField("AboveScreenContent").get(null);
            return screen -> {
                for (Object candidate : (List<?>) getLayers.invoke(null)) {
                    if (getPriority.invoke(candidate) == aboveScreen && containsSidebar(getWindow.invoke(candidate), children, sidebar)) {
                        return candidate;
                    }
                }
                return null;
            };
        }

        private static boolean containsSidebar(Object node, Method children, Class<?> sidebar) throws ReflectiveOperationException {
            if (sidebar.isInstance(node)) return true;
            for (Object child : (List<?>) children.invoke(node)) {
                if (containsSidebar(child, children, sidebar)) return true;
            }
            return false;
        }
    }
}
