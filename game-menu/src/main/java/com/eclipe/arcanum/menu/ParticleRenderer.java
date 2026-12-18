package com.eclipe.arcanum.menu;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

final class ParticleRenderer {
    static final int TILE = 24, COLS = 8, WIDTH = 192, HEIGHT = 72;
    static final Identifier TEXTURE = MenuArt.texture("particle-sprites");
    // This vanilla translucent material keeps the atlas colors without directional shading.
    private static final RenderType MATERIAL = RenderTypes.eyes(TEXTURE);

    static void submit(PoseStack pose, SubmitNodeCollector collector, Vec3 origin, Quaternionf facing,
                       ParticleEmitter.Frame frame, float glow, boolean firstPerson) {
        Vector3f right = facing.transform(new Vector3f(1, 0, 0));
        Vector3f up = facing.transform(new Vector3f(0, 1, 0));
        pose.pushPose();
        pose.translate(origin.x, origin.y, origin.z);
        collector.submitCustomGeometry(pose, MATERIAL, (matrix, vertices) -> {
            for (var sprite : frame.sprites()) {
                if (firstPerson && origin.add(sprite.x(), sprite.y(), sprite.z()).lengthSqr() < .24) continue;
                if (glow > 0) {
                    sprite(matrix, vertices, right, up, sprite, sprite.size() * (1.8f + glow), ParticleEmitter.GLOW,
                        glowColor(sprite.color(), glow));
                }
                sprite(matrix, vertices, right, up, sprite, sprite.size(), sprite.glyph(), sprite.color());
            }
            var normal = new Vector3f(right).cross(up);
            for (var line : frame.lines()) {
                if (firstPerson && origin.add(line.x(), line.y(), line.z()).lengthSqr() < .24) continue;
                float x = (float) line.x(), y = (float) line.y(), z = (float) line.z();
                float endX = (float) line.endX(), endY = (float) line.endY(), endZ = (float) line.endZ();
                var direction = new Vector3f(endX - x, endY - y, endZ - z);
                var side = new Vector3f(normal).cross(direction);
                if (side.lengthSquared() < .000001f) continue;
                side.normalize(line.width());
                quad(matrix, vertices, x - side.x, y - side.y, z - side.z,
                    endX - side.x, endY - side.y, endZ - side.z,
                    endX + side.x, endY + side.y, endZ + side.z,
                    x + side.x, y + side.y, z + side.z, 20, line.color());
            }
        });
        pose.popPose();
    }

    static int glowColor(int color, float glow) {
        int alpha = Math.round((color >>> 24) * glow * .85f);
        return alpha << 24 | color & 0xffffff;
    }

    private static void sprite(PoseStack.Pose pose, VertexConsumer sink, Vector3f right, Vector3f up,
                               ParticleEmitter.Sprite sprite, float size, int glyph, int color) {
        float sine = (float) Math.sin(sprite.angle()), cosine = (float) Math.cos(sprite.angle());
        float r = size * .5f;
        float ax = r * (right.x * cosine + up.x * sine), bx = r * (up.x * cosine - right.x * sine);
        float ay = r * (right.y * cosine + up.y * sine), by = r * (up.y * cosine - right.y * sine);
        float az = r * (right.z * cosine + up.z * sine), bz = r * (up.z * cosine - right.z * sine);
        float x = (float) sprite.x(), y = (float) sprite.y(), z = (float) sprite.z();
        quad(pose, sink, x - ax - bx, y - ay - by, z - az - bz, x + ax - bx, y + ay - by, z + az - bz,
            x + ax + bx, y + ay + by, z + az + bz, x - ax + bx, y - ay + by, z - az + bz, glyph, color);
    }

    private static void quad(PoseStack.Pose pose, VertexConsumer sink, float x1, float y1, float z1, float x2, float y2,
                             float z2, float x3, float y3, float z3, float x4, float y4, float z4, int glyph, int color) {
        float u0 = (glyph % COLS * TILE + .5f) / WIDTH, v0 = (glyph / COLS * TILE + .5f) / HEIGHT;
        float u1 = u0 + (TILE - 1f) / WIDTH, v1 = v0 + (TILE - 1f) / HEIGHT;
        vertex(pose, sink, x1, y1, z1, u0, v1, color);
        vertex(pose, sink, x2, y2, z2, u1, v1, color);
        vertex(pose, sink, x3, y3, z3, u1, v0, color);
        vertex(pose, sink, x4, y4, z4, u0, v0, color);
    }

    private static void vertex(PoseStack.Pose pose, VertexConsumer sink, float x, float y, float z, float u, float v, int color) {
        sink.addVertex(pose, x, y, z).setColor(color).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY)
            .setLight(0xf000f0).setNormal(pose, 0, 0, 1);
    }

    private ParticleRenderer() { }
}
