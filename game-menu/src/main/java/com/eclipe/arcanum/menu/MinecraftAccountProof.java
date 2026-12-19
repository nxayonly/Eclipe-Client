package com.eclipe.arcanum.menu;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.PrivateKey;
import java.security.Signature;
import java.util.Base64;
import net.minecraft.world.entity.player.ProfileKeyPair;

/** Prove possession of Minecraft's certified player key without sharing the session token. */
final class MinecraftAccountProof {
    static String create(ProfileKeyPair pair, String account, String nonce, String operation, String value)
            throws GeneralSecurityException {
        var cert = pair.publicKey().data();
        var encoder = Base64.getEncoder();
        return "v2." + nonce + "." + cert.expiresAt().toEpochMilli() + "."
            + encoder.encodeToString(cert.key().getEncoded()) + "."
            + encoder.encodeToString(cert.keySignature()) + "."
            + encoder.encodeToString(sign(pair.privateKey(), account, nonce, operation, value));
    }

    static byte[] sign(PrivateKey key, String account, String nonce, String operation, String value)
            throws GeneralSecurityException {
        String payload = String.join("\n", "eclipe.cosmetics.v2", operation, account, nonce, value == null ? "" : value);
        var signature = Signature.getInstance("SHA256withRSA");
        signature.initSign(key);
        signature.update(payload.getBytes(StandardCharsets.UTF_8));
        return signature.sign();
    }

    private MinecraftAccountProof() { }
}
