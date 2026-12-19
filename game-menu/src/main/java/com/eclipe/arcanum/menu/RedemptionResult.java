package com.eclipe.arcanum.menu;

import java.security.KeyFactory;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import static java.nio.charset.StandardCharsets.UTF_8;

record RedemptionResult(String account, List<String> owned, List<String> unlocked,
                        String signature, String publicKey, String error, String nonce,
                        Integer coins, Map<String, Integer> prices) {
    static RedemptionResult failure(String error) {
        return new RedemptionResult(null, List.of(), List.of(), null, null, error, null, null, null);
    }

    boolean verified(String expected, String pin) {
        try {
            if (error != null || !expected.equals(account) || !pin.equals(publicKey)
                || !CosmeticUnlockRegistry.IDS.containsAll(owned) || !owned.containsAll(unlocked)) return false;
            var decoder = Base64.getDecoder();
            var verifier = Signature.getInstance("Ed25519");
            verifier.initVerify(KeyFactory.getInstance("Ed25519").generatePublic(new X509EncodedKeySpec(decoder.decode(pin))));
            verifier.update((account + (owned.isEmpty() ? "" : "|" + String.join("|", owned))).getBytes(UTF_8));
            return verifier.verify(decoder.decode(signature));
        } catch (Exception e) { return false; }
    }

    String message() {
        return switch (error) {
            case "INVALID" -> "Invalid redemption code.";
            case "EXPIRED" -> "This code has expired.";
            case "DUPLICATE" -> "This code has already been redeemed.";
            case "OWNED" -> "This cosmetic is already owned.";
            case "COINS" -> "Not enough Coins. Refresh your balance.";
            case "PRICE" -> "Price changed. Refresh the shop.";
            case "ACCOUNT" -> "This code is not available for your account.";
            case "SESSION" -> "Sign in to Minecraft again, then retry.";
            case "PROOF" -> "Minecraft profile verification failed.";
            case "RECEIPT" -> "Could not verify the ownership receipt.";
            case "LIMIT" -> "Redemption limit reached.";
            case "RATE" -> "Too many attempts. Please try again later.";
            case "OFFLINE" -> "An offline account key is required.";
            default -> "Unable to connect to redemption server.";
        };
    }
}
