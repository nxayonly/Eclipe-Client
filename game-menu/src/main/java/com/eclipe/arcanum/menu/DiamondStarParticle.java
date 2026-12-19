package com.eclipe.arcanum.menu;

import org.joml.Vector3f;

final class DiamondStarParticle {
    static void draw(AuraMesh m, Vector3f p, double scale, double roll, double fade, int i) {
        double twinkle = .78 + .22*Math.sin(i + m.t*5);
        m.sprite(p, m.tile, scale*(i%3 == 0 ? .21 : .108)*twinkle, roll*.43, fade*twinkle);
    }
}
