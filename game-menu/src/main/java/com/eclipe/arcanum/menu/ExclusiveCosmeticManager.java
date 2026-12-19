package com.eclipe.arcanum.menu;

import com.eclipe.arcanum.menu.mixin.AuraRenderTypeAccessor;
import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.function.DoubleFunction;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

final class ExclusiveCosmeticManager {
    static final Identifier ATLAS = MenuArt.texture("aura/atlas");

    static RenderType material(String name, BlendFunction blend) {
        var base = RenderPipelines.EYES;
        var pipeline = RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath("eclipe_menu", "pipeline/" + name))
            .withVertexShader(base.getVertexShader()).withFragmentShader(base.getFragmentShader())
            .withVertexFormat(base.getVertexFormat(), base.getVertexFormatMode())
            .withShaderDefine("EMISSIVE").withShaderDefine("NO_OVERLAY").withShaderDefine("NO_CARDINAL_LIGHTING")
            .withSampler("Sampler0").withBlend(blend).withCull(false)
            .withDepthTestFunction(base.getDepthTestFunction()).withDepthWrite(false);
        for (var uniform : base.getUniforms()) pipeline.withUniform(uniform.name(), uniform.type());
        var setup = RenderSetup.builder(pipeline.build()).withTexture("Sampler0", ATLAS).sortOnUpload().createRenderSetup();
        return AuraRenderTypeAccessor.eclipe$create(name, setup);
    }

    static void submit(PoseStack pose, SubmitNodeCollector collector, Vec3 offset, Quaternionf camera,
                       ParticleCosmetic item, double time, boolean low, boolean first, double head, double tilt,
                       double yaw, DoubleFunction<Vec3> trail) {
        var settings = MenuPreferences.get().aura(item);
        if (trail != null && !settings.on(first ? AuraSettings.Feature.FIRST : AuraSettings.Feature.THIRD)) return;
        boolean dark = CosmeticUnlockRegistry.BLACK.equals(item.equipmentId());
        // Alpha coverage retains the silver highlights in daylight. A separate
        // additive pass lights the white ribbons without washing out the player.
        boolean lightPass = !dark && !first && trail != null && settings.on(AuraSettings.Feature.RIBBONS)
            && settings.get(AuraSettings.Value.GLOW) > 0;
        pose.pushPose();
        try {
            pose.translate(offset.x, offset.y, offset.z);
            collector.submitCustomGeometry(pose, ShadowAuraEffect.MATERIAL, (matrix, buffer) ->
                AuraAnimationController.draw(new AuraMesh(settings, dark, time, low, first, head, tilt, yaw, camera, trail,
                    (x,y,z,u,v,color) -> buffer.addVertex(matrix,x,y,z).setColor(color).setUv(u,v)
                        .setOverlay(OverlayTexture.NO_OVERLAY).setLight(0xf000f0).setNormal(matrix,0,0,1))));
            if (lightPass) collector.submitCustomGeometry(pose, CelestialAuraEffect.MATERIAL, (matrix, buffer) ->
                EnergyRibbonRenderer.draw(new AuraMesh(settings, false, time, low, false, head, tilt, yaw, camera, trail,
                    (x,y,z,u,v,color) -> buffer.addVertex(matrix,x,y,z).setColor(color).setUv(u,v)
                        .setOverlay(OverlayTexture.NO_OVERLAY).setLight(0xf000f0).setNormal(matrix,0,0,1)), true));
        } finally { pose.popPose(); }
    }

    private ExclusiveCosmeticManager() { }
}
