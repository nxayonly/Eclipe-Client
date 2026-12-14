package com.eclipe.arcanum.menu;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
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
import net.minecraft.util.Mth;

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
    private static final ModelPart WING = shape(0, -2, 0, 3, 10, .7f, 3, -4, 0, 3, 11, .7f,
        6, -6, 0, 3, 10, .7f, 9, -8, 0, 2, 9, .7f, 11, -9, 0, 1, 5, .7f);
    private static final ModelPart MASK = shape(-4, -5, -4.5f, 8, 1, .7f, -4, -4, -4.5f, 1, 3, .7f,
        3, -4, -4.5f, 1, 3, .7f, -2.5f, -2, -4.5f, 5, 1, .7f);
    private static final ModelPart CRYSTAL = shape(-1.2f, -2.5f, -1.2f, 2.4f, 5, 2.4f,
        -.75f, -3.25f, -.75f, 1.5f, .75f, 1.5f, -.75f, 2.5f, -.75f, 1.5f, .75f, 1.5f);
    private static final ModelPart COMPANION = shape(-1.5f, -1.5f, -1.5f, 3, 3, 3,
        -1.5f, -2.4f, -.5f, .8f, 1, 1, .7f, -2.4f, -.5f, .8f, 1, 1);
    private static final ModelPart ORB = shape(-1.7f, -.75f, -1.7f, 3.4f, 1.5f, 3.4f,
        -1.25f, -1.5f, -1.25f, 2.5f, 3, 2.5f);
    private static final ModelPart SWORD = shape(-.6f, -8, -.45f, 1.2f, 10, .9f, -2, 2, -.55f, 4, 1, 1.1f,
        -.45f, 3, -.45f, .9f, 3, .9f);
    private static final ModelPart BAG = shape(-3.2f, 3, 2.4f, 6.4f, 7, 2.8f, -2.4f, 4, 5, 4.8f, 4, .9f);
    private static final ModelPart BADGE = shape(1.4f, 2.5f, -2.5f, 1.65f, 1.65f, .5f);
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
        WardrobeCatalog.Item front = CosmeticsManager.equipped(state, "Accessories");
        WardrobeCatalog.Item back = CosmeticsManager.equipped(state, "Back Accessories");
        WardrobeCatalog.Item wings = CosmeticsManager.equipped(state, "Wings");
        WardrobeCatalog.Item badge = CosmeticsManager.equipped(state, "Badges");

        pose.pushPose();
        getParentModel().head.translateAndRotate(pose);
        if (hat != null) {
            if (hat.index() == 6 || hat.index() == 7) {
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
        if (front != null && front.index() == 3) draw(MASK, pose, collector, light, state, front);
        pose.popPose();

        pose.pushPose();
        getParentModel().body.translateAndRotate(pose);
        if (badge != null) draw(BADGE, pose, collector, light, state, badge);
        if (back != null) {
            if (back.index() == 0 || back.index() == 2) {
                pose.pushPose();
                pose.translate(0, .39, .18);
                pose.mulPose(Axis.ZP.rotationDegrees(38));
                draw(SWORD, pose, collector, light, state, back);
                pose.popPose();
            } else draw(BAG, pose, collector, light, state, back);
        }
        if (wings != null) {
            for (int side : new int[] {-1, 1}) {
                pose.pushPose();
                pose.translate(side * .19, .29, .16);
                pose.mulPose(Axis.YP.rotationDegrees(side * (22 + wings.index() * 4 + 11 * Mth.sin(state.ageInTicks * .13f))));
                pose.scale(side, 1f + wings.index() * .042f, 1);
                draw(WING, pose, collector, light, state, wings);
                pose.popPose();
            }
        }
        if (front != null && front.index() != 3) {
            pose.pushPose();
            pose.translate(.48, .18 + .025 * Mth.sin(state.ageInTicks * .13f), -.04);
            pose.mulPose(Axis.YP.rotationDegrees(state.ageInTicks * 1.8f));
            ModelPart part = switch (front.index()) {
                case 1 -> COMPANION;
                case 2 -> ORB;
                default -> CRYSTAL;
            };
            draw(part, pose, collector, light, state, front);
            pose.popPose();
        }
        pose.popPose();
    }

    private static void draw(ModelPart part, PoseStack pose, SubmitNodeCollector collector, int light, AvatarRenderState state, WardrobeCatalog.Item item) {
        int color = CosmeticsManager.color(state, item);
        collector.submitModelPart(part, pose, MATERIAL, light, OverlayTexture.NO_OVERLAY, null, false, false, color, null, 0);
    }

    private static ModelPart shape(float... boxes) {
        CubeListBuilder cubes = CubeListBuilder.create();
        for (int i = 0; i < boxes.length; i += 6) {
            cubes.texOffs(0, 0).addBox(boxes[i], boxes[i + 1], boxes[i + 2], boxes[i + 3], boxes[i + 4], boxes[i + 5]);
        }
        MeshDefinition mesh = new MeshDefinition();
        mesh.getRoot().addOrReplaceChild("part", cubes, PartPose.ZERO);
        return LayerDefinition.create(mesh, 64, 64).bakeRoot().getChild("part");
    }
}
