package com.eclipe.arcanum.menu;

import com.google.gson.Gson;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

final class ParticleRegistry {
    private static final List<ParticleCosmetic> ALL = load();
    private static final Map<String, ParticleCosmetic> BY_ID = ALL.stream()
        .collect(Collectors.toUnmodifiableMap(ParticleCosmetic::equipmentId, Function.identity()));

    private record Entry(String id, String name, int rarity, int glyph, String color, String accent, String mode) {
        ParticleCosmetic cosmetic() {
            var animation = Arrays.stream(ParticleAnimation.values()).filter(value -> value.label.equals(mode)).findFirst().orElseThrow();
            return new ParticleCosmetic(id, name, rarity, glyph, Integer.parseInt(color.substring(1), 16),
                Integer.parseInt(accent.substring(1), 16), animation);
        }
    }

    private static List<ParticleCosmetic> load() {
        var input = Objects.requireNonNull(ParticleRegistry.class.getResourceAsStream("/assets/eclipe_menu/particle-cosmetics.json"));
        try (var reader = new InputStreamReader(input, StandardCharsets.UTF_8)) {
            return Arrays.stream(new Gson().fromJson(reader, Entry[].class)).map(Entry::cosmetic).toList();
        } catch (java.io.IOException e) {
            throw new IllegalStateException("Could not read the particle collection", e);
        }
    }

    static List<ParticleCosmetic> all() { return ALL; }
    static ParticleCosmetic find(String id) { return id == null ? null : BY_ID.get(id); }
    private ParticleRegistry() { }
}
