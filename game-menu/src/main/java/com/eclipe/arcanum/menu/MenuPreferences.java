package com.eclipe.arcanum.menu;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import org.slf4j.Logger;

final class MenuPreferences {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final MenuPreferences INSTANCE = new MenuPreferences();
    private final Path path = FabricLoader.getInstance().getConfigDir().resolve("eclipe-arcanum-menu.json");
    final Profile profile = readProfile();
    final Options options = read(path, Options.class, new Options());
    private final Map<String, ParticleSettings> particleDefaults = new HashMap<>();

    private MenuPreferences() {
        if (options.receipts == null) options.receipts = new HashMap<>();
        if (options.particlesByAccount == null) options.particlesByAccount = new HashMap<>();
        if (options.auras == null) options.auras = new HashMap<>();
        if (options.particleSettings == null) options.particleSettings = new HashMap<>();
        for (var cosmetic : ParticleRegistry.all()) {
            particleDefaults.put(cosmetic.equipmentId(), ParticleSettings.defaults(cosmetic));
            options.particleSettings.computeIfPresent(cosmetic.equipmentId(), (id, settings) -> settings.copy(cosmetic));
        }
    }

    static MenuPreferences get() {
        return INSTANCE;
    }

    boolean motion() {
        return options.motion == null ? profile.motion : options.motion;
    }

    float animationSpeed() {
        return Math.clamp(profile.animationIntensity, 0.2f, 2f);
    }

    String equipment(String slot) {
        if (slot.equals("Particles")) {
            String item = options.particlesByAccount.get(CosmeticOwnershipManager.account());
            if (item != null) return CosmeticUnlockRegistry.locked(item) ? "" : item;
            String original = originalEquipment(slot);
            return CosmeticUnlockRegistry.sold(original) ? "" : original;
        }
        String item = originalEquipment(slot);
        return CosmeticUnlockRegistry.locked(item) ? "" : item;
    }

    private String originalEquipment(String slot) {
        if (options.equipped != null && options.equipped.containsKey(slot)) {
            return options.equipped.get(slot);
        }
        return profile.equipped == null ? null : profile.equipped.get(slot);
    }

    boolean equip(String slot, String item) {
        if (CosmeticUnlockRegistry.locked(item)) return false;
        if (CosmeticUnlockRegistry.sold(item) && WardrobeCatalog.find(slot, item) == null) return false;
        if (slot.equals("Particles")) return saveEquipment(options.equipped, item);
        Map<String, String> previous = options.equipped;
        options.equipped = previous == null ? new HashMap<>() : new HashMap<>(previous);
        options.equipped.put(slot, item);
        if (!item.isEmpty() && (slot.equals("Hats") || slot.equals("Crowns"))) {
            options.equipped.put(slot.equals("Hats") ? "Crowns" : "Hats", "");
        }
        if (save()) return true;
        options.equipped = previous;
        return false;
    }

    ParticleSettings particleSettings(ParticleCosmetic cosmetic) {
        return options.particleSettings.getOrDefault(cosmetic.equipmentId(), particleDefaults.get(cosmetic.equipmentId()));
    }

    boolean saveParticleSettings(ParticleCosmetic cosmetic, ParticleSettings config) {
        String key = cosmetic.equipmentId();
        var previous = options.particleSettings.put(key, config.copy(cosmetic));
        if (save()) return true;
        if (previous == null) options.particleSettings.remove(key);
        else options.particleSettings.put(key, previous);
        return false;
    }

    AuraSettings aura(ParticleCosmetic cosmetic) {
        String key = CosmeticOwnershipManager.account() + "/" + cosmetic.equipmentId();
        return options.auras.computeIfAbsent(key, ignored -> new AuraSettings());
    }

    private boolean saveEquipment(Map<String, String> equipment, String particle) {
        String account = CosmeticOwnershipManager.account();
        String previousParticle = options.particlesByAccount.remove(account);
        if (particle != null) options.particlesByAccount.put(account, particle);
        var previous = options.equipped;
        options.equipped = equipment;
        if (save()) return true;
        options.equipped = previous;
        options.particlesByAccount.remove(account);
        if (previousParticle != null) options.particlesByAccount.put(account, previousParticle);
        return false;
    }

    boolean resetEquipment() {
        return saveEquipment(null, null);
    }

    boolean clearEquipment() {
        var cleared = new HashMap<String, String>();
        for (var slot : WardrobeCatalog.SLOTS) cleared.put(slot.name(), "");
        return saveEquipment(cleared, "");
    }

    boolean save() {
        Path temp = null;
        try {
            Files.createDirectories(path.getParent());
            temp = Files.createTempFile(path.getParent(), "eclipe-menu-", ".tmp");
            Files.writeString(temp, GSON.toJson(options));
            try {
                Files.move(temp, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING);
            }
            return true;
        } catch (IOException e) {
            LOGGER.warn("Could not save Eclipe menu preferences", e);
            return false;
        } finally {
            if (temp != null) {
                try {
                    Files.deleteIfExists(temp);
                } catch (IOException e) {
                    LOGGER.debug("Could not remove Eclipe menu temporary file", e);
                }
            }
        }
    }

    private static Profile readProfile() {
        Profile defaults = new Profile();
        String file = System.getProperty("eclipe.menu.profile");
        if (file == null) return defaults;
        Profile parsed = read(Path.of(file), Profile.class, defaults);
        String playerId = Minecraft.getInstance().getUser().getProfileId().toString().replace("-", "");
        return playerId.equalsIgnoreCase(parsed.playerId) ? parsed : defaults;
    }

    private static <T> T read(Path path, Class<T> type, T fallback) {
        if (!Files.isRegularFile(path)) return fallback;
        try (var reader = Files.newBufferedReader(path)) {
            T value = GSON.fromJson(reader, type);
            return value == null ? fallback : value;
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("Could not read Eclipe menu file {}", path.getFileName(), e);
            return fallback;
        }
    }

    static final class Options {
        Boolean motion;
        boolean particles = true;
        boolean mouseLook = true;
        boolean originalBackdrop;
        String cosmeticsUrl;
        Map<String, String> equipped;
        Map<String, ParticleSettings> particleSettings = new HashMap<>();
        Map<String, String> particlesByAccount = new HashMap<>();
        Map<String, RedemptionResult> receipts = new HashMap<>();
        Map<String, AuraSettings> auras = new HashMap<>();
    }

    static final class Profile {
        String playerId;
        String localSkin;
        String skinUrl;
        String capeUrl;
        String model;
        boolean offline;
        boolean motion = true;
        boolean lowPerformance;
        float animationIntensity = 1f;
        String color;
        String particleColor;
        Map<String, String> equipped;
    }
}
