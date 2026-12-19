package com.eclipe.arcanum.menu.mixin;

import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(RenderType.class)
public interface AuraRenderTypeAccessor {
    @Invoker("create")
    static RenderType eclipe$create(String name, RenderSetup setup) { throw new AssertionError(); }
}
