package com.eclipe.arcanum.menu.mixin;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.render.state.GuiRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(GuiGraphics.class)
public interface AuraGuiAccessor {
    @Accessor("guiRenderState") GuiRenderState eclipe$renderState();
}
