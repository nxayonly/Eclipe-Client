package com.eclipe.arcanum.menu;

enum ParticleAnimation {
    ORBIT("Orbit"), SPIRAL("Spiral"), DOUBLE_SPIRAL("Double Spiral"), FLOATING("Floating"),
    GROUND_RING("Ground Ring"), BODY_AURA("Body Aura"), MOVEMENT_TRAIL("Movement Trail"), PULSE("Pulse"),
    RISING("Rising Particles"), FALLING("Falling Particles");

    final String label;
    ParticleAnimation(String label) { this.label = label; }
}
