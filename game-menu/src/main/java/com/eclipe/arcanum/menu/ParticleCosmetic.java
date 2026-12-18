package com.eclipe.arcanum.menu;

record ParticleCosmetic(String id, String name, int rarity, int glyph, int color, int accent, ParticleAnimation animation) {
    String equipmentId() { return "particle-" + id; }
}
