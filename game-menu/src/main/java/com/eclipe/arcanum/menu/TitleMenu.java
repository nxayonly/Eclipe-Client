package com.eclipe.arcanum.menu;

import java.time.Year;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.AlertScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.options.AccessibilityOptionsScreen;
import net.minecraft.client.gui.screens.options.LanguageSelectScreen;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;

public final class TitleMenu {
    private static final List<String> VANILLA_ACTIONS = List.of("menu.singleplayer", "menu.multiplayer", "menu.online",
        "menu.playdemo", "menu.resetdemo", "menu.options", "menu.quit", "title.credits");
    private final TitleScreen screen;
    private final Minecraft client;
    private final MenuPreferences preferences = MenuPreferences.get();
    private final long origin = Util.getMillis();
    private final String clientVersion = FabricLoader.getInstance().getModContainer("eclipe_menu").orElseThrow()
        .getMetadata().getVersion().getFriendlyString();
    private final String loader = "Fabric " + FabricLoader.getInstance().getModContainer("fabricloader").orElseThrow()
        .getMetadata().getVersion().getFriendlyString();
    private final String mods = FabricLoader.getInstance().getAllMods().stream()
        .filter(mod -> !List.of("java", "minecraft", "fabricloader").contains(mod.getMetadata().getId())).count() + " loaded mods";
    private final String minecraftVersion = "Minecraft " + SharedConstants.getCurrentVersion().name();
    private final String copyright = "© " + Year.now().getValue() + " Eclipe";
    private long openedAt = origin;
    private long pressedAt;
    private Runnable pending;

    private final List<AbstractWidget> ownWidgets = new ArrayList<>();

    public TitleMenu(TitleScreen screen, Minecraft client) {
        this.screen = screen;
        this.client = client;
    }

    public boolean canReplace(List<? extends GuiEventListener> children) {
        return children.stream().filter(AbstractWidget.class::isInstance).map(AbstractWidget.class::cast)
            .anyMatch(widget -> key(widget).equals("menu.options"));
    }

    public List<AbstractWidget> vanillaWidgets(List<? extends GuiEventListener> children) {
        return children.stream().filter(AbstractWidget.class::isInstance).map(AbstractWidget.class::cast)
            .filter(widget -> VANILLA_ACTIONS.contains(key(widget)) || List.of("narrator.button.language", "narrator.button.accessibility",
                "options.language", "options.accessibility", "accessibility.onboarding.accessibility.button",
                "modmenu.title", "modmenu.mods").contains(key(widget)) || isFlashbackWidget(widget)).toList();
    }

    public boolean isEclipeWidget(AbstractWidget widget) {
        return ownWidgets.contains(widget);
    }

    public static boolean isFlashbackWidget(AbstractWidget widget) {
        String cls = widget.getClass().getName().toLowerCase(java.util.Locale.ROOT);
        String msg = widget.getMessage().getString().toLowerCase(java.util.Locale.ROOT);
        String k = key(widget).toLowerCase(java.util.Locale.ROOT);
        return cls.contains("flashback") || k.contains("flashback") || k.contains("replay")
            || msg.contains("flashback") || msg.contains("replay");
    }

