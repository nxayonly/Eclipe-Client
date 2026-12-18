package com.eclipe.arcanum.menu;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.client.Minecraft;
import org.slf4j.Logger;

final class RemoteCosmetics {
    private static final String DEFAULT_URL = "https://eclipe-cosmetics-sync.eclipeclient.workers.dev";
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Gson GSON = new Gson();
    private static final long CACHE_TTL_MS = 30_000L;
    private static final long RETRY_MS = 10_000L;
    private static final long SYNC_INTERVAL_MS = 30 * 60_000L;
    private static final HttpClient HTTP = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(5))
        .build();
    private static final ScheduledExecutorService EXECUTOR = Executors.newScheduledThreadPool(2, r -> {
        Thread t = new Thread(r, "eclipe-cosmetics-sync");
        t.setDaemon(true);
        return t;
    });
    private static final Map<Lookup, CachedProfile> CACHE = new ConcurrentHashMap<>();
    private static final Set<Lookup> PENDING = ConcurrentHashMap.newKeySet();
    private static final AtomicBoolean FLUSH_SCHEDULED = new AtomicBoolean(false);

    // Upload bookkeeping belongs to the Minecraft client thread.
    private static Upload upload;
    private static Publication lastPublished;
    private static long lastPublishedAt;
    private static long nextUploadAt;
    private static long nextTickAt;

    private record Publication(String base, String uuid, Map<String, String> equipped, String color) { }
    private record Upload(Publication publication, CompletableFuture<Boolean> result) { }
    private record Lookup(String base, String uuid) { }
    private record CachedProfile(CosmeticsManager.RemoteProfile profile, long refreshAt) { }

    static String endpoint() {
        String prop = System.getProperty("eclipe.cosmeticsUrl", "").trim();
        if (!prop.isEmpty()) return stripTrailingSlash(prop);
        String env = System.getenv("ECLIPE_COSMETICS_URL");
        if (env != null && !env.trim().isEmpty()) return stripTrailingSlash(env.trim());
        String pref = MenuPreferences.get().options.cosmeticsUrl;
        if (pref != null && !pref.trim().isEmpty()) return stripTrailingSlash(pref.trim());
        return DEFAULT_URL;
    }

    private static String stripTrailingSlash(String url) {
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }

    private static String normalize(UUID uuid) {
        return uuid.toString().replace("-", "").toLowerCase(Locale.ROOT);
    }

    static void tick(Minecraft client) {
        long now = System.currentTimeMillis();
        if (now < nextTickAt) return;
        nextTickAt = now + 1_000L;
        if (upload != null) {
            if (!upload.result().isDone()) return;
            if (upload.result().getNow(false)) {
                lastPublished = upload.publication();
                lastPublishedAt = now;
                nextUploadAt = now + 1_000L;
            } else {
                nextUploadAt = now + RETRY_MS;
            }
            upload = null;
        }

        var connection = client.getConnection();
        if (now < nextUploadAt || client.player == null || client.level == null || connection == null) return;
        // Some servers list the local player under a different UUID from the launch profile.
        var listed = connection.getPlayerInfo(connection.getLocalGameProfile().name());
        UUID uuid = listed == null ? client.player.getUUID() : listed.getProfile().id();
        String color = MenuPreferences.get().profile.color;
        Publication desired = new Publication(endpoint(), normalize(uuid), currentEquipped(), color == null ? "" : color);
        if (desired.equals(lastPublished) && now - lastPublishedAt < SYNC_INTERVAL_MS) return;

        upload = new Upload(desired, CompletableFuture.supplyAsync(() -> postCosmetics(desired), EXECUTOR));
    }

    static CosmeticsManager.RemoteProfile lookup(UUID uuid) {
        if (uuid == null) return null;
        Lookup key = new Lookup(endpoint(), normalize(uuid));
        CachedProfile cached = CACHE.get(key);
        if ((cached == null || System.currentTimeMillis() >= cached.refreshAt()) && PENDING.add(key)) scheduleFlush();
        return cached == null ? null : cached.profile();
    }

    private static void scheduleFlush() {
        if (FLUSH_SCHEDULED.compareAndSet(false, true)) {
            EXECUTOR.schedule(() -> {
                try {
                    flushBatch();
                } finally {
                    FLUSH_SCHEDULED.set(false);
                    if (!PENDING.isEmpty()) scheduleFlush();
                }
            }, 250, TimeUnit.MILLISECONDS);
        }
    }

    private static void flushBatch() {
        Lookup first = PENDING.stream().findFirst().orElse(null);
        if (first == null) return;
        List<Lookup> batch = PENDING.stream().filter(key -> key.base().equals(first.base())).limit(32).toList();
        try {
            String joined = String.join(",", batch.stream().map(Lookup::uuid).toList());
            String query = URLEncoder.encode(joined, StandardCharsets.UTF_8);
            HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(first.base() + "/cosmetics?uuids=" + query))
                .timeout(Duration.ofSeconds(6))
                .GET()
                .build();
            HttpResponse<String> response = HTTP.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() / 100 != 2) {
                throw new IOException("Cosmetics lookup returned HTTP " + response.statusCode());
            }
            JsonObject players = JsonParser.parseString(response.body()).getAsJsonObject().getAsJsonObject("players");
            if (players == null) throw new IOException("Missing players in cosmetics response");
            long now = System.currentTimeMillis();
            for (Lookup key : batch) {
                JsonElement entry = players.get(key.uuid());
                CosmeticsManager.RemoteProfile parsed = entry != null && entry.isJsonObject()
                    ? parseProfile(entry.getAsJsonObject()) : null;
                CACHE.put(key, new CachedProfile(parsed, now + (parsed == null ? RETRY_MS : CACHE_TTL_MS)));
            }
        } catch (Exception e) {
            LOGGER.debug("Remote cosmetics fetch failed", e);
            long retryAt = System.currentTimeMillis() + RETRY_MS;
            for (Lookup key : batch) CACHE.compute(key, (ignored, old) -> new CachedProfile(old == null ? null : old.profile(), retryAt));
        } finally {
            PENDING.removeAll(batch);
        }
    }

    private static CosmeticsManager.RemoteProfile parseProfile(JsonObject obj) {
        Map<String, WardrobeCatalog.Item> items = new HashMap<>();
        if (obj.has("equipped") && obj.get("equipped").isJsonObject()) {
            JsonObject equipped = obj.getAsJsonObject("equipped");
            for (var entry : equipped.entrySet()) {
                if (entry.getValue().isJsonPrimitive()) {
                    WardrobeCatalog.Item item = WardrobeCatalog.find(entry.getKey(), entry.getValue().getAsString());
                    if (item != null) items.put(entry.getKey(), item);
                }
            }
        }
        String color = obj.has("color") && obj.get("color").isJsonPrimitive() ? obj.get("color").getAsString() : "";
        return items.isEmpty() ? null : new CosmeticsManager.RemoteProfile(Map.copyOf(items), color);
    }

    private static boolean postCosmetics(Publication publication) {
        try {
            Map<String, Object> body = Map.of("uuid", publication.uuid(), "equipped", publication.equipped(), "color", publication.color());
            HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(publication.base() + "/cosmetics"))
                .timeout(Duration.ofSeconds(6))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(GSON.toJson(body)))
                .build();
            int status = HTTP.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
            if (status / 100 == 2) return true;
            LOGGER.debug("Local cosmetics sync returned HTTP {}", status);
        } catch (Exception e) {
            LOGGER.debug("Local cosmetics sync failed", e);
        }
        return false;
    }

    private static Map<String, String> currentEquipped() {
        Map<String, String> result = new HashMap<>();
        for (WardrobeCatalog.Slot slot : WardrobeCatalog.SLOTS) {
            WardrobeCatalog.Item active = WardrobeCatalog.active(slot.name());
            if (active != null) result.put(slot.name(), active.id());
        }
        return result;
    }

    private RemoteCosmetics() { }
}
