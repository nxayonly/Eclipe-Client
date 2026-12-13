package com.eclipe.arcanum.menu;

import com.eclipe.arcanum.menu.Modules.Feature;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;

final class ModuleIcons {
    private static final Identifier ATLAS = MenuArt.texture("module-icons");
    private static final int TILE = 16;
    private static final int COLUMNS = 8;
    private static final int ROWS = (Modules.catalog().size() + COLUMNS - 1) / COLUMNS;

    static void draw(GuiGraphics graphics, Feature feature, int x, int y, int size) {
        int index = feature.ordinal();
        graphics.blit(RenderPipelines.GUI_TEXTURED, ATLAS, x, y, index % COLUMNS * TILE, index / COLUMNS * TILE,
            size, size, TILE, TILE, COLUMNS * TILE, ROWS * TILE, GameplayUi.WHITE);
    }

    private ModuleIcons() { }
}
