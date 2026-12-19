package com.eclipe.arcanum.menu;

import java.util.SplittableRandom;
import org.joml.Vector3f;
import static com.eclipe.arcanum.menu.AuraSettings.Value.*;
import static java.lang.Math.*;

final class AuraAnimationController {
    // A fixed particle pool. Phase offsets keep the distribution continuous
    // across frame rates, quality changes, pause and preview rotation.
    private record Seed(double start, double life, double turn, double radius, double scale) {}
    private static final Seed[] POOL = new Seed[100];
    static {
        var random = new SplittableRandom(0xec11be);
        for (int i = 0; i < POOL.length; i++) POOL[i] = new Seed(random.nextDouble(), random.nextDouble(),
            random.nextDouble(-2,2), random.nextDouble(.58,1.17), random.nextDouble(.56,1.38));
    }

    static void draw(AuraMesh m) {
        if (m.s.on(AuraSettings.Feature.CIRCLE)) MagicCircleRenderer.draw(m);
        // Only the ground plane is safe in first person. On a descent even
        // old foot positions can cross the eye plane.
        if (m.first) return;
        if (m.s.on(AuraSettings.Feature.BEAMS)) LightBeamRenderer.draw(m);
        if (m.s.on(AuraSettings.Feature.RIBBONS)) EnergyRibbonRenderer.draw(m, false);
        if (m.s.on(AuraSettings.Feature.HALO)) HaloRenderer.draw(m);
        if (m.s.on(AuraSettings.Feature.TRAIL) && m.trail != null) trail(m);
        double amount = m.s.get(AMOUNT);
        int stars = m.s.on(AuraSettings.Feature.STARS) ? (int)round(m.s.get(STARS)*amount) : 0;
        int feathers = m.s.on(AuraSettings.Feature.FEATHERS) ? (int)round(m.s.get(FEATHERS)*amount) : 0;
        int smoke = m.s.on(AuraSettings.Feature.SMOKE) ? (int)round(m.s.get(SMOKE)*amount*(m.dark?16:6)) : 0;
        int total = min(m.remaining, stars + feathers + smoke);
        var p = new Vector3f();
        for (int i = 0; i < total; i++) {
            Seed seed = POOL[i];
            double life = m.s.get(LIFE_MIN) + seed.life * max(0, m.s.get(LIFE_MAX)-m.s.get(LIFE_MIN));
            double age = (seed.start + m.t/life) % 1;
            double angle = i * 2.399963 + m.spin*.55 + age*seed.turn;
            double radius = m.radius*(seed.radius + .09*sin(4*age+i));
            m.body(p, radius*cos(angle), age*m.height, radius*sin(angle));
            double scale = seed.scale*m.size*m.s.get(SPRITE);
            double fade = sin(PI*age);
            double roll = seed.turn * (age*3 + 1);
            int slot = i * (stars + feathers + smoke) / total;
            if (slot < stars) DiamondStarParticle.draw(m, p, scale, roll, fade, i);
            else if (slot < stars + feathers) FeatherParticle.draw(m, p, scale, roll, fade);
            else ShadowSmokeParticle.draw(m, p, scale, roll, fade, age);
        }
    }

    private static void trail(AuraMesh m) {
        var p = new Vector3f();
        for (int i = 1; i <= 12 && m.remaining > 0; i++) {
            double age = i / 13d;
            var offset = m.trail.apply(age*m.s.get(TRAIL));
            if (offset.lengthSqr() < .0025) continue;
            p.set((float)offset.x,(float)offset.y+.13f,(float)offset.z);
            m.sprite(p,m.dark?11:0, (.33-.19*age)*m.size,age*4,.7*(1-age));
        }
    }

    private AuraAnimationController() { }
}
