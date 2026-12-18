package com.eclipe.arcanum.menu;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.Arrays;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.CameraRenderState;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

public final class ParticleCosmeticManager {
    private static final Vec3[] HISTORY = new Vec3[18];
    private static ClientLevel world;
    private static Player owner;
    private static int head;

    static ParticleCosmetic equipped() { return ParticleRegistry.find(MenuPreferences.get().equipment("Particles")); }

    static void tick(Minecraft client) {
        Player player = client.player;
        if (world != client.level || owner != player) {
            Arrays.fill(HISTORY, null);
            world = client.level;
            owner = player;
            head = 0;
        }
        if (player == null || world == null) return;
        var current = player.position();
        if (HISTORY[head] != null && HISTORY[head].distanceToSqr(current) > 16) Arrays.fill(HISTORY, null);
        head = (head + 1) % HISTORY.length;
        HISTORY[head] = current;
    }

    public static void submit(PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null || client.level == null || camera.pos == null || camera.orientation == null) return;
        float tick = client.getDeltaTracker().getGameTimeDeltaPartialTick(true);
        double time = (client.level.getGameTime() + tick) / 20.0;
        ParticleCosmetic local = equipped();
        if (local != null && !client.player.isInvisible()) {
            ParticleSettings config = MenuPreferences.get().particleSettings(local);
            boolean first = client.options.getCameraType().isFirstPerson() && client.getCameraEntity() == client.player;
            if ((first && config.firstPerson) || (!first && config.thirdPerson)) {
                Vec3 pos = client.player.getPosition(tick);
                var frame = ParticleEmitter.sample(local, config, time, PerformancePresets.lowSpecActive() ? 24 : 64,
                    i -> { var prior = HISTORY[Math.floorMod(head - i, HISTORY.length)]; return prior == null ? Vec3.ZERO : prior.subtract(pos); });
                ParticleRenderer.submit(pose, collector, pos.subtract(camera.pos), camera.orientation, frame, config.glow, first);
            }
        }
        int remaining = PerformancePresets.lowSpecActive() ? 1 : 4;
        for (var player : client.level.players()) {
            if (player == client.player || player.isInvisible() || player.distanceToSqr(client.player) > 24 * 24) continue;
            var remote = RemoteCosmetics.lookup(player.getUUID());
            if (remote == null) continue;
            var item = remote.equipped().get("Particles");
            ParticleCosmetic cosmetic = item == null ? null : ParticleRegistry.find(item.id());
            if (cosmetic == null) continue;
            var config = ParticleSettings.defaults(cosmetic);
            var frame = ParticleEmitter.sample(cosmetic, config, time + player.getId() * .37, 24, null);
            ParticleRenderer.submit(pose, collector, player.getPosition(tick).subtract(camera.pos), camera.orientation, frame, config.glow, false);
            if (--remaining == 0) break;
        }
    }

    private ParticleCosmeticManager() { }
}
