package com.eclipe.arcanum.menu;

final class ParticleSettings {
    enum Slider {
        SIZE("Size", .08f, .42f), AMOUNT("Amount", 8, 64), SPEED("Animation speed", .25f, 3),
        ROTATION("Rotation speed", 0, 3), RADIUS("Orbit radius", .35f, 2), LIFE("Lifetime", .3f, 4),
        OPACITY("Opacity", .1f, 1), GLOW("Glow intensity", 0, 1), VERTICAL("Vertical offset", -1, 1);

        final String label;
        final float min, max;
        Slider(String label, float min, float max) { this.label = label; this.min = min; this.max = max; }
    }

    int color = -1;
    boolean chroma;
    boolean trail;
    boolean firstPerson;
    boolean thirdPerson = true;
    ParticleAnimation animation;
    float size = .19f, amount = 30, speed = 1, rotation = 1, radius = .77f, life = 1.8f, opacity = .88f, glow = .46f, vertical;

    static ParticleSettings defaults(ParticleCosmetic cosmetic) {
        var config = new ParticleSettings();
        config.animation = cosmetic.animation();
        config.chroma = cosmetic.id().equals("rgb");
        return config;
    }

    ParticleSettings copy(ParticleCosmetic cosmetic) {
        ParticleSettings result = defaults(cosmetic);
        for (Slider slider : Slider.values()) {
            float value = get(slider);
            if (Float.isFinite(value)) result.set(slider, value);
        }
        result.color = color >= 0 && color <= 0xffffff ? color : -1;
        result.animation = animation == null ? cosmetic.animation() : animation;
        result.chroma = chroma;
        result.trail = trail;
        result.firstPerson = firstPerson;
        result.thirdPerson = thirdPerson;
        return result;
    }

    float get(Slider slider) {
        return switch (slider) {
            case SIZE -> size; case AMOUNT -> amount; case SPEED -> speed; case ROTATION -> rotation;
            case RADIUS -> radius; case LIFE -> life; case OPACITY -> opacity; case GLOW -> glow; case VERTICAL -> vertical;
        };
    }

    void set(Slider slider, float value) {
        value = Math.clamp(value, slider.min, slider.max);
        switch (slider) {
            case SIZE -> size = value;
            case AMOUNT -> amount = Math.round(value);
            case SPEED -> speed = value;
            case ROTATION -> rotation = value;
            case RADIUS -> radius = value;
            case LIFE -> life = value;
            case OPACITY -> opacity = value;
            case GLOW -> glow = value;
            case VERTICAL -> vertical = value;
        }
    }
}
