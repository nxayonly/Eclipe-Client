package com.eclipe.arcanum.menu;

import com.eclipe.arcanum.menu.mixin.AuraGuiAccessor;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.gui.render.state.GuiElementRenderState;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.util.Util;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3x2f;
import org.joml.Quaternionf;

public final class AuraPreviewRenderer {
    // Submit into the actual entity preview's depth buffer, after its model and layers.
    public static void submit(LivingEntityRenderState state, PoseStack pose, SubmitNodeCollector collector) {
        if (!(state instanceof PlayerPreview.RenderState preview) || preview.aura == null) return;
        pose.pushPose();
        try {
            float yaw = (float)Math.toRadians(180 - state.bodyRot);
            pose.mulPose(new Quaternionf().rotationY(yaw));
            var camera = new Quaternionf().rotationY(-yaw).rotateX(-.21f);
            ExclusiveCosmeticManager.submit(pose, collector, Vec3.ZERO, camera, preview.aura,
                state.ageInTicks / 20d, MenuPreferences.get().profile.lowPerformance, false, 1.8, 0, 0, null);
        } finally { pose.popPose(); }
    }

    static void thumbnail(GuiGraphics g, ParticleCosmetic item, int x, int y, int w, int h, int top, int bottom) {
        int start = Math.max(y, top), end = Math.min(y+h, bottom);
        if (end <= start) return;
        var texture = Minecraft.getInstance().getTextureManager().getTexture(ExclusiveCosmeticManager.ATLAS);
        var rect = new ScreenRectangle(x, start, w, end-start).transformAxisAligned(g.pose());
        float scale = Math.min(h / 3.22f, w / 3.05f);
        var matrix = new Matrix3x2f(g.pose()).translate(x + w*.5f, y + h - scale*.4f).scale(scale);
        var prefs = MenuPreferences.get();
        var state = new Thumbnail(rect, TextureSetup.singleTexture(texture.getTextureView(),texture.getSampler()),
            matrix, prefs.aura(item), CosmeticUnlockRegistry.BLACK.equals(item.equipmentId()),
            prefs.motion() ? Util.getMillis()/1000d * prefs.animationSpeed() : 0);
        ((AuraGuiAccessor)g).eclipe$renderState().submitGuiElement(state);
    }

    private record Thumbnail(ScreenRectangle bounds, TextureSetup textureSetup, Matrix3x2f matrix,
                             AuraSettings settings, boolean dark, double time) implements GuiElementRenderState {
        public RenderPipeline pipeline() { return RenderPipelines.GUI_TEXTURED; }
        public ScreenRectangle scissorArea() { return bounds; }
        public void buildVertices(VertexConsumer buffer) {
            AuraAnimationController.draw(new AuraMesh(settings, dark, time, true, false, 1.8, 0, 0,
                new Quaternionf(), null, new Projection(buffer, matrix)));
        }
    }

    // Orthographic cards use the same animated mesh. Correct the winding for GUI culling.
    private static final class Projection implements AuraMesh.Sink {
        final VertexConsumer buffer;
        final Matrix3x2f matrix;
        final float[] xyuv = new float[16];
        int cursor;
        Projection(VertexConsumer buffer, Matrix3x2f matrix) { this.buffer = buffer; this.matrix = matrix; }
        public void vertex(float x, float y, float z, float u, float v, int color) {
            xyuv[cursor++] = x; xyuv[cursor++] = z*.26f-y;
            xyuv[cursor++] = u; xyuv[cursor++] = v;
            if (cursor < 16) return;
            cursor = 0;
            boolean flip = (xyuv[4]-xyuv[0])*(xyuv[9]-xyuv[1]) > (xyuv[5]-xyuv[1])*(xyuv[8]-xyuv[0]);
            for (int i = 0; i < 4; i++) {
                int n = (flip ? 3-i : i)*4;
                buffer.addVertexWith2DPose(matrix,xyuv[n],xyuv[n+1]).setUv(xyuv[n+2],xyuv[n+3]).setColor(color);
            }
        }
    }

    private AuraPreviewRenderer() { }
}
