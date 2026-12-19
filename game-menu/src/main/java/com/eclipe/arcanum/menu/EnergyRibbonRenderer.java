package com.eclipe.arcanum.menu;

import org.joml.Vector3f;
import static com.eclipe.arcanum.menu.AuraSettings.Value.*;
import static java.lang.Math.*;

final class EnergyRibbonRenderer {
    private static final int KNOTS = 24;
    private static final ThreadLocal<Vector3f[]> CONTROL = ThreadLocal.withInitial(() -> {
        Vector3f[] points = new Vector3f[KNOTS + 3];
        for (int i = 0; i < points.length; i++) points[i] = new Vector3f();
        return points;
    });

    static void draw(AuraMesh m, boolean lightPass) {
        var p = CONTROL.get();
        int count = m.s.count(STRANDS);
        double turns = m.s.get(TURNS) * m.s.get(LENGTH);
        for (int strand = 0; strand < count; strand++) {
            double phase = m.spin + (strand < 2 ? strand * PI : PI * .5 + (strand - 2) * PI * .63);
            for (int j = -1; j <= KNOTS + 1; j++) {
                double u = (double)j / KNOTS;
                double angle = phase + u * turns * 2 * PI;
                double r = m.radius * (.84 + .13 * cos(2 * PI * u + m.t * .9) + .045 * sin(angle * 3 - m.t));
                if (strand >= 2) r *= .76;
                double y = .06 + m.height * (.62 * u + .028 * sin(2 * angle - m.t) + .035) * m.head / 1.8;
                m.body(p[j+1], r * cos(angle), y, r * sin(angle));
            }
            double width = m.size * m.s.get(WIDTH) * (strand >= 2 ? .57 : 1);
            if (lightPass) {
                strip(m, p, width * 1.38, .18 * m.glow, .008);
            } else {
                if (m.glow > 0) strip(m, p, width * 1.85, .21 * m.glow, .035);
                strip(m, p, width, strand >= 2 ? .64 : .94, 0);
            }
        }
    }

    // Uniform Catmull-Rom spline, with a moving UV window and a second,
    // softer strip displaced along the flow.
    private static void strip(AuraMesh m, Vector3f[] p, double width, double alpha, double lag) {
        Vector3f lo = new Vector3f(), hi = new Vector3f(), oldLo = new Vector3f(), oldHi = new Vector3f();
        Vector3f center = new Vector3f(), side = new Vector3f();
        double shift = .30 * (.5 + .5 * sin(m.t * 2.1));
        double last = 0;
        for (int i = 0; i <= m.steps; i++) {
            double u = (double)i / m.steps;
            int n = min(KNOTS - 1, (int)(u * KNOTS));
            float f = (float)(u * KNOTS - n), f2 = f*f, f3 = f2*f;
            center.set(p[n]).mul((2*f2-f-f3)*.5f)
                .fma(1 + (3*f3-5*f2)*.5f, p[n+1])
                .fma((f+4*f2-3*f3)*.5f, p[n+2]).fma((f3-f2)*.5f, p[n+3]);
            double taper = pow(max(0, sin(PI*u)), .72);
            double w = width * taper * (.88 + .12 * sin(u * 25 - m.t * 3));
            float roll = (float)(.43 * sin(u * 11 + m.t));
            side.set(roll, 1, -roll).rotateX((float)m.tilt).rotateY((float)-m.yaw).normalize((float)w);
            center.y -= (float)(lag * taper);
            lo.set(center).sub(side);
            hi.set(center).add(side);
            double tex = shift + .7 * u;
            if (i > 0) {
                m.vertex(oldLo, m.tile + 2, last, 0, alpha);
                m.vertex(lo, m.tile + 2, tex, 0, alpha);
                m.vertex(hi, m.tile + 2, tex, 1, alpha);
                m.vertex(oldHi, m.tile + 2, last, 1, alpha);
            }
            oldLo.set(lo); oldHi.set(hi); last = tex;
        }
    }

    private EnergyRibbonRenderer() { }
}
