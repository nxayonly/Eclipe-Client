package com.eclipe.arcanum.menu;

import com.eclipe.arcanum.menu.Modules.Feature;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.world.entity.player.PlayerModelType;
import org.slf4j.Logger;

final class SkinLayers {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final RenderType WHITE = RenderTypes.entityCutoutNoCull(MenuArt.texture("cosmetic"));
    private static final Map<SkinKey, List<Bone>> CACHE = new LinkedHashMap<>(8, .75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<SkinKey, List<Bone>> oldest) { return size() > 12; }
    };

    static void submit(PoseStack poses, SubmitNodeCollector collector, int light, AvatarRenderState state, PlayerModel model) {
        if (!Modules.enabled(Feature.SKIN_LAYERS)) return;
        Minecraft client = Minecraft.getInstance();
        Identifier path = state.skin.body().texturePath();
        var texture = client.getTextureManager().getTexture(path);
        boolean slim = state.skin.model() == PlayerModelType.SLIM;
        SkinKey key = new SkinKey(path, texture, slim);
        List<Bone> bones = CACHE.computeIfAbsent(key, ignored -> read(client, path, texture, slim));
        if (bones.isEmpty()) return;
        ModelPart[] parents = {model.head, model.body, model.rightArm, model.leftArm, model.rightLeg, model.leftLeg};
        boolean[] visible = {state.showHat, state.showJacket, state.showRightSleeve, state.showLeftSleeve, state.showRightPants, state.showLeftPants};
        float depth = .32f * ClientSettings.number(Feature.SKIN_LAYERS, "depth");
        for (int i = 0; i < bones.size(); i++) {
            Bone bone = bones.get(i);
            if (!visible[i] || !parents[i].visible || bone.surfaces.isEmpty()) continue;
            poses.pushPose();
            try {
                parents[i].translateAndRotate(poses);
                collector.submitCustomGeometry(poses, WHITE, (matrix, vertices) -> draw(bone, matrix, vertices, light, depth));
            } finally {
                poses.popPose();
            }
        }
    }

    private static List<Bone> read(Minecraft client, Identifier path, Object texture, boolean slim) {
        if (texture instanceof DynamicTexture dynamic && dynamic.getPixels() != null) return shapes(dynamic.getPixels(), slim);
        try (var stream = client.getResourceManager().open(path); NativeImage png = NativeImage.read(stream)) {
            return shapes(png, slim);
        } catch (IOException | RuntimeException e) {
            LOGGER.debug("Could not build outer layers for {}", path, e);
            return List.of();
        }
    }

    private static List<Bone> shapes(NativeImage image, boolean slim) {
        if (image.getWidth() != 64 || image.getHeight() != 64) return List.of();
        int arm = slim ? 3 : 4;
        return List.of(
            box(image, 32, 0, -4, -8, -4, 8, 8, 8, .50f),
            box(image, 16, 32, -4, 0, -2, 8, 12, 4, .25f),
            box(image, 40, 32, slim ? -2 : -3, -2, -2, arm, 12, 4, .25f),
            box(image, 48, 48, -1, -2, -2, arm, 12, 4, .25f),
            box(image, 0, 32, -2, 0, -2, 4, 12, 4, .25f),
            box(image, 0, 48, -2, 0, -2, 4, 12, 4, .25f)
        );
    }

    private static Bone box(NativeImage image, int u, int v, int x, int y, int z, int w, int h, int d, float outset) {
        List<Surface> surfaces = new ArrayList<>();
        Vector right = new Vector(1, 0, 0), down = new Vector(0, 1, 0), back = new Vector(0, 0, 1);
        add(surfaces, image, u + d, v + d, w, h, new Vector(x, y, z), right, down, back.negate(), outset);
        add(surfaces, image, u + d + w + d, v + d, w, h, new Vector(x + w, y, z + d), right.negate(), down, back, outset);
        add(surfaces, image, u, v + d, d, h, new Vector(x, y, z + d), back.negate(), down, right.negate(), outset);
        add(surfaces, image, u + d + w, v + d, d, h, new Vector(x + w, y, z), back, down, right, outset);
        add(surfaces, image, u + d, v, w, d, new Vector(x, y, z + d), right, back.negate(), down.negate(), outset);
        add(surfaces, image, u + d + w, v, w, d, new Vector(x, y + h, z), right, back, down, outset);
        return new Bone(surfaces);
    }

    private static void add(List<Surface> surfaces, NativeImage image, int u, int v, int w, int h, Vector origin,
                            Vector xAxis, Vector yAxis, Vector normal, float outset) {
        List<Pixel> pixels = new ArrayList<>();
        for (int j = 0; j < h; j++) {
            for (int i = 0; i < w; i++) {
                int color = image.getPixel(u + i, v + j);
                if (ARGB.alpha(color) < 128) continue;
                int borders = 0;
                if (i == 0 || ARGB.alpha(image.getPixel(u + i - 1, v + j)) < 128) borders |= 1;
                if (j == 0 || ARGB.alpha(image.getPixel(u + i, v + j - 1)) < 128) borders |= 2;
                if (i == w - 1 || ARGB.alpha(image.getPixel(u + i + 1, v + j)) < 128) borders |= 4;
                if (j == h - 1 || ARGB.alpha(image.getPixel(u + i, v + j + 1)) < 128) borders |= 8;
                pixels.add(new Pixel(i, j, ARGB.opaque(color), borders));
            }
        }
        if (!pixels.isEmpty()) surfaces.add(new Surface(origin.plus(normal, outset), xAxis, yAxis, normal, pixels));
    }

    private static void draw(Bone bone, PoseStack.Pose pose, VertexConsumer vertices, int light, float depth) {
        for (Surface surface : bone.surfaces) {
            for (Pixel pixel : surface.pixels) {
                Vector base = surface.origin.plus(surface.u, pixel.u).plus(surface.v, pixel.v);
                Vector a = base.plus(surface.normal, depth);
                Vector b = a.plus(surface.u, 1);
                Vector c = b.plus(surface.v, 1);
                Vector d = a.plus(surface.v, 1);
                face(vertices, pose, a, b, c, d, surface.normal, pixel.color, light);
                if ((pixel.borders & 1) != 0) face(vertices, pose, base, a, d, base.plus(surface.v, 1), surface.u.negate(), pixel.color, light);
                if ((pixel.borders & 2) != 0) face(vertices, pose, base, base.plus(surface.u, 1), b, a, surface.v.negate(), pixel.color, light);
                if ((pixel.borders & 4) != 0) face(vertices, pose, b, base.plus(surface.u, 1), base.plus(surface.u, 1).plus(surface.v, 1), c, surface.u, pixel.color, light);
                if ((pixel.borders & 8) != 0) face(vertices, pose, d, c, base.plus(surface.u, 1).plus(surface.v, 1), base.plus(surface.v, 1), surface.v, pixel.color, light);
            }
        }
    }

    private static void face(VertexConsumer vertices, PoseStack.Pose pose, Vector a, Vector b, Vector c, Vector d, Vector normal, int color, int light) {
        vertex(vertices, pose, a, normal, color, light);
        vertex(vertices, pose, b, normal, color, light);
        vertex(vertices, pose, c, normal, color, light);
        vertex(vertices, pose, d, normal, color, light);
    }

    private static void vertex(VertexConsumer vertices, PoseStack.Pose pose, Vector position, Vector normal, int color, int light) {
        vertices.addVertex(pose, position.x / 16, position.y / 16, position.z / 16).setColor(color).setUv(.5f, .5f)
            .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, normal.x, normal.y, normal.z);
    }

    private record SkinKey(Identifier path, Object texture, boolean slim) { }
    private record Vector(float x, float y, float z) {
        Vector plus(Vector other, float factor) { return new Vector(x + other.x * factor, y + other.y * factor, z + other.z * factor); }
        Vector negate() { return new Vector(-x, -y, -z); }
    }
    private record Pixel(int u, int v, int color, int borders) { }
    private record Surface(Vector origin, Vector u, Vector v, Vector normal, List<Pixel> pixels) { }
    private record Bone(List<Surface> surfaces) { }

    private SkinLayers() { }
}
