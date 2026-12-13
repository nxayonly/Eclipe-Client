package com.eclipe.arcanum.menu.mixin;

import com.eclipe.arcanum.menu.ClientSettings;
import com.eclipe.arcanum.menu.Modules;
import com.eclipe.arcanum.menu.Modules.Feature;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.ScreenEffectRenderer;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ScreenEffectRenderer.class)
abstract class GameplayFireMixin {
    @Inject(method = "renderFire", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;pushPose()V", shift = At.Shift.AFTER))
    private static void eclipe$lowerFire(PoseStack pose, MultiBufferSource buffer, TextureAtlasSprite sprite, CallbackInfo callback) {
        if (Modules.enabled(Feature.LOW_FIRE)) pose.translate(0, -ClientSettings.number(Feature.LOW_FIRE, "offset"), 0);
    }
}
