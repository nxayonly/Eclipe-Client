package com.eclipe.arcanum.menu;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;

public final class WardrobeLayer extends RenderLayer<AvatarRenderState, PlayerModel> {
    private static final ModelPart HALO = shape(-4, -10, -4, 8, .5f, .7f, -4, -10, 3.3f, 8, .5f, .7f,
        -4, -10, -4, .7f, .5f, 8, 3.3f, -10, -4, .7f, .5f, 8);
    private static final ModelPart HORNS = shape(-5, -9, -1, 2, 4, 2, 3, -9, -1, 2, 4, 2,
        -6, -11, -1, 2, 2, 2, 4, -11, -1, 2, 2, 2);
    private static final ModelPart WIZARD = shape(-5, -8.5f, -5, 10, 1, 10, -3, -11, -3, 6, 3, 6,
        -2, -13, -2, 4, 2, 4, -1, -15, -1, 2, 2, 2);
    private static final ModelPart EARS = shape(-4, -10, -2, 2.5f, 3, 1, 1.5f, -10, -2, 2.5f, 3, 1,
        -3.5f, -11, -2, 1.5f, 1, 1, 2, -11, -2, 1.5f, 1, 1);
    private static final ModelPart CROWN = shape(-4.5f, -8.5f, -4.5f, 9, 1.25f, 1,
        -4.5f, -8.5f, 3.5f, 9, 1.25f, 1, -4.5f, -8.5f, -4, 1, 1.25f, 8, 3.5f, -8.5f, -4, 1, 1.25f, 8,
        -3.8f, -10.3f, -4.5f, 1.3f, 2, 1, -.65f, -11.25f, -4.5f, 1.3f, 3, 1, 2.5f, -10.3f, -4.5f, 1.3f, 2, 1);
    private static final ModelPart TOP_HAT = shape(-5.5f, -9f, -5.5f, 11, 1, 11, -3.5f, -15f, -3.5f, 7, 6, 7);
    private static final ModelPart BLACK_HAT = shape(-5f, -8.8f, -6.5f, 10, 1, 11.5f, -4.2f, -11.8f, -4.2f, 8.4f, 3, 8.4f);
    private static final RenderType MATERIAL = RenderTypes.entityCutoutNoCull(MenuArt.texture("cosmetic"));
    private static final RenderType HAT_TOP_MATERIAL = RenderTypes.entityCutoutNoCull(MenuArt.texture("hat_top"));
    private static final RenderType HAT_BLACK_MATERIAL = RenderTypes.entityCutoutNoCull(MenuArt.texture("hat_black"));

    public WardrobeLayer(RenderLayerParent<AvatarRenderState, PlayerModel> parent) {
        super(parent);
    }

    @Override
    public void submit(PoseStack pose, SubmitNodeCollector collector, int light, AvatarRenderState state, float yaw, float pitch) {
        if (!CosmeticsManager.renders(state) || state.isInvisible) return;
        SkinLayers.submit(pose, collector, light, state, getParentModel());
        WardrobeCatalog.Item hat = CosmeticsManager.equipped(state, "Hats");
        WardrobeCatalog.Item crown = CosmeticsManager.equipped(state, "Crowns");
        ShopModels.body(pose, collector, light, state, getParentModel());
        pose.pushPose();
        getParentModel().head.translateAndRotate(pose);
        if (hat != null) {
            if (hat.id().equals("hat-neon-kitty")) {
                ShopModels.headset(pose, collector, light);
            } else if (hat.index() == 6 || hat.index() == 7) {
                ModelPart part = hat.index() == 6 ? TOP_HAT : BLACK_HAT;
                RenderType mat = hat.index() == 6 ? HAT_TOP_MATERIAL : HAT_BLACK_MATERIAL;
                collector.submitModelPart(part, pose, mat, light, OverlayTexture.NO_OVERLAY, null, false, false, 0xffffffff, null, 0);
            } else {
                ModelPart part = switch (hat.index()) {
                    case 1 -> HORNS;
                    case 2 -> WIZARD;
                    case 3 -> EARS;
                    default -> HALO;
                };
                draw(part, pose, collector, light, state, hat);
            }
        }
        if (crown != null) draw(CROWN, pose, collector, light, state, crown);
        pose.popPose();
    }

    private static void draw(ModelPart part, PoseStack pose, SubmitNodeCollector collector, int light, AvatarRenderState state, WardrobeCatalog.Item item) {
        int color = CosmeticsManager.color(state, item);
        collector.submitModelPart(part, pose, MATERIAL, light, OverlayTexture.NO_OVERLAY, null, false, false, color, null, 0);
    }

    static ModelPart shape(float... boxes) {
        CubeListBuilder cubes = CubeListBuilder.create();
        for (int i = 0; i < boxes.length; i += 6) {
            cubes.texOffs(0, 0).addBox(boxes[i], boxes[i + 1], boxes[i + 2], boxes[i + 3], boxes[i + 4], boxes[i + 5]);
        }
        MeshDefinition mesh = new MeshDefinition();
        mesh.getRoot().addOrReplaceChild("part", cubes, PartPose.ZERO);
        return LayerDefinition.create(mesh, 64, 64).bakeRoot().getChild("part");
    }
}
