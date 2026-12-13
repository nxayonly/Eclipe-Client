package com.eclipe.arcanum.menu.mixin;

import com.eclipe.arcanum.menu.GameplayClient;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
abstract class GameplayTickMixin {
    @Inject(method = "tick", at = @At("TAIL"))
    private void eclipe$gameplayTick(CallbackInfo callback) {
        GameplayClient.tick((Minecraft) (Object) this);
    }
}
