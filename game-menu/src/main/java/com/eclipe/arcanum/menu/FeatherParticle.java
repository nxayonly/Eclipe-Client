package com.eclipe.arcanum.menu;

import org.joml.Vector3f;

final class FeatherParticle {
    static void draw(AuraMesh m, Vector3f p, double scale, double roll, double fade) {
        p.x += (float)(.09*Math.sin(m.t*2 + roll));
        m.sprite(p, m.tile+1, .28*scale, roll*.55+.35*Math.sin(m.t+roll), fade);
    }
}
