package com.eclipe.arcanum.menu;

import org.joml.Vector3f;
import static com.eclipe.arcanum.menu.AuraSettings.Value.*;
import static java.lang.Math.*;

final class MagicCircleRenderer {
    private static final double[] X = new double[49], Z = new double[49];
    static {
        for (int i = 0; i <= 48; i++) {
            X[i] = cos(PI*i/24);
            Z[i] = sin(PI*i/24);
        }
    }

    static void draw(AuraMesh m) {
        double r = m.size * m.s.get(CIRCLE);
        double pulse = .85 + .15 * sin(m.t * 2.7);
        ring(m, m.tile + 4, new Vector3f(0,.026f,0), r, m.spin * .39, .03, pulse);
        ring(m, m.tile + 3, new Vector3f(0,.033f,0), r * .59, -m.spin * .77, .62, .8);
    }

    static void ring(AuraMesh m, int tile, Vector3f center, double r, double phase, double inner, double alpha) {
        var v = new Vector3f();
        double c = cos(phase), s = sin(phase);
        int stride = m.steps < 48 ? 2 : 1;
        for (int i = 0; i < 48; i += stride) {
            point(m,v,center,tile,i,inner,r,c,s,alpha);
            point(m,v,center,tile,i,1,r,c,s,alpha);
            point(m,v,center,tile,i+stride,1,r,c,s,alpha);
            point(m,v,center,tile,i+stride,inner,r,c,s,alpha);
        }
    }

    private static void point(AuraMesh m, Vector3f v, Vector3f center, int tile, int i,
                              double scale, double r, double c, double s, double alpha) {
        double x = X[i] * scale, z = Z[i] * scale;
        v.set(center).add((float)((x*c-z*s)*r),0,(float)((x*s+z*c)*r));
        m.vertex(v,tile,.5 + x*.5,.5 + z*.5,alpha);
    }

    private MagicCircleRenderer() { }
}
