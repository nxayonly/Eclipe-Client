package com.eclipe.arcanum.menu.mixin;

import com.eclipe.arcanum.menu.CosmeticsManager;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(AvatarRenderState.class)
abstract class AvatarRenderStateMixin implements CosmeticsManager.LocalState {
    @Unique private boolean eclipe$localCosmetics;
    @Unique private CosmeticsManager.RemoteProfile eclipe$remoteCosmetics;

    @Override
    public void eclipe$setLocalCosmetics(boolean local) { eclipe$localCosmetics = local; }

    @Override
    public boolean eclipe$hasLocalCosmetics() { return eclipe$localCosmetics; }

    @Override
    public void eclipe$setRemoteCosmetics(CosmeticsManager.RemoteProfile profile) { eclipe$remoteCosmetics = profile; }

    @Override
    public CosmeticsManager.RemoteProfile eclipe$remoteCosmetics() { return eclipe$remoteCosmetics; }
}
