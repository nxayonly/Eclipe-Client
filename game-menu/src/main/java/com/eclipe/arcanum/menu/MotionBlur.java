package com.eclipe.arcanum.menu;

import com.eclipe.arcanum.menu.Modules.Feature;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.shaders.UniformType;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.logging.LogUtils;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.OptionalInt;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

public final class MotionBlur implements AutoCloseable {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final RenderPipeline PIPELINE = RenderPipeline.builder(RenderPipelines.POST_PROCESSING_SNIPPET)
        .withLocation(Identifier.fromNamespaceAndPath("eclipe_menu", "pipeline/temporal_blur"))
        .withVertexShader("core/screenquad")
        .withFragmentShader(Identifier.fromNamespaceAndPath("eclipe_menu", "core/temporal_blur"))
        .withSampler("HistorySampler").withUniform("BlurSettings", UniformType.UNIFORM_BUFFER)
        .withBlend(BlendFunction.TRANSLUCENT).withColorWrite(true, false).build();
    private static final boolean IRIS = FabricLoader.getInstance().isModLoaded("iris");
    private static final Method SHADERS_ACTIVE = shaderMethod();
    private final ByteBuffer uniformData = ByteBuffer.allocateDirect(16).order(ByteOrder.nativeOrder());
    private TextureTarget history;
    private GpuBuffer settings;
    private boolean previous;
    private boolean failed;
    private long lastFrame;
    private long lastCopy;
    private float lastYaw, lastPitch;
    private Vec3 lastPosition;
    private Object level;

    public void render(Minecraft client, Camera camera) {
        if (failed || PerformancePresets.lowSpecActive() || !Modules.enabled(Feature.MOTION_BLUR) || client.level == null || shadersActive()) {
            if (history != null) close();
            return;
        }
        if (client.screen != null || client.getOverlay() != null) {
            previous = false;
            return;
        }
        try {
            renderHistory(client, camera);
        } catch (RuntimeException | LinkageError e) {
            LOGGER.warn("Motion Blur is unavailable for the active renderer", e);
            failed = true;
            close();
        }
    }

    private void renderHistory(Minecraft client, Camera camera) {
        RenderTarget main = client.getMainRenderTarget();
        if (main.getColorTexture() == null || main.width < 1 || main.height < 1) return;
        if (history == null || main.width != history.width || main.height != history.height) {
            close();
            history = new TextureTarget("Eclipe temporal history", main.width, main.height, false);
            settings = RenderSystem.getDevice().createBuffer(() -> "Eclipe temporal blur settings", GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, 16);
        }
        long now = Util.getMillis();
        float dx = Mth.wrapDegrees(camera.yRot() - lastYaw);
        float dy = Mth.wrapDegrees(camera.xRot() - lastPitch);
        Vec3 position = camera.position();
        double motion = lastPosition == null ? 0 : position.distanceTo(lastPosition);
        if (level != client.level || now - lastFrame > 225 || motion > 5 || Math.abs(dx) + Math.abs(dy) > 70) previous = false;
        var encoder = RenderSystem.getDevice().createCommandEncoder();
        float amount = ClientSettings.number(Feature.MOTION_BLUR, "amount");
        float strength = amount * Math.clamp((float) ((Math.abs(dx) + Math.abs(dy)) * .12 + motion * 2.8), 0, 1);
        strength *= (float) Math.pow(.82, Math.max(0, (now - lastFrame) / 16.7 - 1));
        boolean moving = strength > .003f;
        if (previous && moving) {
            String quality = ClientSettings.text(Feature.MOTION_BLUR, "quality");
            uniformData.clear();
            uniformData.putFloat(strength).putFloat(dx * .004f).putFloat(-dy * .004f)
                .putFloat(quality.equals("High") ? 2 : quality.equals("Low") ? 0 : 1).flip();
            encoder.writeToBuffer(settings.slice(), uniformData);
            try (var pass = encoder.createRenderPass(() -> "Eclipe world motion blur", main.getColorTextureView(), OptionalInt.empty())) {
                pass.setPipeline(PIPELINE);
                pass.setUniform("BlurSettings", settings);
                pass.bindTexture("HistorySampler", history.getColorTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
                pass.draw(0, 3);
            }
        }
        // Skip full-resolution framebuffer copies on every idle frame to keep FPS smooth on laptops.
        if (moving || !previous || now - lastCopy >= 60) {
            encoder.copyTextureToTexture(main.getColorTexture(), history.getColorTexture(), 0, 0, 0, 0, 0, main.width, main.height);
            lastCopy = now;
            previous = true;
        }
        level = client.level;
        lastFrame = now;
        lastYaw = camera.yRot();
        lastPitch = camera.xRot();
        lastPosition = position;
    }

    private static Method shaderMethod() {
        if (!IRIS) return null;
        try { return Class.forName("net.irisshaders.iris.api.v0.IrisApi").getMethod("getInstance"); }
        catch (ReflectiveOperationException | LinkageError e) { return null; }
    }

    private static boolean shadersActive() {
        if (!IRIS) return false;
        if (SHADERS_ACTIVE == null) return true;
        try {
            Object api = SHADERS_ACTIVE.invoke(null);
            return (boolean) SHADERS_ACTIVE.getDeclaringClass().getMethod("isShaderPackInUse").invoke(api);
        } catch (ReflectiveOperationException | LinkageError e) { return true; }
    }

    @Override
    public void close() {
        if (history != null) history.destroyBuffers();
        if (settings != null) settings.close();
        history = null;
        settings = null;
        previous = false;
    }
}
