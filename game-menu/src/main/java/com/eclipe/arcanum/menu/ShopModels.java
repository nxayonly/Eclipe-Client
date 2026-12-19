package com.eclipe.arcanum.menu;

import static com.eclipe.arcanum.menu.WardrobeLayer.shape;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.joml.Quaternionf;

final class ShopModels {
    private static final RenderType WHITE = RenderTypes.entityCutoutNoCull(MenuArt.texture("shop/white"));
    private static final ModelPart BAND = shape(-5,-9.3f,-1,10,1,2, -5,-9,-1,1,5,2, 4,-9,-1,1,5,2,
        -6,-6,-2,2,4,4, 4,-6,-2,2,4,4);
    private static final ModelPart PINK = shape(-6.4f,-5.6f,-1.6f,.6f,3.2f,3.2f, 5.8f,-5.6f,-1.6f,.6f,3.2f,3.2f,
        -4.5f,-10.6f,-1,3,1.4f,2, 1.5f,-10.6f,-1,3,1.4f,2,
        -4.5f,-12,-1,1.5f,1.5f,2, 3,-12,-1,1.5f,1.5f,2);
    private static final ModelPart TRIM = shape(-3,-9.5f,-1.1f,6,.45f,2.2f,
        -6.6f,-4.6f,-.6f,.3f,1.2f,1.2f, 6.3f,-4.6f,-.6f,.3f,1.2f,1.2f);
    private static final ModelPart FOX = shape(-2.3f,-4.7f,-2,4.6f,3.2f,3.8f, -1.65f,-2,-1.4f,3.3f,2,3.2f,
        -2.25f,-6,-1.6f,1.15f,1.4f,1.3f, 1.1f,-6,-1.6f,1.15f,1.4f,1.3f, -2,-2,1.7f,2,1.7f,2);
    private static final ModelPart FUR = shape(-1.4f,-2.85f,-2.35f,2.8f,1.25f,.5f, -.8f,-1.65f,-1.5f,1.6f,1.5f,.25f,
        -2,-2,3.6f,2,1.7f,1);
    private static final ModelPart EYES = shape(-1.7f,-3.6f,-2.12f,.65f,.8f,.2f, 1.05f,-3.6f,-2.12f,.65f,.8f,.2f,
        -.4f,-2.95f,-2.52f,.8f,.5f,.25f, -2.26f,-6.3f,-1.65f,1.17f,.6f,1.4f, 1.09f,-6.3f,-1.65f,1.17f,.6f,1.4f);
    private static final ModelPart STAR = shape(-1.7f,-.45f,0,3.4f,.9f,.45f, -.45f,-1.8f,0,.9f,3.6f,.45f,
        -1.1f,-1.1f,0,2.2f,2.2f,.5f);
    private static final ModelPart GEM = shape(-.62f,-.62f,-.19f,1.24f,1.24f,.22f);
    // Each wing pivots at the shoulder blades. Feather rows overlap from root to tip.
    private static final ModelPart SPAR = shape(0,0,0,5,2,1, 4,-2,0,4,2.5f,1, 7,-4,0,4,2.5f,1,
        10,-6,0,4,2.5f,1, 13,-8,0,3,2.5f,1, 15,-10,0,2,2.5f,1);
    private static final ModelPart PLUMES = shape(1,1,.12f,4,4,.75f, 4,0,.12f,4,7,.75f, 7,-2,.12f,4,6,.75f,
        10,-4,.12f,4,4,.75f, 13,-6,.12f,3,3,.75f, 6,6,.12f,3,3,.75f, 9,3,.12f,3,3,.75f, 12,-1,.12f,3,3,.75f);
    private static final ModelPart TIPS = shape(2,1,-.14f,2,3,1.28f, 5,-1,-.14f,2,6,1.28f, 8,-3,-.14f,2,5,1.28f,
        11,-5,-.14f,2,4,1.28f, 14,-7,-.14f,1,3,1.28f, 16,-11,0,2,2,1);

    static void headset(PoseStack pose, SubmitNodeCollector out, int light) {
        draw(BAND, 0xff482456, pose, out, light);
        draw(PINK, 0xffff62b2, pose, out, light);
        draw(TRIM, 0xff86fcff, pose, out, light);
    }

    static void body(PoseStack pose, SubmitNodeCollector out, int light, AvatarRenderState state, PlayerModel model) {
        var wings = CosmeticsManager.equipped(state, "Wings");
        var pet = CosmeticsManager.equipped(state, "Accessories");
        var pin = CosmeticsManager.equipped(state, "Badges");
        if (wings == null && pet == null && pin == null) return;
        pose.pushPose();
        model.body.translateAndRotate(pose);
        float time = MenuPreferences.get().motion() ? state.ageInTicks : 0;
        if (wings != null) {
            for (int side = -1; side <= 1; side += 2) {
                pose.pushPose();
                pose.translate(side * .105f, .18f, .22f);
                float angle = .36f + .22f * (float)Math.sin(time * .14f);
                pose.mulPose(new Quaternionf().rotationY(side > 0 ? -angle : (float)Math.PI + angle));
                draw(PLUMES, 0xff7443d9, pose, out, light);
                draw(SPAR, 0xff85fdff, pose, out, light);
                draw(TIPS, 0xff419afa, pose, out, light);
                pose.popPose();
            }
        }
        if (pet != null) {
            pose.pushPose();
            pose.translate(.427f, -.02f + .012f * (float)Math.sin(time * .16f), 0);
            pose.mulPose(new Quaternionf().rotationY(.24f * (float)Math.sin(time * .07f)));
            draw(FOX, 0xffff732c, pose, out, light);
            draw(FUR, 0xffffefd9, pose, out, light);
            draw(EYES, 0xff291634, pose, out, light);
            pose.popPose();
        }
        if (pin != null) {
            pose.translate(.11f, .19f, -.22f);
            draw(STAR, 0xffffc239, pose, out, light);
            draw(GEM, 0xff65f6ff, pose, out, light);
        }
        pose.popPose();
    }

    private static void draw(ModelPart part, int color, PoseStack pose, SubmitNodeCollector out, int light) {
        out.submitModelPart(part, pose, WHITE, light, OverlayTexture.NO_OVERLAY, null, false, false, color, null, 0);
    }

    private ShopModels() {}
}
