package com.eclipe.arcanum.menu;

import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.platform.DestFactor;
import com.mojang.blaze3d.platform.SourceFactor;
import net.minecraft.client.renderer.rendertype.RenderType;

final class CelestialAuraEffect {
    // Source alpha scales the light contribution, including tapered transparent edges.
    static final RenderType MATERIAL = ExclusiveCosmeticManager.material("celestial",
        new BlendFunction(SourceFactor.SRC_ALPHA, DestFactor.ONE));
}
