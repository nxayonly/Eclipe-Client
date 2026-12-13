package com.eclipe.arcanum.menu;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.UnaryOperator;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.Options;
import net.minecraft.server.level.ParticleStatus;

enum PerformancePresets {
    BALANCED("Balanced", 10, 6, 120),
    MAX_FPS("Max FPS", 6, 5, Options.UNLIMITED_FRAMERATE_CUTOFF),
    LOW_SPEC("Low-spec", 4, 4, Options.UNLIMITED_FRAMERATE_CUTOFF);

    private static final Path BACKUP = FabricLoader.getInstance().getConfigDir()
        .resolve("eclipe-client").resolve("video-settings-backup.json");
    private static final String LOW_SPEC_ACTIVE = "lowSpec";
    private static final Set<String> LOW_SPEC_OPTIONS = Set.of("entityDistance", "chunkFade", "vignette", "mipmapLevels");
    private static boolean lowSpecActive = loadLowSpecState();

    final String label;
    private final int renderDistance;
    private final int simulationDistance;
    private final int frameLimit;

    PerformancePresets(String label, int renderDistance, int simulationDistance, int frameLimit) {
        this.label = label;
        this.renderDistance = renderDistance;
        this.simulationDistance = simulationDistance;
        this.frameLimit = frameLimit;
    }

    void apply(Options options) throws IOException {
        List<Change<?>> changes = changes(options);
        JsonObject snapshot = canRestore() ? readBackup() : capture(changes);
        List<Runnable> updates = prepareUpdates(snapshot, changes, false);
        boolean lowSpec = this == LOW_SPEC;
        snapshot.addProperty(LOW_SPEC_ACTIVE, lowSpec);
        ClientSettings.write(BACKUP, snapshot);
        lowSpecActive = lowSpec;
        update(options, updates);
    }

    static boolean canRestore() { return Files.isRegularFile(BACKUP); }
    static boolean lowSpecActive() { return lowSpecActive; }

    static void setFrameLimit(Options options, int limit) throws IOException {
        if (!canRestore()) ClientSettings.write(BACKUP, capture(BALANCED.changes(options)));
        options.framerateLimit().set(limit);
        options.save();
    }

    private static JsonObject capture(List<Change<?>> changes) throws IOException {
        JsonObject snapshot = new JsonObject();
        for (Change<?> change : changes) change.save(snapshot);
        return snapshot;
    }

    static void restore(Options options) throws IOException {
        update(options, prepareUpdates(readBackup(), BALANCED.changes(options), true));
        Files.delete(BACKUP);
        lowSpecActive = false;
    }

    private static boolean loadLowSpecState() {
        if (!canRestore()) return false;
        try {
            JsonElement lowSpec = readBackup().get(LOW_SPEC_ACTIVE);
            return lowSpec != null && lowSpec.isJsonPrimitive() && lowSpec.getAsBoolean();
        } catch (IOException e) {
            return false;
        }
    }

    private static JsonObject readBackup() throws IOException {
        try {
            if (Files.size(BACKUP) > 4096) throw new IOException("Video settings backup is too large");
            return JsonParser.parseString(Files.readString(BACKUP)).getAsJsonObject();
        } catch (JsonParseException | IllegalStateException e) {
            throw new IOException("Invalid video settings backup", e);
        }
    }

    private static List<Runnable> prepareUpdates(JsonObject snapshot, List<Change<?>> changes, boolean restore) throws IOException {
        List<Runnable> updates = new ArrayList<>();
        for (Change<?> change : changes) {
            // Older backups predate these options. Their current values are still the originals.
            if (!snapshot.has(change.name) && LOW_SPEC_OPTIONS.contains(change.name)) change.save(snapshot);
            updates.add(change.update(snapshot, restore));
        }
        return updates;
    }

    private static void update(Options options, List<Runnable> updates) {
        for (Runnable update : updates) update.run();
        options.save();
    }

    private List<Change<?>> changes(Options options) {
        boolean minimalEffects = this != BALANCED;
        boolean lowSpec = this == LOW_SPEC;
        return List.of(
            new Change<>("renderDistance", options.renderDistance(), original -> Math.min(original, renderDistance)),
            new Change<>("simulationDistance", options.simulationDistance(), original -> Math.min(original, simulationDistance)),
            new Change<>("vsync", options.enableVsync(), original -> false),
            new Change<>("fps", options.framerateLimit(), original -> frameLimit),
            new Change<>("clouds", options.cloudStatus(), original -> minimalEffects || original == CloudStatus.OFF ? CloudStatus.OFF : CloudStatus.FAST),
            new Change<>("particles", options.particles(), original -> minimalEffects || original == ParticleStatus.MINIMAL
                ? ParticleStatus.MINIMAL : ParticleStatus.DECREASED),
            new Change<>("biomeBlend", options.biomeBlendRadius(), original -> Math.min(original, minimalEffects ? 0 : 2)),
            new Change<>("weatherRadius", options.weatherRadius(), original -> Math.min(original, minimalEffects ? 3 : 5)),
            new Change<>("menuBlur", options.menuBackgroundBlurriness(), original -> Math.min(original, minimalEffects ? 0 : 2)),
            new Change<>("smoothLighting", options.ambientOcclusion(), original -> !minimalEffects && original),
            new Change<>("transparentLeaves", options.cutoutLeaves(), original -> !minimalEffects && original),
            new Change<>("entityDistance", options.entityDistanceScaling(), original -> lowSpec ? Math.min(original, .75) : original),
            new Change<>("chunkFade", options.chunkSectionFadeInTime(), original -> lowSpec ? 0 : original),
            new Change<>("vignette", options.vignette(), original -> !lowSpec && original),
            new Change<>("improvedTransparency", options.improvedTransparency(), original -> false),
            new Change<>("entityShadows", options.entityShadows(), original -> false),
            new Change<>("mipmapLevels", options.mipmapLevels(), original -> minimalEffects ? 0 : Math.min(original, 2))
        );
    }

    private record Change<T>(String name, OptionInstance<T> option, UnaryOperator<T> presetValue) {
        void save(JsonObject snapshot) throws IOException {
            snapshot.add(name, option.codec().encodeStart(JsonOps.INSTANCE, option.get())
                .getOrThrow(message -> new IOException(name + ": " + message)));
        }

        Runnable update(JsonObject snapshot, boolean restore) throws IOException {
            JsonElement encoded = snapshot.get(name);
            if (encoded == null) throw new IOException("Missing video setting " + name);
            T original = option.codec().parse(JsonOps.INSTANCE, encoded)
                .getOrThrow(message -> new IOException(name + ": " + message));
            T value = restore ? original : presetValue.apply(original);
            return () -> option.set(value);
        }
    }
}
