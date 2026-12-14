package com.eclipe.arcanum.menu;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;

final class RemoteCosmetics {
    private static final String DEFAULT_URL = "https://eclipe-cosmetics-sync.eclipeclient.workers.dev";
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Gson GSON = new Gson();
    private static final long CACHE_TTL_MS = 60_000L;
    private static final long SYNC_INTERVAL_MS = 120_000L;
    private static final HttpClient HTTP = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(5))
        .build();
    private static final ScheduledExecutorService EXECUTOR = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "eclipe-cosmetics-sync");
        t.setDaemon(true);
        return t;
    });
    private static final Map<String, CachedProfile> CACHE = new ConcurrentHashMap<>();
    private static final Set<String> PENDING = ConcurrentHashMap.newKeySet();
    private static final AtomicBoolean FLUSH_SCHEDULED = new AtomicBoolean(false);
    private static volatile long lastSyncAt;
    private static volatile String lastSyncedHash = "";

    private record CachedProfile(CosmeticsManager.RemoteProfile profile, long fetchedAt) { }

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

    static void ensureSynced(UUID uuid) {
        if (uuid == null) return;
        String base = endpoint();
        if (base.isEmpty()) return;
        long now = System.currentTimeMillis();
        Map<String, String> equipped = currentEquipped();
        String color = MenuPreferences.get().profile.color == null ? "" : MenuPreferences.get().profile.color;
        String hash = equipped.toString() + "|" + color;
        if (hash.equals(lastSyncedHash) && now - lastSyncAt < SYNC_INTERVAL_MS) return;
        lastSyncedHash = hash;
        lastSyncAt = now;
        String id = normalize(uuid);
        EXECUTOR.execute(() -> postCosmetics(base, id, equipped, color));
    }

    static void syncNow(UUID uuid) {
        lastSyncedHash = "";
        ensureSynced(uuid);
    }

    static CosmeticsManager.RemoteProfile lookup(UUID uuid) {
        if (uuid == null) return null;
        String base = endpoint();
        if (base.isEmpty()) return null;
        String id = normalize(uuid);
        long now = System.currentTimeMillis();
        CachedProfile cached = CACHE.get(id);
        if (cached != null) {
            if (now - cached.fetchedAt() >= CACHE_TTL_MS && PENDING.add(id)) {
                scheduleFlush(base);
            }
            return cached.profile();
        }
        if (PENDING.add(id)) {
            scheduleFlush(base);
        }
        return null;
    }

    private static void scheduleFlush(String base) {
        if (FLUSH_SCHEDULED.compareAndSet(false, true)) {
            EXECUTOR.schedule(() -> {
                FLUSH_SCHEDULED.set(false);
                flushBatch(base);
            }, 250, TimeUnit.MILLISECONDS);
        }
    }

    private static void flushBatch(String base) {
        List<String> batch = new ArrayList<>(32);
        var it = PENDING.iterator();
        while (it.hasNext() && batch.size() < 32) {
            batch.add(it.next());
            it.remove();
        }
        if (batch.isEmpty()) return;
        if (!PENDING.isEmpty()) scheduleFlush(base);
        try {
            String query = URLEncoder.encode(String.join(",", batch), StandardCharsets.UTF_8);
            HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(base + "/cosmetics?uuids=" + query))
                .timeout(Duration.ofSeconds(6))
                .GET()
                .build();
            HttpResponse<String> response = HTTP.send(request, HttpResponse.BodyHandlers.ofString());
            long now = System.currentTimeMillis();
            if (response.statusCode() / 100 != 2) {
                for (String id : batch) CACHE.put(id, new CachedProfile(null, now));
                return;
            }
            JsonObject root = JsonParser.parseString(response.body()).getAsJsonObject();
            JsonObject players = root.has("players") && root.get("players").isJsonObject()
                ? root.getAsJsonObject("players") : new JsonObject();
            for (String id : batch) {
                JsonElement entry = players.get(id);
                CosmeticsManager.RemoteProfile parsed = entry != null && entry.isJsonObject()
                    ? parseProfile(entry.getAsJsonObject()) : null;
                CACHE.put(id, new CachedProfile(parsed, now));
            }
        } catch (Exception e) {
            LOGGER.debug("Remote cosmetics fetch failed", e);
            long now = System.currentTimeMillis();
            for (String id : batch) CACHE.putIfAbsent(id, new CachedProfile(null, now));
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
        return items.isEmpty() ? null : new CosmeticsManager.RemoteProfile(items, color);
    }

    private static void postCosmetics(String base, String uuid, Map<String, String> equipped, String color) {
        try {
            Map<String, Object> body = new HashMap<>();
            body.put("uuid", uuid);
            body.put("equipped", equipped);
            body.put("color", color);
            HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(base + "/cosmetics"))
                .timeout(Duration.ofSeconds(6))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(GSON.toJson(body)))
                .build();
            HTTP.send(request, HttpResponse.BodyHandlers.discarding());
        } catch (Exception e) {
            LOGGER.debug("Local cosmetics sync failed", e);
        }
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
