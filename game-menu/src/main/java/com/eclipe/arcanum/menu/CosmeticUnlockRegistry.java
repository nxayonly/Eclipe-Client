package com.eclipe.arcanum.menu;

import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

final class CosmeticUnlockRegistry {
    static final String WHITE = "particle-celestial-aura";
    static final String BLACK = "particle-shadow-aura";
    static final Set<String> IDS = Stream.concat(Stream.of(WHITE, BLACK, "particle-solar-flare", "particle-frost-bloom"),
        ShopCatalog.WEARABLES.stream().map(ShopCatalog.Wearable::id)).collect(Collectors.toUnmodifiableSet());

    static boolean sold(String id) { return id != null && IDS.contains(id); }
    static boolean exclusive(String id) { return WHITE.equals(id) || BLACK.equals(id); }
    static boolean exclusive(ParticleCosmetic p) { return p != null && exclusive(p.equipmentId()); }
    static boolean locked(String id) { return sold(id) && !CosmeticOwnershipManager.owns(id); }
    private CosmeticUnlockRegistry() { }
}
