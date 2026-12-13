package com.eclipe.arcanum.menu.mixin;

import com.eclipe.arcanum.menu.ClientSettings;
import com.eclipe.arcanum.menu.GameplayClient;
import com.eclipe.arcanum.menu.Modules;
import com.eclipe.arcanum.menu.Modules.Feature;
import com.mojang.blaze3d.platform.FramerateLimitTracker;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.function.BooleanSupplier;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ToggleKeyMapping;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.components.debug.DebugScreenEntries;
import net.minecraft.client.gui.components.debug.DebugScreenEntryList;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ToggleKeyMapping.class)
abstract class GameplayOptionsMixin {
    @Redirect(method = {"setDown", "shouldSetOnIngameFocus", "release", "shouldRestoreStateOnScreenClosed"},
        at = @At(value = "INVOKE", target = "Ljava/util/function/BooleanSupplier;getAsBoolean()Z"))
    private boolean eclipe$toggleMovement(BooleanSupplier vanilla) {
        String mapping = ((KeyMapping) (Object) this).getName();
        return vanilla.getAsBoolean() || switch (mapping) {
            case "key.sprint" -> Modules.enabled(Feature.SPRINT);
            case "key.sneak" -> Modules.enabled(Feature.SNEAK);
            default -> false;
        };
    }
}

@Mixin(FramerateLimitTracker.class)
abstract class GameplayFpsMixin {
    @Inject(method = "getFramerateLimit", at = @At("RETURN"), cancellable = true)
    private void eclipe$fpsLimit(CallbackInfoReturnable<Integer> callback) {
        Minecraft client = Minecraft.getInstance();
        if (client == null || client.level == null) return;
        int fps = callback.getReturnValueI();
        if (Modules.enabled(Feature.BACKGROUND_FPS) && !client.isWindowActive()) fps = Math.min(fps, ClientSettings.integer(Feature.BACKGROUND_FPS, "fps"));
        if (Modules.enabled(Feature.DYNAMIC_FPS) && GameplayClient.idleMillis() >= ClientSettings.integer(Feature.DYNAMIC_FPS, "delay") * 1000L) {
            fps = Math.min(fps, ClientSettings.integer(Feature.DYNAMIC_FPS, "fps"));
        }
        callback.setReturnValue(fps);
    }
}

@Mixin(ChatComponent.class)
abstract class GameplayChatMixin {
    @ModifyVariable(method = "addMessage(Lnet/minecraft/network/chat/Component;Lnet/minecraft/network/chat/MessageSignature;Lnet/minecraft/client/GuiMessageTag;)V",
        at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private Component eclipe$timestamp(Component original) {
        if (!Modules.enabled(Feature.TIMESTAMPS)) return original;
        String pattern = ClientSettings.text(Feature.TIMESTAMPS, "format").equals("12-hour") ? "h:mm a" : "HH:mm";
        return Component.literal("[" + LocalTime.now().format(DateTimeFormatter.ofPattern(pattern)) + "] ").withColor(0xffa1a1aa).append(original);
    }
}

@Mixin(DebugScreenEntryList.class)
abstract class GameplayHitboxMixin {
    @Inject(method = "isCurrentlyEnabled", at = @At("HEAD"), cancellable = true)
    private void eclipe$hitboxes(Identifier id, CallbackInfoReturnable<Boolean> callback) {
        Minecraft client = Minecraft.getInstance();
        if (id.equals(DebugScreenEntries.ENTITY_HITBOXES) && client.hasSingleplayerServer() && client.player != null
            && !client.player.isReducedDebugInfo() && Modules.enabled(Feature.HITBOXES)) callback.setReturnValue(true);
    }
}
