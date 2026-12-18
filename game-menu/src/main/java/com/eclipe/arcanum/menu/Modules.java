package com.eclipe.arcanum.menu;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import net.minecraft.network.chat.Component;

public final class Modules {
    public enum Category {
        HUD("HUD"), COMBAT("Combat"), VISUAL("Visual"),
        PERFORMANCE("Performance"), UTILITY("Utility");

        final String label;

        Category(String label) {
            this.label = label;
        }
    }

    public enum Feature {
        FPS("FPS Counter", Category.HUD, "Frames rendered per second."),
        CPS("CPS Counter", Category.HUD, "Physical mouse presses over the last second."),
        KEYS("Keystrokes", Category.HUD, "Show physical keyboard and mouse input with an editable key layout."),
        ARMOR("Armor Status", Category.HUD, "Show equipped armor and its remaining durability."),
        POSITION("Position HUD", Category.HUD, "Show coordinates, dimension, biome and facing."),
        PING("Ping Display", Category.HUD, "Read the latency reported in the server player list."),
        EFFECTS("Potion Effects", Category.HUD, "List current status effects and remaining duration."),
        DIRECTION("Direction HUD", Category.HUD, "Show the cardinal direction and yaw."),
        SPEED("Speedometer", Category.HUD, "Measure horizontal ground speed in blocks per second."),
        CLOCK("Clock", Category.HUD, "Show the local system time."),
        SESSION("Session Timer", Category.HUD, "Measure the time since joining the current world."),
        BIOME("Biome Display", Category.HUD, "Show the registered biome at the player’s position."),
        ITEM_COUNT("Item Counter", Category.HUD, "Count the selected item across the main inventory."),
        MEMORY("Memory Usage", Category.HUD, "Show used and maximum game JVM heap memory."),
        SERVER("Server Information", Category.HUD, "Show the current world or server name and player count."),
        INVENTORY("Inventory HUD", Category.HUD, "Show the 27 storage slots above the hotbar."),
        DAY("Day Counter", Category.HUD, "Show the day number from the world clock."),
        COMBO("Combo Counter", Category.HUD, "Count successive received damage confirmations against attacked targets."),

        CROSSHAIR("Custom Crosshair", Category.COMBAT, "Draw a configurable reticle in first person."),
        SHIELD("Shield Scale", Category.COMBAT, "Resize the first-person shield model."),
        LOW_FIRE("Low Fire", Category.COMBAT, "Lower the first-person fire overlay."),
        HIT_COLOR("Hit Color", Category.COMBAT, "Tint hurt entities with a custom color."),
        HIT_PARTICLES("Particle Multiplier", Category.COMBAT, "Increase the visual critical-hit particles within a bounded budget."),
        HITBOXES("Hitbox Display", Category.COMBAT, "Draw vanilla debug hitboxes in a local singleplayer world."),
        HURT_CAMERA("Hurt Camera", Category.COMBAT, "Adjust Minecraft’s damage camera tilt."),
        DAMAGE_TINT("Damage Tint", Category.COMBAT, "Draw a fading tinted vignette after taking damage."),
        VIEWMODEL("ViewModel", Category.COMBAT, "Adjust the position and scale of first-person held items."),

        MOTION_BLUR("Motion Blur", Category.VISUAL, "Blend recent world frames during camera movement."),
        FULLBRIGHT("Fullbright", Category.VISUAL, "Increase render gamma while the module is enabled."),
        ZOOM("Zoom", Category.VISUAL, "Narrow the first-person camera field of view."),
        SKIN_LAYERS("3D Skin Layers", Category.VISUAL, "Give the current player’s outer skin pixels depth."),
        ITEM_PHYSICS("Item Physics", Category.VISUAL, "Lay grounded dropped items flat and remove their floating bob."),
        BLOCK_OUTLINE("Block Outline", Category.VISUAL, "Recolor the targeted block outline."),
        FOG("Custom Fog", Category.VISUAL, "Tint terrain fog and adjust its start and end distances."),
        WEATHER("Weather Changer", Category.VISUAL, "Choose local rain or clear weather for rendering."),
        TIME("Time Changer", Category.VISUAL, "Override the local world’s rendered sky time."),
        GLINT("Custom Enchantment Glint", Category.VISUAL, "Tint the enchantment foil on rendered items."),
        LIGHTS("Dynamic Lights", Category.VISUAL, "Add render-only lighting around the active player’s held light source."),
        OLD_ANIMATIONS("Old Animations", Category.VISUAL, "Use the classic first-person swing pose."),
        PARTICLE_STYLE("Particle Customizer", Category.VISUAL, "Tint newly created local particles."),

