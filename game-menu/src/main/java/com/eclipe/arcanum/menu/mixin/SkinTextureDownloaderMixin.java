package com.eclipe.arcanum.menu.mixin;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.renderer.texture.SkinTextureDownloader;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(SkinTextureDownloader.class)
public interface SkinTextureDownloaderMixin {
    @Invoker("processLegacySkin")
    static NativeImage eclipe$normalize(NativeImage image, String source) {
        throw new AssertionError();
    }
}
