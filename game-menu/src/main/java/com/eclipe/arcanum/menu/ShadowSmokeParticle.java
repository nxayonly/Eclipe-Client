package com.eclipe.arcanum.menu;

import org.joml.Vector3f;

final class ShadowSmokeParticle {
    static void draw(AuraMesh m, Vector3f p, double scale, double roll, double fade, double age) {
        if (m.dark) m.sprite(p,11, (.46 + .48*age)*scale,roll,fade*.86);
        else m.sprite(p,5,.23*scale,roll*.09,fade*.62);
    }
}
