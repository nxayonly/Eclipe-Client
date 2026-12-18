package com.eclipe.arcanum.menu;

import com.eclipe.arcanum.menu.Modules.Feature;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

public final class GameplayEffects {
    private static int screenshotTicks;
    private static long lastArmorWarning;
    private static volatile LocalLight light;

    static void captureScreenshot() { screenshotTicks = 3; }

    static void captureScreenshotSafe(Minecraft client) {
        client.execute(() -> {
            if (client.level == null) return;
            try {
                Screenshot.grab(client.gameDirectory, client.getMainRenderTarget(),
                    message -> client.execute(() -> client.gui.getChat().addMessage(message)));
            } catch (Throwable t) {
                com.mojang.logging.LogUtils.getLogger().warn("Screenshot capture failed", t);
                GameplayClient.notify(Component.literal("Screenshot failed: " + t.getClass().getSimpleName()));
            }
        });
    }

    static void tick(Minecraft client) {
        var player = client.player;
        var level = client.level;
        if (player == null || level == null) return;
        if (screenshotTicks > 0 && --screenshotTicks == 0) {
            captureScreenshotSafe(client);
        }
        if (player.tickCount % 5 == 0) {
            boolean lightsEnabled = !PerformancePresets.lowSpecActive() && Modules.enabled(Feature.LIGHTS);
            int strength = lightsEnabled ? (player.isOnFire() ? 15 : Math.max(emission(player.getMainHandItem()), emission(player.getOffhandItem()))) : 0;
            var next = strength == 0 ? null : new LocalLight(player.getX(), player.getEyeY(), player.getZ(), strength,
                ClientSettings.integer(Feature.LIGHTS, "radius"));
            if (lightChanged(light, next)) {
                LocalLight previous = light;
                light = next;
                markLightSections(client, previous, next);
            }
            if (!client.options.getCameraType().isFirstPerson()) {
                boolean particles = WardrobeCatalog.active("Particles") != null;
                boolean aura = WardrobeCatalog.active("Auras") != null;
                if (particles || aura) {
                    var item = WardrobeCatalog.active(aura ? "Auras" : "Particles");
                    double phase = player.tickCount * .19;
                    level.addParticle(new DustParticleOptions(CosmeticsManager.color(item), .70f), player.getX() + Math.cos(phase) * .65,
                        player.getY() + (aura ? .30 : 1.08), player.getZ() + Math.sin(phase) * .65, 0, .025, 0);
                }
            }
        }
        if (player.tickCount % 40 == 0 && Modules.enabled(Feature.ARMOR) && ClientSettings.flag(Feature.ARMOR, "warning")
            && net.minecraft.util.Util.getMillis() - lastArmorWarning > 60_000) {
            for (EquipmentSlot slot : EquipmentSlot.values()) {
                if (!slot.isArmor()) continue;
                ItemStack armor = player.getItemBySlot(slot);
                if (armor.isDamageableItem() && armor.getMaxDamage() - armor.getDamageValue() <= armor.getMaxDamage() * .15) {
                    lastArmorWarning = net.minecraft.util.Util.getMillis();
                    GameplayClient.notify(Component.literal(armor.getHoverName().getString() + " has low durability"));
                    break;
                }
            }
        }
    }

    private static int emission(ItemStack stack) {
        return stack.getItem() instanceof BlockItem item ? item.getBlock().defaultBlockState().getLightEmission() : 0;
    }

    public static int heldLight(double x, double y, double z) {
        LocalLight current = light;
        if (current == null) return 0;
        double squared = Mth.lengthSquared(x - current.x, y - current.y, z - current.z);
        if (squared >= current.radius * current.radius) return 0;
        return Math.max(0, current.strength - (int) Math.ceil(Math.sqrt(squared) * 15 / current.radius));
    }

    static void clearLight() { light = null; }

    private static boolean lightChanged(LocalLight old, LocalLight next) {
        if (old == null || next == null) return old != next;
        return old.strength != next.strength || old.radius != next.radius || Mth.lengthSquared(old.x - next.x, old.y - next.y, old.z - next.z) > 1.2;
    }

    private static void markLightSections(Minecraft client, LocalLight old, LocalLight next) {
        var sections = new java.util.HashSet<net.minecraft.core.SectionPos>();
        collectSections(old, sections);
        collectSections(next, sections);
        for (var section : sections) client.levelRenderer.setSectionDirty(section.x(), section.y(), section.z());
    }

