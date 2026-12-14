package com.eclipe.arcanum.menu.mixin;

import com.eclipe.arcanum.menu.EssentialTitleCompat;
import com.eclipe.arcanum.menu.TitleMenu;
import com.mojang.realmsclient.gui.screens.RealmsNotificationsScreen;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(TitleScreen.class)
abstract class TitleScreenMixin extends Screen {
    @Shadow private RealmsNotificationsScreen realmsNotificationsScreen;
    @Shadow private Component getMultiplayerDisabledReason() { throw new AssertionError(); }
    @Unique private TitleMenu eclipe$menu;
    @Unique private EssentialTitleCompat eclipe$essential;

    protected TitleScreenMixin(Component title) {
        super(title);
    }

    @Inject(method = "init", at = @At("RETURN"), order = 2000)
    private void eclipe$layout(CallbackInfo ci) {
        TitleScreen screen = (TitleScreen) (Object) this;
        eclipe$essential = null;
        if (EssentialTitleCompat.isInstalled()) {
            if (!EssentialTitleCompat.supportsMenu()) {
                eclipe$menu = null;
                return;
            }
            eclipe$essential = new EssentialTitleCompat(screen);
        }
        TitleMenu menu = eclipe$menu == null ? new TitleMenu(screen, minecraft) : eclipe$menu;
        if (!menu.canReplace(children())) {
            eclipe$menu = null;
            return;
        }
        var originals = menu.vanillaWidgets(children());
        for (AbstractWidget widget : originals) removeWidget(widget);
        for (AbstractWidget widget : menu.widgets(originals, getMultiplayerDisabledReason())) addRenderableWidget(widget);
        eclipe$menu = menu;
    }

    @Inject(method = "added", at = @At("RETURN"))
    private void eclipe$opened(CallbackInfo ci) {
        if (eclipe$menu != null) eclipe$menu.opened();
    }

    @Inject(method = "tick", at = @At("RETURN"))
    private void eclipe$tick(CallbackInfo ci) {
        if (eclipe$menu != null) eclipe$menu.tick();
    }

    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void eclipe$render(GuiGraphics graphics, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        if (eclipe$menu == null) return;
        var widgets = children();
        for (int i = widgets.size() - 1; i >= 0; i--) {
            var widget = widgets.get(i);
            if (widget instanceof AbstractWidget aw && TitleMenu.isFlashbackWidget(aw) && !eclipe$menu.isEclipeWidget(aw)) {
                removeWidget(widget);
            } else if (eclipe$essential != null && eclipe$essential.isProxy(widget)) {
                removeWidget(widget);
            }
        }
        if (eclipe$essential != null) eclipe$essential.hideSidebar();
        eclipe$menu.renderScene(graphics);
        super.render(graphics, mouseX, mouseY, delta);
        if (realmsNotificationsScreen != null) realmsNotificationsScreen.render(graphics, mouseX, mouseY, delta);
        eclipe$menu.renderTransition(graphics);
        ci.cancel();
    }
}
