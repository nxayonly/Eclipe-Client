package com.eclipe.arcanum.menu.mixin;

import com.eclipe.arcanum.menu.GameplayClient;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
abstract class GameplayFeedbackMixin {
    @Inject(method = "handleDamageEvent", at = @At("TAIL"))
    private void eclipe$confirmedDamage(ClientboundDamageEventPacket packet, CallbackInfo callback) {
        var player = net.minecraft.client.Minecraft.getInstance().player;
        if (player != null && packet.sourceCauseId() == player.getId()) GameplayClient.damage(packet.entityId());
    }
}

@Mixin(MultiPlayerGameMode.class)
abstract class GameplayAttackMixin {
    @Inject(method = "attack", at = @At("TAIL"))
    private void eclipe$attack(Player player, Entity target, CallbackInfo callback) { GameplayClient.attack(target); }
}
