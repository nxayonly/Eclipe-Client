package com.eclipe.arcanum.menu;

import com.eclipe.arcanum.menu.Modules.Feature;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.Executors;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Util;
import org.slf4j.Logger;

final class DiscordActivity {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final java.util.concurrent.ExecutorService IPC = Executors.newSingleThreadExecutor(Thread.ofPlatform().daemon().name("Eclipe Discord IPC").factory());
    private static String requestedId = "";
    private static String requestedMode = "";
    private static volatile String connectedId = "";
    private static volatile boolean working;
    private static long lastRequest;
    private static RandomAccessFile pipe;

    static void tick(Minecraft client) {
        if (working) return;
        String id = Modules.enabled(Feature.DISCORD) && client.level != null ? ClientSettings.text(Feature.DISCORD, "appId").strip() : "";
        if (!id.matches("[0-9]{16,22}")) id = "";
        String mode = client.hasSingleplayerServer() ? "Singleplayer" : "Multiplayer";
        if (id.isEmpty() && requestedId.isEmpty()) return;
        long now = Util.getMillis();
        long wait = connectedId.equals(id) ? 30_000 : 10_000;
        if (id.equals(requestedId) && mode.equals(requestedMode) && now - lastRequest < wait) return;
        lastRequest = now;
        requestedId = id;
        requestedMode = mode;
        long timestamp = Instant.now().getEpochSecond() - GameplayClient.sessionSeconds();
        String configured = id;
        working = true;
        IPC.execute(() -> {
            try { update(configured, mode, timestamp); }
            catch (IOException e) { close(); LOGGER.debug("Discord desktop presence transport is unavailable", e); }
            finally { working = false; }
        });
    }

    private static void update(String id, String mode, long timestamp) throws IOException {
        if (!connectedId.equals(id)) {
            if (pipe != null) {
                try { publish(null); }
                finally { close(); }
            }
            if (id.isEmpty()) return;
            for (int index = 0; index < 10; index++) {
                try { pipe = new RandomAccessFile("\\\\.\\pipe\\discord-ipc-" + index, "rw"); break; }
                catch (FileNotFoundException ignored) { }
            }
            if (pipe == null) return;
            JsonObject handshake = new JsonObject();
            handshake.addProperty("v", 1);
            handshake.addProperty("client_id", id);
            write(0, handshake);
            connectedId = id;
        }
        if (pipe == null) return;
        JsonObject activity = new JsonObject();
        activity.addProperty("details", "Playing Eclipe Arcanum");
        activity.addProperty("state", mode);
        activity.addProperty("instance", false);
        JsonObject time = new JsonObject();
        time.addProperty("start", timestamp);
        activity.add("timestamps", time);
        publish(activity);
    }

    private static void publish(JsonObject activity) throws IOException {
        JsonObject data = new JsonObject();
        data.addProperty("pid", ProcessHandle.current().pid());
        data.add("activity", activity == null ? JsonNull.INSTANCE : activity);
        JsonObject packet = new JsonObject();
        packet.addProperty("cmd", "SET_ACTIVITY");
        packet.addProperty("nonce", UUID.randomUUID().toString());
        packet.add("args", data);
        write(1, packet);
    }

    private static void write(int op, JsonObject json) throws IOException {
        byte[] payload = json.toString().getBytes(StandardCharsets.UTF_8);
        byte[] packet = ByteBuffer.allocate(8 + payload.length).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(op).putInt(payload.length).put(payload).array();
        pipe.write(packet);
    }

    private static void close() {
        connectedId = "";
        if (pipe != null) {
            try { pipe.close(); }
            catch (IOException e) { LOGGER.debug("Could not close Discord IPC", e); }
            pipe = null;
        }
    }

    private DiscordActivity() { }
}
