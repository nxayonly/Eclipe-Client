package com.eclipe.arcanum.menu;

import com.google.gson.JsonObject;
import java.util.Locale;

final class ParticleSettings {
    enum Slider {
        SIZE("Size", .08f, .42f), AMOUNT("Amount", 8, 64), SPEED("Animation speed", .25f, 3),
        ROTATION("Rotation speed", 0, 3), RADIUS("Orbit radius", .35f, 2), LIFE("Lifetime", .3f, 4),
        OPACITY("Opacity", .1f, 1), GLOW("Glow intensity", 0, 1), VERTICAL("Vertical offset", -1, 1);

        final String label;
        final float min, max;
        Slider(String label, float min, float max) { this.label = label; this.min = min; this.max = max; }
        String syncKey() { return name().toLowerCase(Locale.ROOT); }
    }

    int color = -1;
    boolean chroma;
    boolean trail;
    boolean firstPerson;
    boolean thirdPerson = true;
    ParticleAnimation animation;
    float size = .19f, amount = 30, speed = 1, rotation = 1, radius = .77f, life = 1.8f, opacity = 1f, glow = .46f, vertical;

    static ParticleSettings defaults(ParticleCosmetic cosmetic) {
        var config = new ParticleSettings();
        config.animation = cosmetic.animation();
        config.chroma = cosmetic.id().equals("rgb");
        return config;
    }

    JsonObject appearance() {
        var appearance = new JsonObject();
        appearance.addProperty("color", color);
        appearance.addProperty("chroma", chroma);
        appearance.addProperty("trail", trail);
        appearance.addProperty("animation", animation.name());
        for (Slider slider : Slider.values()) appearance.addProperty(slider.syncKey(), get(slider));
        return appearance;
    }

    static ParticleSettings remoteAppearance(ParticleCosmetic cosmetic, JsonObject appearance) {
        var config = defaults(cosmetic);
        if (appearance == null) return config;
        for (Slider slider : Slider.values()) {
            var value = appearance.get(slider.syncKey());
            if (value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber()
                && Float.isFinite(value.getAsFloat())) config.set(slider, value.getAsFloat());
        }
        var color = appearance.get("color");
        if (color != null && color.isJsonPrimitive() && color.getAsJsonPrimitive().isNumber() && color.getAsDouble() == color.getAsInt()
            && color.getAsInt() >= 0 && color.getAsInt() <= 0xffffff) config.color = color.getAsInt();
        var chroma = appearance.get("chroma");
        if (chroma != null && chroma.isJsonPrimitive() && chroma.getAsJsonPrimitive().isBoolean()) config.chroma = chroma.getAsBoolean();
        var trail = appearance.get("trail");
        if (trail != null && trail.isJsonPrimitive() && trail.getAsJsonPrimitive().isBoolean()) config.trail = trail.getAsBoolean();
        var animation = appearance.get("animation");
        if (animation != null && animation.isJsonPrimitive() && animation.getAsJsonPrimitive().isString()) {
            for (ParticleAnimation mode : ParticleAnimation.values()) {
                if (mode.name().equals(animation.getAsString())) config.animation = mode;
            }
        }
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
