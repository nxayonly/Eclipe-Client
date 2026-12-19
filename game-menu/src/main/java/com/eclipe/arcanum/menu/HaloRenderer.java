package com.eclipe.arcanum.menu;

import org.joml.Vector3f;
import static com.eclipe.arcanum.menu.AuraSettings.Value.*;
import static java.lang.Math.*;

final class HaloRenderer {
    static void draw(AuraMesh m) {
        double r = m.s.get(HALO) * m.size;
        var p = m.body(new Vector3f(), 0, m.head, 0);
        p.y += (float)(m.s.get(OFFSET) + .047 * sin(m.t * 2));
        MagicCircleRenderer.ring(m, m.tile+3, p, r, m.spin, .62, 1);
        MagicCircleRenderer.ring(m, m.tile+3, new Vector3f(p).add(0,.045f,0), r*.76, -m.spin, .62, .86);
        m.sprite(new Vector3f(p).add(0,.105f,0), m.tile, .47*m.size, .13*sin(m.t), 1);
        var point = new Vector3f();
        for (int i = 0; i < 6; i++) {
            double a = i*PI/3 + m.spin;
            point.set(p).add((float)(r*cos(a)),(float)(.06*sin(a*3+m.t)),(float)(r*sin(a)));
            m.sprite(point,m.tile,.11*m.size,m.t*.55,.7+.3*cos(i+m.t*3));
        }
    }

    private HaloRenderer() { }
}
