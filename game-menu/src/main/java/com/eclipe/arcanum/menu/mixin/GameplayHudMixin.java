package com.eclipe.arcanum.menu.mixin;

import com.eclipe.arcanum.menu.GameplayEffects;
import com.eclipe.arcanum.menu.HudRenderer;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Gui.class)
abstract class GameplayHudMixin {
    @Inject(method = "render", at = @At("TAIL"))
    private void eclipe$hud(GuiGraphics graphics, DeltaTracker deltaTracker, CallbackInfo callback) { HudRenderer.render(graphics); }

    @Redirect(method = "renderCrosshair", at = @At(value = "INVOKE", ordinal = 0,
        target = "Lnet/minecraft/client/gui/GuiGraphics;blitSprite(Lcom/mojang/blaze3d/pipeline/RenderPipeline;Lnet/minecraft/resources/Identifier;IIII)V"))
    private void eclipe$crosshair(GuiGraphics graphics, RenderPipeline pipeline, Identifier sprite, int x, int y, int width, int height) {
        if (!GameplayEffects.crosshair(Minecraft.getInstance(), graphics)) graphics.blitSprite(pipeline, sprite, x, y, width, height);
    }
}
