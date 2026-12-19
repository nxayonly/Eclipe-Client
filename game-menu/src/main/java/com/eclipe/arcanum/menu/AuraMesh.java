package com.eclipe.arcanum.menu;

import java.util.function.DoubleFunction;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import static com.eclipe.arcanum.menu.AuraSettings.Value.*;
import static java.lang.Math.*;

// Atlas UVs stay half a texel inside their tiles. Geometry is streamed into one
// batch with reusable control points, so there are no world particle entities.
final class AuraMesh {
    interface Sink { void vertex(float x, float y, float z, float u, float v, int argb); }

    final AuraSettings s;
    final boolean dark, first;
    final int tile, steps;
    final double t, spin, size, height, radius, head, tilt, yaw, glow;
    final DoubleFunction<Vec3> trail;
    final Vector3f right, up;
    final Sink sink;
    final double opacity;
    int remaining;

    AuraMesh(AuraSettings settings, boolean dark, double time, boolean low, boolean first,
             double head, double tilt, double yaw, Quaternionf camera, DoubleFunction<Vec3> trail, Sink sink) {
        s = settings;
        this.dark = dark;
        this.first = first;
        this.head = head;
        this.tilt = tilt;
        this.yaw = yaw;
        this.trail = trail;
        this.sink = sink;
        right = camera.transform(new Vector3f(1, 0, 0));
        up = camera.transform(new Vector3f(0, 1, 0));
        tile = dark ? 6 : 0;
        var quality = low ? AuraSettings.Quality.Low : s.quality();
        steps = quality.segments;
        remaining = min(s.count(LIMIT), quality.limit);
        t = time * s.get(SPEED);
        spin = t * toRadians(s.get(ROTATION));
        size = s.get(SIZE);
        height = s.get(HEIGHT) * size;
        radius = s.get(ORBIT) * size;
        glow = s.get(GLOW);
        opacity = s.get(OPACITY) * (first ? .22 : 1);
    }

    // The tilted local Y axis follows the torso. The floor stays horizontal.
    Vector3f body(Vector3f out, double x, double y, double z) {
        if (tilt == 0) return out.set((float)x, (float)y, (float)z);
        double along = (y - .85) * sin(tilt) + z * cos(tilt);
        return out.set((float)(x * cos(yaw) - along * sin(yaw)),
            (float)(y * cos(tilt) - z * sin(tilt) + .32 * sin(tilt)),
            (float)(x * sin(yaw) + along * cos(yaw)));
    }

    void vertex(Vector3f p, int index, double u, double v, double alpha) {
        int color = (int)(255 * clamp(alpha * opacity, 0, 1)) << 24 | 0xffffff;
        sink.vertex(p.x, p.y, p.z, (float)((index % 4 * 256 + .5 + 255 * u) / 1024),
            (float)((index / 4 * 256 + .5 + 255 * v) / 1024), color);
    }

    private final Vector3f a = new Vector3f(), b = new Vector3f(), corner = new Vector3f();

    void billboard(Vector3f center, int index, double width, double h, double roll, double alpha) {
        float c = (float)cos(roll), d = (float)sin(roll);
        a.set(right).mul(c).fma(d, up).mul((float)width * .5f);
        b.set(up).mul(c).fma(-d, right).mul((float)h * .5f);
        vertex(corner.set(center).sub(a).add(b), index, 0, 0, alpha);
        vertex(corner.set(center).sub(a).sub(b), index, 0, 1, alpha);
        vertex(corner.set(center).add(a).sub(b), index, 1, 1, alpha);
        vertex(corner.set(center).add(a).add(b), index, 1, 0, alpha);
    }

    void sprite(Vector3f center, int index, double width, double roll, double alpha) {
        if (remaining <= 0 || alpha <= .01) return;
        remaining--;
        if (glow > 0 && index != 11) billboard(center, index, width * 1.48, width * 1.48, roll, alpha * glow * .29);
        billboard(center, index, width, width, roll, alpha);
    }
}
