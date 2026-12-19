package com.eclipe.arcanum.menu;

import com.google.gson.Gson;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.util.Base64;
import java.util.List;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.junit.jupiter.api.Test;
import static java.nio.charset.StandardCharsets.UTF_8;

public final class AuraChecks {
    static void require(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    @Test void existingCollection() {
        require(ParticleRegistry.all().stream().filter(p -> !CosmeticUnlockRegistry.sold(p.equipmentId())).count() == 18,
            "Free particle collection");
        for (String id : CosmeticUnlockRegistry.IDS)
            require(ParticleRegistry.find(id) != null || ShopCatalog.wearable(id), "Missing shop item");
        for (var item : ShopCatalog.WEARABLES) {
            require(CosmeticUnlockRegistry.sold(item.id()), "Wearable must require ownership");
            require(ShopCatalog.CATEGORIES.contains(item.slot()), "Missing shop category");
            require(getClass().getResource("/assets/eclipe_menu/textures/gui/shop/" + item.id() + ".png") != null,
                "Missing shop icon " + item.id());
        }
        for (var particle : ParticleRegistry.all()) {
            if (CosmeticUnlockRegistry.exclusive(particle)) continue;
            var frame = ParticleEmitter.sample(particle, ParticleSettings.defaults(particle), 1.1, 40, null);
            require(!frame.sprites().isEmpty(), particle.name());
        }
    }

    @Test void normalizationAndFailures() {
        require(RedeemCodeInput.normalize(" a B- c\t\n").equals("AB-C"), "Input");
        require(RedeemCodeManager.decode(502,"").error().equals("NETWORK"), "Network error");
        require(RedeemCodeManager.decode(429,"").error().equals("RATE"), "Rate limit");
        require(RedeemCodeManager.decode(200,"bad JSON").error().equals("NETWORK"), "Bad response");
        require(RedeemCodeManager.decode(400,"{\"error\":\"EXPIRED\"}").error().equals("EXPIRED"), "Expired");

    }

    @Test void playerProofBindsSessionAccountAndAction() throws Exception {
        var pair = KeyPairGenerator.getInstance("RSA").generateKeyPair();
        String account = "mc:" + "b".repeat(32);
        String nonce = "f".repeat(40);
        var proof = MinecraftAccountProof.sign(pair.getPrivate(), account, nonce, "redeem", "TEST");
        var verify = Signature.getInstance("SHA256withRSA");
        verify.initVerify(pair.getPublic());
        verify.update(("eclipe.cosmetics.v2\nredeem\n" + account + "\n" + nonce + "\nTEST").getBytes(UTF_8));
        require(verify.verify(proof), "Player signature");
        verify.update(("eclipe.cosmetics.v2\nowned\n" + account + "\n" + nonce + "\n").getBytes(UTF_8));
        require(!verify.verify(proof), "No cross-operation reuse");
    }

    @Test void signedOfflineCache() throws Exception {
        var keys = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        var sign = Signature.getInstance("Ed25519");
        sign.initSign(keys.getPrivate());
        String account = "mc:" + "a".repeat(32);
        var white = List.of(CosmeticUnlockRegistry.WHITE);
        sign.update((account + "|" + white.getFirst()).getBytes(UTF_8));
        var signature = Base64.getEncoder().encodeToString(sign.sign());
        var pin = Base64.getEncoder().encodeToString(keys.getPublic().getEncoded());
        var receipt = new RedemptionResult(account, white, white, signature, pin, null, null, null, null);
        var gson = new Gson();
        var cached = gson.fromJson(gson.toJson(receipt), RedemptionResult.class);
        require(cached.verified(account, pin), "Signed receipt");
        require(!cached.verified(account + "b", pin), "Account isolation");
        require(!cached.verified(account, "bogus"), "Untrusted key");
        var forged = new RedemptionResult(account, List.copyOf(CosmeticUnlockRegistry.IDS), white, signature, pin, null, null, null, null);
        require(!forged.verified(account, pin), "Tampered cache");

    }

    @Test void geometryAndCustomization() {
        var gson = new Gson();
        for (boolean dark : new boolean[]{false,true}) for (var q : AuraSettings.Quality.values()) {
            var settings = new AuraSettings();
            settings.quality = q;
            for (double tilt : new double[]{0,Math.PI/2,1.9}) {
                long initial = sample(settings,dark,0,tilt,false);
                require(initial != sample(settings,dark,1.23,tilt,false), "Animation");
                require(initial == sample(settings,dark,0,tilt,false), "Determinism");
            }
            sample(settings,dark,1,0,true);
            settings.set(AuraSettings.Value.ORBIT,1.75);
            settings.toggle(AuraSettings.Feature.HALO);
            var saved = gson.fromJson(gson.toJson(settings),AuraSettings.class);
            require(!saved.on(AuraSettings.Feature.HALO) && saved.quality() == q
                && saved.get(AuraSettings.Value.ORBIT)==1.75, "Settings round trip");
            saved.reset();
            require(saved.on(AuraSettings.Feature.HALO) && saved.get(AuraSettings.Value.ORBIT)==1.2, "Reset");
        }
    }

    private static long sample(AuraSettings settings, boolean dark, double time, double tilt, boolean first) {
        long[] count = new long[2];
        var mesh = new AuraMesh(settings,dark,time,false,first,1.8,tilt,.3,new Quaternionf(),
            age -> new Vec3(age*.1,0,age*.03), (x,y,z,u,v,color) -> {
                require(Float.isFinite(x+y+z) && u>=0 && u<=1 && v>=0 && v<=1,"Invalid vertex");
                if (first) require(y < .4,"Camera obstruction");
                count[0]++;
                count[1] = count[1]*31 + Float.floatToIntBits(x+y+z);
            });
        AuraAnimationController.draw(mesh);
        require(count[0] > 0 && count[0]%4 == 0 && mesh.remaining >= 0, "Geometry budget");
        return count[1];
    }
}
