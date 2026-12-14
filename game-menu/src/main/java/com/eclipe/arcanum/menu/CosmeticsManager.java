package com.eclipe.arcanum.menu;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.player.PlayerSkin;

public final class CosmeticsManager {
    public interface LocalState {
        void eclipe$setLocalCosmetics(boolean value);
        boolean eclipe$hasLocalCosmetics();
    }

    public static void extract(Avatar avatar, AvatarRenderState state) {
        Minecraft client = Minecraft.getInstance();
        boolean local = client.player != null && avatar == client.player;
        ((LocalState) state).eclipe$setLocalCosmetics(local);
        if (local) {
            var cape = WardrobeCatalog.active("Capes");
            if (cape != null) {
                PlayerSkin original = state.skin;
                state.skin = PlayerSkin.insecure(original.body(), WardrobeCatalog.capeTexture(cape), original.elytra(), original.model());
                state.showCape = true;
            }
        }
    }

    static boolean renders(AvatarRenderState state) {
        return state instanceof PlayerPreview.RenderState || ((LocalState) state).eclipe$hasLocalCosmetics();
    }

    static int color(WardrobeCatalog.Item item) {
        if (ClientSettings.global().chroma) return GameplayUi.chroma(item.index() * .07f);
        return WardrobeCatalog.color(MenuPreferences.get().profile.color, item.color());
    }

    private CosmeticsManager() { }
}
