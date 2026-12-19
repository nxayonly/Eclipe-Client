package com.eclipe.arcanum.menu;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleFunction;
import net.minecraft.world.phys.Vec3;

/** Samples cosmetic motion in blocks relative to a player's feet. */
final class ParticleEmitter {
    private static final double TURN = Math.PI * 2;
    static final int GLOW = 19;
    private static final int CROWN_STAR = 21;
    record Sprite(double x, double y, double z, float size, float angle, int glyph, int color) { }
    record Line(double x, double y, double z, double endX, double endY, double endZ, float width, int color) { }
    record Frame(List<Sprite> sprites, List<Line> lines) { }

    static Frame sample(ParticleCosmetic cosmetic, ParticleSettings config, double seconds, int limit, DoubleFunction<Vec3> trail) {
        int count = Math.clamp((int) config.amount, 1, Math.max(1, Math.min(64, limit)));
        List<Sprite> sprites = new ArrayList<>(count + 12);
        List<Line> lines = new ArrayList<>();
        double time = seconds * config.speed;
        double spin = time * config.rotation * 1.65;
        boolean crown = cosmetic.id().equals("crown");
        float baseSize = config.size * (crown ? 1.16f : 1);
        for (int i = 0; i < count; i++) {
            double u = i / (double) count;
            double random = noise(i * 3 + 17);
            double age = fract(time / config.life + u + random * .24);
            double angle = spin + u * TURN;
            double radius = config.radius * (.62 + random * .38);
            double y = .48 + random * 1.25;
            Vec3 drift = Vec3.ZERO;
            switch (config.animation) {
                case ORBIT -> y = .87 + Math.sin(angle * 2 + random) * .40;
                case SPIRAL -> { angle += age * TURN * 1.7; y = .1 + 1.8 * age; }
                case DOUBLE_SPIRAL -> { angle += age * TURN + (i % 2) * Math.PI; y = .1 + 1.8 * age; }
                case FLOATING -> { radius *= .62 + age * .54; y += Math.sin(age * TURN) * .34; }
                case GROUND_RING -> { radius = config.radius * (i % 2 == 0 ? 1 : .74); y = .14 + .19 * age; }
                case BODY_AURA -> { radius *= .74 + Math.sin(age * Math.PI) * .3; y += .25 * Math.sin(angle); }
                case MOVEMENT_TRAIL -> {
                    drift = trail == null ? new Vec3(-age * .75, 0, Math.sin(age * TURN) * .23) : trail.apply(age * 17);
                    y = .38 + age * .88;
                    radius *= .48;
                }
                case PULSE -> { radius *= .48 + .70 * Math.sin(age * Math.PI); y = .38 + age * 1.1; }
                case RISING -> { y = .09 + age * 1.92; radius *= .63 + age * .47; }
                case FALLING -> { y = 2.10 - age * 1.95; angle += age; }
            }
            float fade = (float) Math.min(1, Math.min(age / .08, (1 - age) / .12));
            float alpha = config.opacity * fade * fade * (3 - 2 * fade);
            float size = baseSize * (.69f + (float) random * .68f);
            int glyph = cosmetic.glyph();
            if (cosmetic.id().equals("dragon")) glyph = i % 3 == 0 ? 9 : 8;
            if (crown && i % 4 != 0) glyph = CROWN_STAR;
            if (cosmetic.id().equals("warden") && i % 3 == 0) glyph = 9;
            int tone = color(cosmetic, config, time, u, i % 3 == 0, alpha);
            sprites.add(new Sprite(Math.cos(angle) * radius + drift.x, y + config.vertical + drift.y,
                Math.sin(angle) * radius + drift.z, size, (float) (angle + age * 2), glyph, tone));
        }
        accent(cosmetic, config, time, spin, sprites, lines);
        if (config.trail && config.animation != ParticleAnimation.MOVEMENT_TRAIL) {
            for (int i = 1; i < Math.min(10, count / 2); i++) {
                var offset = trail == null ? new Vec3(-i * .12, 0, .25 * Math.sin(i * .25)) : trail.apply(i);
                sprites.add(new Sprite(offset.x - .12 * Math.sin(spin + i), offset.y + .3 + config.vertical,
                    offset.z, config.size * .75f, (float) spin, cosmetic.glyph(),
                    color(cosmetic, config, time, i / 10., false, config.opacity * (1 - i / 10f) * .58f)));
            }
        }
        return new Frame(sprites, lines);
    }

