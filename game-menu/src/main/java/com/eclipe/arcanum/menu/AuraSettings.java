package com.eclipe.arcanum.menu;

import java.util.EnumMap;
import java.util.Map;

final class AuraSettings {
    enum Quality {
        Low(32, 32), Medium(48, 55), High(72, 80), Ultra(96, 100);
        final int segments, limit;
        Quality(int segments, int limit) { this.segments = segments; this.limit = limit; }
    }

    enum Value {
        SIZE("Aura size", .6, 1.6, 1), AMOUNT("Particle amount", .1, 2, 1),
        SPRITE("Particle size", .4, 2, 1), SPEED("Animation speed", .1, 3, 1),
        ROTATION("Rotation speed", 0, 180, 45), ORBIT("Orbit radius", .55, 2, 1.2),
        HEIGHT("Effect height", 1.5, 4, 2.8), WIDTH("Ribbon width", .05, .5, .145),
        LENGTH("Ribbon length", .25, 1.5, 1), HALO("Halo size", .3, 1.2, .65),
        OFFSET("Halo height", .1, 1, .35), CIRCLE("Ground circle size", .55, 2, 1.3),
        GLOW("Glow intensity", 0, 1, .55), SMOKE("Smoke density", 0, 2, 1),
        OPACITY("Opacity", .05, 1, .95), TRAIL("Trail length", 1, 16, 9),
        STRANDS("Ribbons", 1, 5, 3), TURNS("Spiral turns", .5, 3, 2),
        STARS("Stars", 0, 48, 24), FEATHERS("Feathers", 0, 24, 12),
        BEAMS("Light beams", 0, 16, 8), LIMIT("Sprite limit", 1, 100, 100),
        LIFE_MIN("Min lifetime", .5, 4, 1.5), LIFE_MAX("Max lifetime", 1, 6, 4);

        final String label;
        final double min, max, initial;
        Value(String label, double min, double max, double initial) {
            this.label = label; this.min = min; this.max = max; this.initial = initial;
        }
    }

    enum Feature {
        HALO("Halo"), RIBBONS("Energy ribbons"), STARS("Floating stars"), FEATHERS("Feathers"),
        SMOKE("Smoke"), CIRCLE("Ground magic circle"), BEAMS("Vertical light beams"),
        TRAIL("Movement trail"), FIRST("First-person visibility"), THIRD("Third-person visibility");
        final String label;
        Feature(String label) { this.label = label; }
    }

    Quality quality = Quality.High;
    private Map<Value, Double> values = new EnumMap<>(Value.class);
    private Map<Feature, Boolean> switches = new EnumMap<>(Feature.class);

    double get(Value key) {
        Double raw = values == null ? null : values.get(key);
        return raw == null || !Double.isFinite(raw) ? key.initial : Math.clamp(raw, key.min, key.max);
    }
    int count(Value key) { return (int) Math.round(get(key)); }
    void set(Value key, double value) {
        if (values == null) values = new EnumMap<>(Value.class);
        values.put(key, value);
    }
    boolean on(Feature key) {
        Boolean raw = switches == null ? null : switches.get(key);
        return raw == null ? key != Feature.FIRST : raw;
    }
    void toggle(Feature key) {
        if (switches == null) switches = new EnumMap<>(Feature.class);
        switches.put(key, !on(key));
    }
    Quality quality() { return quality == null ? Quality.High : quality; }
    void reset() {
        values = new EnumMap<>(Value.class);
        switches = new EnumMap<>(Feature.class);
        quality = Quality.High;
    }
}