    public List<AbstractWidget> widgets(List<AbstractWidget> originals, Component multiplayerReason) {
        CosmeticOwnershipManager.refresh();
        Map<String, AbstractButton> actions = new HashMap<>();
        AbstractButton flashbackButton = null;
        for (AbstractWidget original : originals) {
            if (original instanceof AbstractButton button) {
                if (isFlashbackWidget(button)) flashbackButton = button;
                else actions.put(key(button), button);
            }
        }
        List<AbstractWidget> widgets = new ArrayList<>();
        int width = screen.width;
        int height = screen.height;
        int margin = Math.max(12, width / 18);
        int menuWidth = Mth.clamp(width * 32 / 100, 134, 256);
        menuWidth = Math.min(menuWidth, width / 2 - margin);
        int menuX = width - margin - menuWidth;
        boolean essentialShortcut = EssentialTitleCompat.showsShortcut();
        boolean flashbackShortcut = flashbackButton != null || FabricLoader.getInstance().isModLoaded("flashback");
        int rowCount = client.isDemo() ? 4 : 5;
        int gap = height >= 270 ? 5 : 4;
        int contentTop = logoTop() + Math.round(logoWidth() * 100f / 530f) + 13;
        int contentBottom = height - 39;
        int rowHeight = Mth.clamp((contentBottom - contentTop - gap * (rowCount - 1)) / rowCount, 13, 31);
        int step = rowHeight + gap;
        int menuY = Math.max(contentTop, (contentTop + contentBottom - (rowCount * step - gap)) / 2);

        if (client.isDemo()) {
            widgets.add(vanilla(actions, "menu.playdemo", 0, menuX, menuY, menuWidth, rowHeight, null));
            menuY += step;
            widgets.add(vanilla(actions, "menu.resetdemo", 7, menuX, menuY, menuWidth, rowHeight, null));
        } else {
            widgets.add(vanilla(actions, "menu.singleplayer", 0, menuX, menuY, menuWidth, rowHeight, null));
            menuY += step;
            widgets.add(vanilla(actions, "menu.multiplayer", 1, menuX, menuY, menuWidth, rowHeight, multiplayerReason));
            menuY += step;
            widgets.add(vanilla(actions, "menu.online", 2, menuX, menuY, menuWidth, rowHeight, multiplayerReason));
        }
        menuY += step;
        widgets.add(link("Mods", 3, menuX, menuY, menuWidth, rowHeight, () -> MenuScreens.openMods(screen)));
        menuY += step;
        int firstWidth = (menuWidth - gap) / 2;
        widgets.add(vanilla(actions, "menu.options", 6, menuX, menuY, firstWidth, rowHeight, null));
        widgets.add(vanilla(actions, "menu.quit", 7, menuX + firstWidth + gap, menuY, menuWidth - firstWidth - gap, rowHeight, null));

        // Top-right icon bar
        int iconSize = 22;
        int iconGap = 5;
        int topY = 12;
        int topX = width - 12 - iconSize;
        widgets.add(topIcon("Eclipe Settings", 5, topX, topY, iconSize, this::openSettings));
        topX -= iconSize + iconGap;
        widgets.add(topIcon("Cosmetics", 4, topX, topY, iconSize, () -> client.setScreen(new GameplayWardrobeScreen(screen))));
        topX -= iconSize + iconGap;
        var shop = new MenuButton(topX, topY, iconSize, iconSize, Component.empty(), -1,
            input -> schedule(() -> client.setScreen(new ShopScreen(screen)))) {
            @Override protected void renderContents(GuiGraphics g, int mx, int my, float delta) {
                super.renderContents(g, mx, my, delta);
                RedeemCodeButton.icon(g, "redeem_gift", getX() + 4, getY() + 4, 14);
            }
        };
        shop.setTooltip(Tooltip.create(Component.literal("Shop")));
        widgets.add(shop);
        if (essentialShortcut) {
            topX -= iconSize + iconGap;
            widgets.add(topIcon("Essential", 1, topX, topY, iconSize, () -> EssentialTitleCompat.open(screen)));
        }
        if (flashbackShortcut) {
            topX -= iconSize + iconGap;
            AbstractButton captured = flashbackButton;
            widgets.add(flashbackTopIcon(topX, topY, iconSize, input -> {
                if (captured != null) {
                    captured.onPress(input);
                } else {
                    openFlashback();
                }
            }));
        }

        int avatarWidth = Math.min(width * 42 / 100, 404);
        int avatarTop = Math.max(42, height * 16 / 100);
        int avatarX = Math.max(4, margin / 2 - (avatarWidth - Math.min(width * 38 / 100, 362)) / 2);
        widgets.add(new PlayerPreview(avatarX, avatarTop, avatarWidth, height - avatarTop - 40, 192));
        int creditsWidth = client.font.width(copyright);
        AbstractButton credits = actions.get("title.credits");
        if (credits != null) {
            widgets.add(new AbstractButton(width - 12 - creditsWidth, height - 12, creditsWidth, 9, Component.literal(copyright)) {
                @Override
                public void onPress(InputWithModifiers input) {
                    credits.onPress(input);
                }

                @Override
                protected void renderContents(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
                    graphics.drawString(client.font, getMessage(), getX(), getY(), isHoveredOrFocused() ? MenuArt.WHITE : MenuArt.MUTED);
                }

                @Override
                protected void updateWidgetNarration(NarrationElementOutput output) {
                    defaultButtonNarrationText(output);
                }
            });
        }
        ownWidgets.clear();
        ownWidgets.addAll(widgets);
        return widgets;
    }

    private void openSettings() {
        client.setScreen(new MenuScreens.Settings(screen,
            parent -> client.setScreen(new LanguageSelectScreen(parent, client.options, client.getLanguageManager())),
            parent -> client.setScreen(new AccessibilityOptionsScreen(parent, client.options))));
    }

    private MenuButton vanilla(Map<String, AbstractButton> actions, String key, int icon, int x, int y, int width, int height,
                               Component disabledReason) {
        AbstractButton button = actions.get(key);
        Component label = button == null ? Component.translatable(key) : button.getMessage();
        MenuButton themed = new MenuButton(x, y, width, height, label, icon, input -> schedule(() -> button.onPress(input)));
        themed.active = button != null && button.active;
        if (disabledReason != null) themed.setTooltip(Tooltip.create(disabledReason));
        return themed;
    }

    private MenuButton link(String label, int icon, int x, int y, int width, int height, Runnable action) {
        return new MenuButton(x, y, width, height, Component.literal(label), icon, input -> schedule(action));
    }

