package com.eclipe.arcanum.menu;

import org.joml.Vector3f;
import static com.eclipe.arcanum.menu.AuraSettings.Value.*;
import static java.lang.Math.*;

final class LightBeamRenderer {
    static void draw(AuraMesh m) {
        var p = new Vector3f();
        int count = m.s.count(BEAMS);
        for (int i = 0; i < count; i++) {
            double a = 2*PI*i/count + m.spin*.39;
            double h = m.height * (.24 + .14 * sin(i*5 + m.t*2));
            double r = m.s.get(CIRCLE)*m.size*.83;
            p.set((float)(r*cos(a)),(float)(.03+h*.5),(float)(r*sin(a)));
            m.billboard(p,5,.16*m.size,h,0,m.dark?.42:.7);
            if (m.dark) m.billboard(p,11,.28*m.size,h,.02,.78);
        }
    }

    private LightBeamRenderer() { }
}
