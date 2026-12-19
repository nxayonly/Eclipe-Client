package com.eclipe.arcanum.menu;

import java.nio.charset.StandardCharsets;
import java.util.Set;
import net.minecraft.client.Minecraft;

// Only the client thread replaces the active account or installs a verified receipt.
final class CosmeticOwnershipManager {
    static final String PIN = readPin();
    private static String active;
    private static Set<String> owned = Set.of();
    private static long refreshAfter;
    private static int version;

    static int version() { return version; }

    private static RedemptionResult receipt() {
        return MenuPreferences.get().options.receipts.get(account());
    }

    static String balanceLabel() {
        var receipt = receipt();
        return (receipt == null || receipt.coins() == null ? "--" : receipt.coins()) + " Coins";
    }

    static int price(String id) {
        var receipt = receipt();
        Integer price = receipt == null || receipt.prices() == null ? null : receipt.prices().get(id);
        return price == null ? 0 : price;
    }

    private static String readPin() {
        try (var input = CosmeticOwnershipManager.class.getResourceAsStream("/eclipe-receipt.pub")) {
            return new String(input.readAllBytes(), StandardCharsets.US_ASCII).trim();
        } catch (Exception e) { return ""; }
    }

    static String account() {
        var uuid = Minecraft.getInstance().getUser().getProfileId();
        // Eclipe derives local OfflinePlayer UUIDs with version 3. An offline
        // launch of a previously verified Microsoft profile retains its own UUID.
        return (uuid.version() == 3 ? "offline:" : "mc:") + uuid.toString().replace("-", "");
    }

    static void refresh() {
        String id = account();
        if (!id.equals(active)) {
            active = id;
            version++;
            var cached = MenuPreferences.get().options.receipts.get(id);
            owned = cached != null && cached.verified(id, PIN) ? Set.copyOf(cached.owned()) : Set.of();
            refreshAfter = 0;
        }
        long now = System.currentTimeMillis();
        if (now >= refreshAfter && !RedeemCodeManager.busy()) {
            refreshAfter = now + 300_000;
            RedeemCodeManager.request(null, result -> {});
        }
    }

    static boolean owns(String id) { return owned.contains(id) && account().equals(active); }

    static void accept(RedemptionResult receipt) {
        var prefs = MenuPreferences.get();
        prefs.options.receipts.put(receipt.account(), receipt);
        if (receipt.account().equals(account())) {
            active = receipt.account();
            version++;
            owned = Set.copyOf(receipt.owned());
        }
        if (!prefs.save()) GameplayClient.notify(GameplayUi.text("Could not cache cosmetic ownership"));
    }

    private CosmeticOwnershipManager() { }
}