    private static void accent(ParticleCosmetic cosmetic, ParticleSettings config, double time, double spin,
                               List<Sprite> sprites, List<Line> lines) {
        int color = color(cosmetic, config, time, .2, true, config.opacity);
        double height = config.vertical;
        double radius = config.radius;
        switch (cosmetic.id()) {
            case "solar-flare" -> {
                // Twin comets orbit on opposite sides of a tilted ellipse.
                for (int side = 0; side < 2; side++) {
                    for (int i = 0; i < 13; i++) {
                        double a = spin * 1.6 + side * Math.PI - i * .075;
                        float fade = 1 - i / 13f;
                        sprites.add(new Sprite(Math.cos(a) * radius * 1.18, height + 1 + Math.sin(a) * .68,
                            Math.sin(a) * radius, config.size * fade * (i == 0 ? 1.85f : .82f), (float)a,
                            i == 0 ? CROWN_STAR : 0, color(cosmetic, config, time, i / 13., i < 3, config.opacity * fade)));
                    }
                }
            }
            case "frost-bloom" -> {
                // Trace a six-petal ice flower beneath the falling crystals.
                for (int i = 0; i < 48; i++) {
                    double a = i * TURN / 48, b = (i + 1) * TURN / 48;
                    double r = radius * (.24 + .94 * Math.abs(Math.sin(3 * a)));
                    double next = radius * (.24 + .94 * Math.abs(Math.sin(3 * b)));
                    a += spin * .24;
                    b += spin * .24;
                    double y = height + .1 + .035 * Math.sin(3 * time);
                    lines.add(new Line(Math.cos(a) * r, y, Math.sin(a) * r, Math.cos(b) * next, y,
                        Math.sin(b) * next, config.size * .10f, color));
                    if (i % 8 == 4) sprites.add(new Sprite(Math.cos(a) * r, y + .08, Math.sin(a) * r,
                        config.size, (float)spin, 1, color));
                }
            }
            case "dragon" -> {
                double x = Math.cos(spin) * radius, z = Math.sin(spin) * radius;
                double y = height + 1.32 + Math.sin(spin * 2) * .24;
                float size = config.size * 2.45f;
                double flap = Math.sin(time * 10);
                sprites.add(new Sprite(x, y, z, size, (float) (.17 * Math.sin(spin)), 5, color));
                sprites.add(new Sprite(x - size * .40, y + size * .27 + flap * size * .18, z, size, (float) flap * .5f, 18, color));
                sprites.add(new Sprite(x + size * .39, y + size * .25 + flap * size * .18, z, size, (float) (Math.PI - flap * .5), 18, color));
                for (int i = 0; i < 6; i++) {
                    double a = spin - i * .17, b = a - .17;
                    lines.add(new Line(Math.cos(a) * radius, y - i * .055, Math.sin(a) * radius,
                        Math.cos(b) * radius, y - (i + 1) * .055, Math.sin(b) * radius, (.037f - i * .004f) * size, color));
                }
            }
            case "lightning" -> {
                int beat = (int) Math.floor(time * 4);
                if (fract(time * 4) > .65) break;
                for (int bolt = 0; bolt < 2; bolt++) {
                    double angle = spin + noise(beat * 2 + bolt) * TURN;
                    double x = Math.cos(angle) * radius, z = Math.sin(angle) * radius;
                    for (int i = 0; i < 6; i++) {
                        double nextX = x + (noise(beat * 91 + bolt * 21 + i * 7) - .5) * .51;
                        double nextZ = z + (noise(beat * 43 + bolt * 31 + i * 9) - .5) * .38;
                        double y = height + 1.95 - i * .31;
                        lines.add(new Line(x, y, z, nextX, y - .31, nextZ, config.size * .14f, color));
                        if (i == 2) lines.add(new Line(x, y, z, nextX + .24, y - .23, nextZ, config.size * .085f, color));
                        x = nextX; z = nextZ;
                    }
                }
            }
            case "galaxy" -> {
                for (int i = 0; i < 15; i++) {
                    double u = i / 15., next = (i + 1) / 15.;
                    double a = spin + u * TURN * 1.35, b = spin + next * TURN * 1.35;
                    double ra = radius * (.23 + u), rb = radius * (.23 + next);
                    int starlight = color(cosmetic, config, time, u, i % 2 == 0, config.opacity * .7f);
                    lines.add(new Line(Math.cos(a) * ra, height + .75 + u * .40, Math.sin(a) * ra,
                        Math.cos(b) * rb, height + .75 + next * .40, Math.sin(b) * rb, config.size * .105f, starlight));
                }
            }
            case "rune", "fire", "aura", "rgb" -> {
                int sides = cosmetic.id().equals("rune") ? 6 : 18;
                int rings = cosmetic.id().equals("fire") || cosmetic.id().equals("rgb") ? 2 : 1;
                for (int ring = 0; ring < rings; ring++) {
                    double r = radius * (1 + ring * .23);
                    double y = height + (cosmetic.id().equals("aura") ? .91 : .23) + ring * .37;
                    for (int i = 0; i < sides; i++) {
                        double u = i / (double) sides;
                        double a = spin * (ring == 0 ? 1 : -1) + u * TURN;
                        double b = a + TURN / sides;
                        int edge = color(cosmetic, config, time, u, i % 3 == 0, config.opacity * .62f);
                        lines.add(new Line(Math.cos(a) * r, y, Math.sin(a) * r, Math.cos(b) * r, y, Math.sin(b) * r, config.size * .12f, edge));
                        if (sides == 6) sprites.add(new Sprite(Math.cos(a) * r, y + .29, Math.sin(a) * r,
                            config.size * 1.2f, (float) (spin + u * TURN), 16, color));
                    }
                }
            }
            case "crown" -> sprites.add(new Sprite(0, height + 2.19 + Math.sin(spin) * .11, 0,
                config.size * 3.1f, (float) Math.sin(spin) * .18f, cosmetic.glyph(), color));
            default -> { }
        }
    }

    private static int color(ParticleCosmetic cosmetic, ParticleSettings config, double time, double index, boolean accent, float opacity) {
        int rgb = config.chroma ? Color.HSBtoRGB((float) fract(time * .20 + index), .79f, 1)
            : config.color < 0 ? (accent ? cosmetic.accent() : cosmetic.color())
            : accent ? (config.color & 0xfefefe) / 2 + 0x7f7f7f : config.color;
        return Math.round(Math.clamp(opacity, 0, 1) * 255) << 24 | rgb & 0xffffff;
    }

    private static double noise(int value) { return fract(Math.sin(value * 127.1 + 41.7) * 43758.5453); }
    private static double fract(double value) { return value - Math.floor(value); }
    private ParticleEmitter() { }
}
