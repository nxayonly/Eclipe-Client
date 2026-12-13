package com.eclipe.arcanum.menu.mixin;

import com.eclipe.arcanum.menu.ClientSettings;
import com.eclipe.arcanum.menu.GameplayClient;
import com.eclipe.arcanum.menu.Modules;
import com.eclipe.arcanum.menu.Modules.Feature;
import com.eclipe.arcanum.menu.MotionBlur;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.toasts.ToastManager;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(GameRenderer.class)
abstract class GameplayCameraMixin {
    @Unique private final MotionBlur eclipe$motionBlur = new MotionBlur();

    @Inject(method = "renderLevel", at = @At("TAIL"))
    private void eclipe$temporalBlend(DeltaTracker delta, CallbackInfo callback) {
        Minecraft client = Minecraft.getInstance();
        eclipe$motionBlur.render(client, client.gameRenderer.getMainCamera());
    }

    @Inject(method = "close", at = @At("HEAD"))
    private void eclipe$freeHistory(CallbackInfo callback) { eclipe$motionBlur.close(); }

    @Redirect(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/Screen;renderWithTooltipAndSubtitles(Lnet/minecraft/client/gui/GuiGraphics;IIF)V"))
    private void eclipe$toastsBehindControls(Screen screen, GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        if (GameplayClient.isGameplayScreen(screen)) Minecraft.getInstance().getToastManager().render(graphics);
        screen.renderWithTooltipAndSubtitles(graphics, mouseX, mouseY, delta);
    }

    @Redirect(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/components/toasts/ToastManager;render(Lnet/minecraft/client/gui/GuiGraphics;)V"))
    private void eclipe$preserveToastRendering(ToastManager manager, GuiGraphics graphics) {
        if (!GameplayClient.isGameplayScreen(Minecraft.getInstance().screen)) manager.render(graphics);
    }
    @Inject(method = "getFov", at = @At("RETURN"), cancellable = true)
    private void eclipe$zoom(Camera camera, float delta, boolean useSetting, CallbackInfoReturnable<Float> callback) {
        Minecraft client = Minecraft.getInstance();
        if (client.player != null && client.options.getCameraType().isFirstPerson() && !client.player.isScoping() && Modules.enabled(Feature.ZOOM)) {
            callback.setReturnValue(callback.getReturnValueF() / ClientSettings.number(Feature.ZOOM, "factor"));
        }
    }

    @Redirect(method = "bobHurt", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/OptionInstance;get()Ljava/lang/Object;"))
    private Object eclipe$damageTilt(OptionInstance<Double> option) {
        return Modules.enabled(Feature.HURT_CAMERA) ? option.get() * ClientSettings.number(Feature.HURT_CAMERA, "tilt") : option.get();
    }
}