    private static void collectSections(LocalLight sample, java.util.Set<net.minecraft.core.SectionPos> sections) {
        if (sample == null) return;
        int r = sample.radius + 1;
        for (int x = Mth.floor(sample.x - r) >> 4; x <= Mth.floor(sample.x + r) >> 4; x++) {
            for (int y = Mth.floor(sample.y - r) >> 4; y <= Mth.floor(sample.y + r) >> 4; y++) {
                for (int z = Mth.floor(sample.z - r) >> 4; z <= Mth.floor(sample.z + r) >> 4; z++) sections.add(net.minecraft.core.SectionPos.of(x, y, z));
            }
        }
    }

    public interface GroundItem {
        boolean eclipe$grounded();
        void eclipe$setGrounded(boolean grounded);
    }

    public record EntityOcclusion(Vec3 camera, Vec3 entity, long tick, boolean hidden) { }

    private record LocalLight(double x, double y, double z, int strength, int radius) { }

    public static boolean crosshair(Minecraft client, GuiGraphics graphics) {
        if (!Modules.enabled(Feature.CROSSHAIR) || client.player == null || client.player.isSpectator()
            || !client.options.getCameraType().isFirstPerson() || client.getDebugOverlay().showDebugScreen()) return false;
        var feature = Feature.CROSSHAIR;
        int x = graphics.guiWidth() / 2, y = graphics.guiHeight() / 2;
        int length = ClientSettings.integer(feature, "length"), gap = ClientSettings.integer(feature, "gap");
        int thickness = ClientSettings.integer(feature, "thickness");
        int xBar = x - thickness / 2, yBar = y - thickness / 2;
        int color = ClientSettings.color(feature, "color");
        graphics.fill(xBar, y - gap - length, xBar + thickness, y - gap, color);
        graphics.fill(xBar, y + gap + 1, xBar + thickness, y + gap + length + 1, color);
        graphics.fill(x - gap - length, yBar, x - gap, yBar + thickness, color);
        graphics.fill(x + gap + 1, yBar, x + gap + length + 1, yBar + thickness, color);
        if (ClientSettings.flag(feature, "dot")) graphics.fill(xBar, yBar, xBar + thickness, yBar + thickness, color);
        return true;
    }

    static void renderHud(GuiGraphics graphics) {
        Minecraft client = Minecraft.getInstance();
        var player = client.player;
        if (player == null || client.level == null) return;
        if (Modules.enabled(Feature.DAMAGE_TINT) && player.hurtTime > 0) {
            float strength = player.hurtTime / 10f * ClientSettings.number(Feature.DAMAGE_TINT, "opacity");
            int color = ClientSettings.color(Feature.DAMAGE_TINT, "color");
            int solid = MenuArt.opacity(color, strength), clear = MenuArt.opacity(color, 0f);
            int width = graphics.guiWidth(), height = graphics.guiHeight();
            graphics.fillGradient(0, 0, width, height / 7, solid, clear);
            graphics.fillGradient(0, height - height / 7, width, height, clear, solid);
        }
        if (Modules.enabled(Feature.WAYPOINTS) && !ClientSettings.data().waypoints.isEmpty()) {
            String world = worldKey(client);
            String dimension = client.level.dimension().identifier().toString();
            List<ClientSettings.Waypoint> points = ClientSettings.data().waypoints.stream()
                .filter(point -> point.world().equals(world) && point.dimension().equals(dimension))
                .sorted(Comparator.comparingDouble(point -> player.distanceToSqr(point.x(), point.y(), point.z()))).limit(6).toList();
            for (int i = 0; i < points.size(); i++) {
                var point = points.get(i);
                double relative = Math.toDegrees(Math.atan2(point.z() - player.getZ(), point.x() - player.getX())) - 90 - player.getYRot();
                float bearing = Mth.wrapDegrees((float) relative);
                int offset = Math.round(Math.clamp(bearing, -95, 95) / 100 * (graphics.guiWidth() / 4f));
                int x = graphics.guiWidth() / 2 + offset;
                int y = 7 + i * 12;
                String label = point.name() + "  " + (int) Math.sqrt(player.distanceToSqr(point.x(), point.y(), point.z())) + "m";
                int half = client.font.width(label) / 2 + 4;
                graphics.fill(x - half, y - 1, x + half, y + 10, 0xac121019);
                GameplayUi.centered(graphics, label, x, y, 0xffd6acff);
            }
        }
    }

    static String worldKey(Minecraft client) {
        if (client.getCurrentServer() != null) return "server/" + client.getCurrentServer().ip;
        if (client.getSingleplayerServer() != null) return "world/" + client.getSingleplayerServer().getServerDirectory().toAbsolutePath().normalize();
        return "local";
    }

    private GameplayEffects() { }
}
