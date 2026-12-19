package com.eclipe.arcanum.menu;

import com.mojang.blaze3d.pipeline.BlendFunction;
import net.minecraft.client.renderer.rendertype.RenderType;

final class ShadowAuraEffect {
    static final RenderType MATERIAL = ExclusiveCosmeticManager.material("shadow", BlendFunction.TRANSLUCENT);
}
