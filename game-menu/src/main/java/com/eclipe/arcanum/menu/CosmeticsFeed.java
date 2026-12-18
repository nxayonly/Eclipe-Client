package com.eclipe.arcanum.menu;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.function.Consumer;

final class CosmeticsFeed implements WebSocket.Listener {
    private static final Gson GSON = new Gson();
    private static final int MAX_MESSAGE = 64 * 1024;

    final String endpoint;
    private final Consumer<JsonObject> receive;
    private final CompletableFuture<WebSocket> connection;
    private final StringBuilder message = new StringBuilder();
    private CompletableFuture<WebSocket> subscription;
    private List<String> watching = List.of();
    private volatile boolean closed;

    CosmeticsFeed(HttpClient http, String endpoint, Consumer<JsonObject> receive) {
        this.endpoint = endpoint;
        this.receive = receive;
        URI uri = URI.create(endpoint + "/cosmetics/live");
        String scheme = uri.getScheme().equalsIgnoreCase("https") ? "wss" : "ws";
        URI socketUri = URI.create(scheme + uri.toString().substring(uri.getScheme().length()));
        connection = http.newWebSocketBuilder().connectTimeout(Duration.ofSeconds(6)).buildAsync(socketUri, this);
    }

    boolean closed() {
        return closed || connection.isCompletedExceptionally()
            || subscription != null && subscription.isCompletedExceptionally();
    }

    void watch(List<String> players) {
        if (!connection.isDone() || closed() || players.equals(watching)
            || subscription != null && !subscription.isDone()) return;
        watching = players;
        subscription = connection.join().sendText(GSON.toJson(players), true);
    }

    void close() {
        closed = true;
        connection.thenAccept(WebSocket::abort);
    }

    @Override
    public CompletionStage<?> onText(WebSocket socket, CharSequence data, boolean last) {
        if (closed) return null;
        if (message.length() + data.length() > MAX_MESSAGE) {
            closed = true;
            socket.abort();
            return null;
        }
        message.append(data);
        if (last) {
            try {
                var packet = JsonParser.parseString(message.toString());
                if (packet.isJsonObject()) {
                    var players = packet.getAsJsonObject().get("players");
                    if (players != null && players.isJsonObject()) receive.accept(players.getAsJsonObject());
                }
            } catch (RuntimeException ignored) {
                // The HTTP lookup still refreshes the profile if a push cannot be read.
            }
            message.setLength(0);
        }
        socket.request(1);
        return null;
    }

    @Override
    public CompletionStage<?> onClose(WebSocket socket, int statusCode, String reason) {
        closed = true;
        return null;
    }

    @Override
    public void onError(WebSocket socket, Throwable error) {
        closed = true;
    }
}
