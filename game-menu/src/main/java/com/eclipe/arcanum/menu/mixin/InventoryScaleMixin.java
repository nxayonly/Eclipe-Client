package com.eclipe.arcanum.menu.mixin;

import com.eclipe.arcanum.menu.ClientSettings;
import com.eclipe.arcanum.menu.Modules;
import com.eclipe.arcanum.menu.Modules.Feature;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
abstract class InventoryScaleMixin {
    @Unique private boolean eclipe$inventoryScaleActive;

    @Inject(method = "setScreen", at = @At(value = "FIELD", target = "Lnet/minecraft/client/Minecraft;screen:Lnet/minecraft/client/gui/screens/Screen;",
        opcode = Opcodes.PUTFIELD, shift = At.Shift.AFTER))
    private void eclipe$scaleBeforeScreenInit(Screen openingScreen, CallbackInfo callback) {
        Minecraft client = (Minecraft) (Object) this;
        boolean wasActive = eclipe$inventoryScaleActive;
        int preference = eclipe$inventoryScale(client.options.guiScale().get());
        if (eclipe$inventoryScaleActive || wasActive) {
            var window = client.getWindow();
            window.setGuiScale(window.calculateScale(preference, client.isEnforceUnicode()));
        }
    }

    @ModifyArg(method = "resizeDisplay", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/platform/Window;calculateScale(IZ)I"), index = 0)
    private int eclipe$scaleAfterWindowResize(int normalScale) {
        return eclipe$inventoryScale(normalScale);
    }

    @Unique
    private int eclipe$inventoryScale(int normalScale) {
        Minecraft client = (Minecraft) (Object) this;
        eclipe$inventoryScaleActive = client.screen instanceof AbstractContainerScreen<?> && Modules.enabled(Feature.INVENTORY_SCALE);
        return eclipe$inventoryScaleActive ? ClientSettings.integer(Feature.INVENTORY_SCALE, "scale") : normalScale;
    }
}
