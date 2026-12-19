package com.eclipe.arcanum.menu;

import com.google.gson.Gson;
import com.google.gson.JsonSyntaxException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;

final class RedeemCodeManager {
    private static final Gson JSON = new Gson();
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private static boolean pending;

    static boolean busy() { return pending; }

    static void request(String code, Consumer<RedemptionResult> callback) {
        if (code != null && code.isBlank()) return;
        perform(code == null ? "owned" : "redeem", code, 0, callback);
    }

    static void buy(String item, int price, Consumer<RedemptionResult> callback) {
        perform("buy", item, price, callback);
    }

    private static void perform(String operation, String value, int price, Consumer<RedemptionResult> callback) {
        if (pending) { callback.accept(RedemptionResult.failure("RATE")); return; }
        pending = true;
        var client = Minecraft.getInstance();
        var user = client.getUser();
        var session = client.services().sessionService();
        String account = CosmeticOwnershipManager.account();
        var profile = account.startsWith("mc:") && user.getAccessToken().length() >= 10
            ? client.getProfileKeyPairManager().prepareKeyPair() : null;
        var key = client.gameDirectory.toPath().resolve(".eclipe").resolve(account.substring(account.indexOf(':') + 1) + ".key");
        CompletableFuture.supplyAsync(() -> {
            try {
                String auth;
                if (account.startsWith("offline:")) {
                    if (!Files.isRegularFile(key)) return RedemptionResult.failure("OFFLINE");
                    auth = Files.readString(key).strip();
                    if (!auth.matches("[0-9a-f]{64}")) return RedemptionResult.failure("OFFLINE");
                } else {
                    if (profile == null) return RedemptionResult.failure("SESSION");
                    net.minecraft.world.entity.player.ProfileKeyPair pair = null;
                    try {
                        pair = profile.get(10, TimeUnit.SECONDS).orElse(null);
                    } catch (ExecutionException | TimeoutException ignored) {
                        // Minecraft may have disabled chat signing. Try its session service below.
                    }
                    var challenge = send("challenge", null, null, "");
                    if (challenge.error() != null) return challenge;
                    if (!challenge.nonce().matches("[0-9a-f]{40}")) return RedemptionResult.failure("NETWORK");
                    if (pair != null && !pair.publicKey().data().hasExpired()) {
                        String payload = price > 0 ? value + ":" + price : value;
                        auth = MinecraftAccountProof.create(pair, account, challenge.nonce(), operation, payload);
                    } else {
                        try {
                            session.joinServer(user.getProfileId(), user.getAccessToken(), challenge.nonce());
                        } catch (com.mojang.authlib.exceptions.AuthenticationException unavailable) {
                            return RedemptionResult.failure("SESSION");
                        }
                        auth = user.getName() + ":" + challenge.nonce();
                    }
                }
                String body = switch (operation) {
                    case "buy" -> JSON.toJson(Map.of("account", account, "item", value, "price", price));
                    case "redeem" -> JSON.toJson(Map.of("account", account, "code", value));
                    default -> null;
                };
                var result = send(operation, account, auth, body);
                if (result.error() != null) return result;
                if (!result.verified(account, CosmeticOwnershipManager.PIN)
                    || (value != null && result.unlocked().isEmpty())
                    || (operation.equals("buy") && !result.unlocked().contains(value))) return RedemptionResult.failure("RECEIPT");
                return result;
            } catch (Exception e) { return RedemptionResult.failure("NETWORK"); }
        }).whenCompleteAsync((result, failure) -> {
            pending = false;
            if (failure != null || !account.equals(CosmeticOwnershipManager.account())) result = RedemptionResult.failure("NETWORK");
            if (result.error() == null) CosmeticOwnershipManager.accept(result);
            callback.accept(result);
        }, client);
    }

    private static RedemptionResult send(String path, String account, String auth, String body) throws Exception {
        var request = HttpRequest.newBuilder(URI.create(RemoteCosmetics.DEFAULT_URL + "/api/cosmetics/" + path))
            .timeout(Duration.ofSeconds(12));
        if (auth != null) request.header("Authorization", "Bearer " + auth).header("X-Eclipe-Account", account);
        if (body != null) request.header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(body));
        var response = HTTP.send(request.build(), HttpResponse.BodyHandlers.ofString());
        return decode(response.statusCode(), response.body());
    }

    static RedemptionResult decode(int status, String body) {
        if (status == 429) return RedemptionResult.failure("RATE");
        if (status >= 500 || status == 404 || status < 200 || status >= 300 && status < 400)
            return RedemptionResult.failure("NETWORK");
        try {
            var result = JSON.fromJson(body, RedemptionResult.class);
            if (result != null && (status == 200 || result.error() != null)) return result;
        } catch (JsonSyntaxException ignored) { }
        return RedemptionResult.failure("NETWORK");
    }

    private RedeemCodeManager() { }
}
