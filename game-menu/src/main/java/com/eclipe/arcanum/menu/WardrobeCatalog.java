package com.eclipe.arcanum.menu;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.core.ClientAsset;
import net.minecraft.resources.Identifier;

final class WardrobeCatalog {
    private static final Map<String, ClientAsset.Texture[]> ANIMATED_CAPES = Map.of(
        "cape-sung-jin-woo", createAnimatedFrames("capes/sung_jin_woo/frame_", 2, 93),
        "cape-arcane-pulse", createAnimatedFrames("capes/arcane_pulse/frame_", 3, 60),
        "cape-ghost", createAnimatedFrames("capes/ghost/frame_", 3, 92)
    );
    private static final int[] COLORS = {0xffac67f4, 0xffdec5ff, 0xff6b4d92, 0xffba759c, 0xffb78cff, 0xff99d9ff, 0xfff2bb68};
    static final List<Slot> SLOTS = List.of(
        new Slot("Capes", List.of()),
        new Slot("Wings", List.of()),
        new Slot("Accessories", List.of()),
        new Slot("Badges", List.of()),
        new Slot("Hats", "Lunar Halo", "Shadow Horns", "Wizard Hat", "Cat Ears", "Angel Halo"),
        new Slot("Crowns", "Void Crown", "Eclipse Crown"),
        new Slot("Particles", ParticleRegistry.all().stream()
            .map(particle -> new Item(particle.equipmentId(), particle.name(), particle.glyph(), 0xff000000 | particle.color(), null))
            .toList())
    );

    static final List<Extra> EXTRA = java.util.stream.Stream.concat(List.of(
        new Extra("Capes", new Item("cape-eclipe-eclipse", "Eclipe Arcanum Cape", 0, 0xffaf54ff,
            new ClientAsset.ResourceTexture(Identifier.fromNamespaceAndPath("eclipe_menu", "capes/cape-eclipe-eclipse")))),
        new Extra("Capes", new Item("cape-sung-jin-woo", "Sung Jin-Woo Cape", 8, 0xff7c3aed,
            ANIMATED_CAPES.get("cape-sung-jin-woo")[0])),
        new Extra("Capes", new Item("cape-arcane-pulse", "Arcane Pulse Cape", 9, 0xffa855f7,
            ANIMATED_CAPES.get("cape-arcane-pulse")[0])),
        new Extra("Capes", new Item("cape-ghost", "Ghost Cape", 10, 0xff93c5fd,
            ANIMATED_CAPES.get("cape-ghost")[0])),
        new Extra("Crowns", new Item("arcanum-crown", "Arcanum Crown", 2, 0xffd3a0ff, null)),
        new Extra("Hats", new Item("purple-halo", "Purple Halo", 5, 0xffba75ff, null)),
        new Extra("Hats", new Item("top-hat", "Top Hat", 6, 0xffffffff, null)),
        new Extra("Hats", new Item("black-hat", "Black Hat", 7, 0xffffffff, null))
    ).stream(), ShopCatalog.WEARABLES.stream().map(ShopCatalog.Wearable::entry)).toList();

    record Extra(String slot, Item item) { }

    static Item active(String slot) {
        return find(slot, MenuPreferences.get().equipment(slot));
    }

    static Item find(String slot, String equipped) {
        if (equipped == null || equipped.isEmpty()) return null;
        for (Extra extra : EXTRA) if (extra.slot.equals(slot) && extra.item.id().equals(equipped)) return extra.item;
        for (Slot category : SLOTS) {
            if (category.name().equals(slot)) {
                for (Item item : category.items()) if (item.id().equals(equipped)) return item;
                return null;
            }
        }
        return null;
    }

    static ClientAsset.Texture capeTexture(Item item) {
        if (item == null) return null;
        ClientAsset.Texture[] frames = ANIMATED_CAPES.get(item.id());
        if (frames != null) {
            int frame = (int) ((System.currentTimeMillis() / 55L) % frames.length);
            return frames[frame];
        }
        return item.cape();
    }

    private static ClientAsset.Texture[] createAnimatedFrames(String prefix, int digits, int count) {
        ClientAsset.Texture[] frames = new ClientAsset.Texture[count];
        String fmt = "%s%0" + digits + "d";
        for (int i = 0; i < count; i++) {
            frames[i] = new ClientAsset.ResourceTexture(Identifier.fromNamespaceAndPath("eclipe_menu", String.format(Locale.ROOT, fmt, prefix, i)));
        }
        return frames;
    }

    static int color(String value, int fallback) {
        if (value == null || !value.matches("#[0-9a-fA-F]{6}")) return fallback;
        return 0xff000000 | Integer.parseInt(value.substring(1), 16);
    }

    record Slot(String name, List<Item> items) {
        Slot(String name, String... labels) {
            this(name, Arrays.stream(labels).map(label -> create(labels, label)).toList());
        }

        private static Item create(String[] labels, String label) {
            int index = Arrays.asList(labels).indexOf(label);
            String id = label.toLowerCase(Locale.ROOT).replace(' ', '-');
            return new Item(id, label, index, COLORS[index], null);
        }
    }

    record Item(String id, String label, int index, int color, ClientAsset.Texture cape) { }
}
