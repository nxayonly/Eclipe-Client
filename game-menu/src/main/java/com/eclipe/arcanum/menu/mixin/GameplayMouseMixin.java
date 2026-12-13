package com.eclipe.arcanum.menu.mixin;

import com.eclipe.arcanum.menu.GameplayClient;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MouseHandler.class)
abstract class GameplayMouseMixin {
    @Inject(method = "onButton", at = @At("HEAD"), cancellable = true)
    private void eclipe$button(long window, MouseButtonInfo button, int action, CallbackInfo callback) {
        if (GameplayClient.mouse(window, button, action)) callback.cancel();
    }

    @Inject(method = "onMove", at = @At("HEAD"))
    private void eclipe$cursor(long window, double x, double y, CallbackInfo callback) {
        GameplayClient.cursor(window, x, y);
    }
}
