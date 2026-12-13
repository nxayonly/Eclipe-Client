package com.eclipe.arcanum.menu.mixin;

import net.minecraft.client.particle.SingleQuadParticle;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(SingleQuadParticle.class)
public interface GameplayParticleAlphaMixin {
    @Accessor("alpha") float eclipe$alpha();
    @Accessor("alpha") void eclipe$alpha(float value);
}