    private MenuButton topIcon(String tooltip, int icon, int x, int y, int size, Runnable action) {
        MenuButton button = new MenuButton(x, y, size, size, Component.empty(), icon, input -> schedule(action));
        button.setTooltip(Tooltip.create(Component.literal(tooltip)));
        return button;
    }

    private MenuButton flashbackTopIcon(int x, int y, int size, java.util.function.Consumer<InputWithModifiers> action) {
        MenuButton button = new MenuButton(x, y, size, size, Component.empty(), -1, input -> schedule(() -> action.accept(input))) {
            @Override
            protected void renderContents(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
                super.renderContents(graphics, mouseX, mouseY, partialTick);
                int cx = getX() + getWidth() / 2;
                int cy = getY() + getHeight() / 2;
                int color = active ? MenuArt.WHITE : 0xff8d789f;
                // Crisp replay/rewind camera icon
                graphics.renderOutline(cx - 6, cy - 4, 12, 8, color);
                graphics.fill(cx - 2, cy - 2, cx - 1, cy + 2, color);
                graphics.fill(cx + 1, cy - 2, cx + 2, cy + 2, color);
                graphics.fill(cx + 2, cy - 1, cx + 3, cy + 1, color);
            }
        };
        button.setTooltip(Tooltip.create(Component.literal("Flashback")));
        return button;
    }

    private void openFlashback() {
        for (String name : List.of("com.moulberry.flashback.screen.select_replay.SelectReplayScreen",
            "com.moulberry.flashback.screen.ReplaySelectScreen",
            "com.moulberry.flashback.screen.SelectReplayScreen")) {
            try {
                Class<?> type = Class.forName(name);
                net.minecraft.client.gui.screens.Screen target;
                try {
                    target = (net.minecraft.client.gui.screens.Screen) type.getConstructor(net.minecraft.client.gui.screens.Screen.class).newInstance(screen);
                } catch (NoSuchMethodException e) {
                    target = (net.minecraft.client.gui.screens.Screen) type.getConstructor().newInstance();
                }
                client.setScreen(target);
                return;
            } catch (ReflectiveOperationException | LinkageError ignored) {
            }
        }
        client.setScreen(new AlertScreen(() -> client.setScreen(screen), Component.literal("Flashback"),
            Component.literal("Open Flashback from the Mod Menu or press its keybind.")));
    }

    private static String key(AbstractWidget widget) {
        return widget.getMessage().getContents() instanceof TranslatableContents text ? text.getKey() : "";
    }

    private int logoWidth() {
        return Math.min(Math.min(screen.width * 62 / 100, screen.height * 116 / 100), 490);
    }

    private int logoTop() {
        return Math.max(0, screen.height / 35 - 3);
    }

    private void schedule(Runnable action) {
        if (!preferences.motion()) {
            action.run();
        } else if (pending == null) {
            pending = action;
            pressedAt = Util.getMillis();
        }
    }

    public void opened() {
        openedAt = Util.getMillis();
        pending = null;
    }

    public void tick() {
        if (pending != null && Util.getMillis() - pressedAt >= 135) {
            Runnable action = pending;
            pending = null;
            action.run();
        }
    }

    public void renderScene(GuiGraphics graphics) {
        int width = screen.width;
        int height = screen.height;
        Font font = client.font;
        float time = preferences.motion() ? (Util.getMillis() - origin) / 1000f * preferences.animationSpeed() : 0f;
        MenuArt.background(graphics, width, height, preferences.options.originalBackdrop);
        if (preferences.options.particles && preferences.motion()) {
            MenuArt.particles(graphics, width / 10, height / 8, width * 8 / 10, height * 3 / 4, time,
                preferences.profile.lowPerformance ? 14 : 34, 0xffd491ff);
        }
        MenuArt.logo(graphics, font, width / 2, logoTop(), logoWidth(), time);
        graphics.drawString(font, "Eclipe Client", 12, height - 33, MenuArt.WHITE);
        graphics.drawString(font, minecraftVersion + "  ·  " + mods, 12, height - 22, MenuArt.MUTED);
        graphics.drawString(font, loader, 12, height - 11, MenuArt.MUTED);
        right(graphics, font, "Eclipe Arcanum", width - 12, height - 33, MenuArt.WHITE);
        right(graphics, font, "v" + clientVersion, width - 12, height - 22, MenuArt.MUTED);
    }

    public void renderTransition(GuiGraphics graphics) {
        if (!preferences.motion()) return;
        long now = Util.getMillis();
        float fade = Math.max(0f, 1f - (now - openedAt) / 385f);
        if (pending != null) fade = Math.max(fade, Math.min(.44f, (now - pressedAt) / 300f));
        if (fade > 0) {
            graphics.nextStratum();
            graphics.fill(0, 0, screen.width, screen.height, MenuArt.opacity(MenuArt.BLACK, fade * fade));
        }
    }

    private static void right(GuiGraphics graphics, Font font, String text, int x, int y, int color) {
        graphics.drawString(font, text, x - font.width(text), y, color);
    }
}
