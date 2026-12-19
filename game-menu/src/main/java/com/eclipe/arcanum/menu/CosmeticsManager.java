package com.eclipe.arcanum.menu;

import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.PlayerSkin;

public final class CosmeticsManager {
    public record RemoteProfile(Map<String, WardrobeCatalog.Item> equipped, String color, boolean chroma,
                                ParticleSettings particle) { }

    public interface LocalState {
        void eclipe$setLocalCosmetics(boolean value);
        boolean eclipe$hasLocalCosmetics();
        void eclipe$setRemoteCosmetics(RemoteProfile profile);
        RemoteProfile eclipe$remoteCosmetics();
    }

    public static void extract(Avatar avatar, AvatarRenderState state) {
        Minecraft client = Minecraft.getInstance();
        boolean local = client.player != null && avatar == client.player;
        LocalState access = (LocalState) state;
        access.eclipe$setLocalCosmetics(local);
        access.eclipe$setRemoteCosmetics(null);
        if (local) {
            var cape = WardrobeCatalog.active("Capes");
            if (cape != null) {
                PlayerSkin original = state.skin;
                var capeTex = WardrobeCatalog.capeTexture(cape);
                state.skin = PlayerSkin.insecure(original.body(), capeTex, capeTex, original.model());
                state.showCape = true;
            }
        } else if (avatar instanceof Player player) {
            RemoteProfile remote = RemoteCosmetics.lookup(player.getUUID());
            if (remote != null) {
                access.eclipe$setRemoteCosmetics(remote);
                WardrobeCatalog.Item cape = remote.equipped().get("Capes");
                if (cape != null) {
                    PlayerSkin original = state.skin;
                    var capeTex = WardrobeCatalog.capeTexture(cape);
                    state.skin = PlayerSkin.insecure(original.body(), capeTex, capeTex, original.model());
                    state.showCape = true;
                }
            }
        }
    }

    static boolean renders(AvatarRenderState state) {
        if (state instanceof PlayerPreview.RenderState) return true;
        LocalState access = (LocalState) state;
        return access.eclipe$hasLocalCosmetics() || access.eclipe$remoteCosmetics() != null;
    }

    static WardrobeCatalog.Item equipped(AvatarRenderState state, String slot) {
        if (state instanceof PlayerPreview.RenderState preview && preview.offer != null)
            return preview.offer.slot().equals(slot) ? preview.offer.item() : null;
        if (state instanceof PlayerPreview.RenderState || ((LocalState) state).eclipe$hasLocalCosmetics()) {
            return WardrobeCatalog.active(slot);
        }
        RemoteProfile remote = ((LocalState) state).eclipe$remoteCosmetics();
        return remote == null ? null : remote.equipped().get(slot);
    }

    static int color(AvatarRenderState state, WardrobeCatalog.Item item) {
        if (!(state instanceof PlayerPreview.RenderState) && !((LocalState) state).eclipe$hasLocalCosmetics()) {
            RemoteProfile remote = ((LocalState) state).eclipe$remoteCosmetics();
            if (remote != null) {
                return remote.chroma() ? GameplayUi.chroma(item.index() * .07f) : WardrobeCatalog.color(remote.color(), item.color());
            }
        }
        return color(item);
    }

    static int color(WardrobeCatalog.Item item) {
        if (ClientSettings.global().chroma) return GameplayUi.chroma(item.index() * .07f);
        return WardrobeCatalog.color(MenuPreferences.get().profile.color, item.color());
    }

    private CosmeticsManager() { }
}
