package com.eclipe.arcanum.menu.mixin;

import com.eclipe.arcanum.menu.GameplayClient;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.input.KeyEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyboardHandler.class)
abstract class GameplayInputMixin {
    @Inject(method = "keyPress", at = @At("HEAD"), cancellable = true)
    private void eclipe$keyboard(long window, int action, KeyEvent input, CallbackInfo callback) {
        if (GameplayClient.keyboard(window, action, input)) callback.cancel();
    }
}
