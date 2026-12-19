package com.eclipe.arcanum.menu;

import com.eclipe.arcanum.menu.WardrobeCatalog.Extra;
import com.eclipe.arcanum.menu.WardrobeCatalog.Item;
import com.google.gson.Gson;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.core.ClientAsset;
import net.minecraft.resources.Identifier;

final class ShopCatalog {
    record Wearable(String slot, String id, String name, String tint) {
        Extra entry() {
            var cape = slot.equals("Capes")
                ? new ClientAsset.ResourceTexture(Identifier.fromNamespaceAndPath("eclipe_menu", "capes/" + id)) : null;
            return new Extra(slot, new Item(id, name, 0, WardrobeCatalog.color(tint, 0xffffffff), cape));
        }
    }

    static final List<Wearable> WEARABLES = read();
    static final List<String> CATEGORIES = List.of("All", "Capes", "Wings", "Hats", "Accessories", "Particles", "Badges");

    private static List<Wearable> read() {
        var input = ShopCatalog.class.getResourceAsStream("/assets/eclipe_menu/shop-wearables.json");
        try (var reader = new InputStreamReader(Objects.requireNonNull(input), StandardCharsets.UTF_8)) {
            return List.of(new Gson().fromJson(reader, Wearable[].class));
        } catch (IOException error) {
            throw new IllegalStateException("Could not read shop wearables", error);
        }
    }

    static List<Extra> offers(String category) {
        var particles = ParticleRegistry.all().stream().filter(p -> CosmeticUnlockRegistry.sold(p.equipmentId()))
            .map(p -> new Extra("Particles", WardrobeCatalog.find("Particles", p.equipmentId())));
        return Stream.concat(WEARABLES.stream().map(Wearable::entry), particles)
            .filter(entry -> category.equals("All") || category.equals(entry.slot())).toList();
    }

    static boolean wearable(String id) {
        return WEARABLES.stream().anyMatch(entry -> entry.id().equals(id));
    }

    static void icon(GuiGraphics g, Item item, int cx, int cy, int size) {
        g.blit(RenderPipelines.GUI_TEXTURED, MenuArt.texture("shop/" + item.id()), cx - size / 2, cy - size / 2,
            0, 0, size, size, 32, 32, 32, 32, 0xffffffff);
    }

    private ShopCatalog() {}
}