        CULLING("Entity Culling", Category.PERFORMANCE, "Skip distant entities occluded by solid terrain."),
        DYNAMIC_FPS("Dynamic FPS", Category.PERFORMANCE, "Lower the frame cap after a configurable period of inactivity."),
        PARTICLE_OPT("Particle Optimization", Category.PERFORMANCE, "Skip creation of particles beyond a configurable camera distance."),
        BACKGROUND_FPS("Background FPS Limiter", Category.PERFORMANCE, "Limit rendering when Minecraft loses focus."),
        ENTITY_DISTANCE("Entity Render Distance", Category.PERFORMANCE, "Cap entity drawing distance independently of terrain distance."),
        PARTICLE_LIMIT("Particle Limiter", Category.PERFORMANCE, "Limit how many particles can be created in a client tick."),

        SPRINT("Toggle Sprint", Category.UTILITY, "Use the vanilla sprint key in toggle mode."),
        SNEAK("Toggle Sneak", Category.UTILITY, "Use the vanilla sneak key in toggle mode."),
        TIMESTAMPS("Chat Timestamps", Category.UTILITY, "Prefix locally displayed chat messages with the time."),
        SCREENSHOTS("Screenshot Manager", Category.UTILITY, "Capture a screenshot or browse the instance’s screenshots."),
        WAYPOINTS("Waypoints", Category.UTILITY, "Save local coordinates and show direction and distance in the same world."),
        FRIENDS("Friend List", Category.UTILITY, "Keep a local friend list and see who is on the current server."),
        DISCORD("Discord Rich Presence", Category.UTILITY, "Share that you are playing Eclipe with the local Discord desktop app."),
        NOTIFICATIONS("Client Notifications", Category.UTILITY, "Show Eclipe module changes and local warnings in game."),
        INVENTORY_SCALE("Inventory Scale Fix", Category.UTILITY, "Set a separate GUI scale for inventory, crafting, and container screens.");

        final String title;
        final Category category;
        final String description;
        private final String id;

        Feature(String title, Category category, String description) {
            this.title = title;
            this.category = category;
            this.description = description;
            this.id = name().toLowerCase(Locale.ROOT);
        }

        String id() { return id; }
        boolean hud() { return category == Category.HUD; }
    }

    private static final List<Feature> CATALOG = List.of(Feature.values());

    static List<Feature> catalog() { return CATALOG; }

    static List<Feature> find(String section, String query) {
        String term = query.strip().toLowerCase(Locale.ROOT);
        return CATALOG.stream().filter(feature -> switch (section) {
            case "All" -> true;
            case "Favorites" -> ClientSettings.module(feature).favorite;
            default -> feature.category.label.equals(section);
        }).filter(feature -> (feature.title + " " + feature.description).toLowerCase(Locale.ROOT).contains(term)).toList();
    }

    public static boolean enabled(Feature feature) { return ClientSettings.module(feature).enabled; }

    static void toggle(Feature feature) {
        var settings = ClientSettings.module(feature);
        settings.enabled = !settings.enabled;
        ClientSettings.save();
        GameplayClient.notify(Component.literal(feature.title + (settings.enabled ? " enabled" : " disabled")));
    }

    static String count() {
        return CATALOG.stream().filter(Modules::enabled).count() + " / " + CATALOG.size();
    }

    static void keyPressed(int key) {
        CATALOG.stream().filter(feature -> ClientSettings.module(feature).key == key).forEach(Modules::toggle);
    }

    static String keyLabel(int code) {
        if (code == -1) return "Bind";
        if (code <= -100) return com.mojang.blaze3d.platform.InputConstants.Type.MOUSE.getOrCreate(-100 - code).getDisplayName().getString();
        return com.mojang.blaze3d.platform.InputConstants.Type.KEYSYM.getOrCreate(code).getDisplayName().getString();
    }

    static void bind(Feature target, int code) {
        if (code != -1 && GameplayClient.isHubKey(code)) {
            GameplayClient.notify(Component.literal("That key opens the Client Hub"));
            return;
        }
        if (code != -1) Arrays.stream(Feature.values()).filter(feature -> feature != target && ClientSettings.module(feature).key == code)
            .forEach(feature -> ClientSettings.module(feature).key = -1);
        ClientSettings.module(target).key = code;
        ClientSettings.save();
    }

    private Modules() { }
}
