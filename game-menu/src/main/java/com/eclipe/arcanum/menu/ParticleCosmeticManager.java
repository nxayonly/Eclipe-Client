package com.eclipe.arcanum.menu;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.Arrays;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.state.CameraRenderState;
import net.minecraft.client.renderer.state.LevelRenderState;
import net.minecraft.util.Util;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

public final class ParticleCosmeticManager {
    private static final Vec3[] HISTORY = new Vec3[18];
    private static ClientLevel world;
    private static Player owner;
    private static int head;
    private static long lastFrameNanos;
    private static double animationSeconds;
    private static boolean animationPaused = true;

    static ParticleCosmetic equipped() { return ParticleRegistry.find(MenuPreferences.get().equipment("Particles")); }

    static void tick(Minecraft client) {
        Player player = client.player;
        if (world != client.level) {
            animationSeconds = 0;
            animationPaused = true;
        }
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

    public static void submit(PoseStack pose, SubmitNodeCollector collector, LevelRenderState state) {
        Minecraft client = Minecraft.getInstance();
        CameraRenderState camera = state.cameraRenderState;
        if (client.player == null || client.level == null || camera.pos == null || camera.orientation == null) return;
        double time = advanceAnimation(Util.getNanos(), client.isPaused());
        Player player = client.player;
        boolean lowSpec = PerformancePresets.lowSpecActive();
        ParticleCosmetic local = equipped();
        boolean firstPerson = client.options.getCameraType().isFirstPerson() && client.getCameraEntity() == player;
        float partialTick = client.getDeltaTracker().getGameTimeDeltaPartialTick(!client.level.tickRateManager().isEntityFrozen(player));
        if (firstPerson && local != null && !player.isInvisible()) {
            renderLocal(pose, collector, camera, local, time, player.getPosition(partialTick), partialTick, lowSpec, true);
        }
        int remaining = lowSpec ? 1 : 4;
        for (var entity : state.entityRenderStates) {
            if (!(entity instanceof AvatarRenderState avatar) || avatar.isInvisible) continue;
            if (avatar.id == player.getId()) {
                if (!firstPerson && local != null && !player.isInvisible()) {
                    renderLocal(pose, collector, camera, local, time, renderedPosition(client, avatar), partialTick, lowSpec, false);
                }
                continue;
            }
            if (remaining <= 0 || !(client.level.getEntity(avatar.id) instanceof Player other)
                || other.isInvisible() || other.distanceToSqr(player) > 24 * 24) continue;
            var remote = RemoteCosmetics.lookup(other.getUUID());
            if (remote == null) continue;
            var item = remote.equipped().get("Particles");
            ParticleCosmetic cosmetic = item == null ? null : ParticleRegistry.find(item.id());
            if (cosmetic == null) continue;
            var config = ParticleSettings.defaults(cosmetic);
            var frame = ParticleEmitter.sample(cosmetic, config, time + other.getId() * .37, 24, null);
            ParticleRenderer.submit(pose, collector, renderedPosition(client, avatar).subtract(camera.pos), camera.orientation, frame, config.glow, false);
            remaining--;
        }
    }

    // Server time packets can move the world clock in either direction.
    static double advanceAnimation(long nowNanos, boolean paused) {
        if (!animationPaused && !paused) animationSeconds += (nowNanos - lastFrameNanos) / 1_000_000_000d;
        lastFrameNanos = nowNanos;
        animationPaused = paused;
        return animationSeconds;
    }

    private static Vec3 renderedPosition(Minecraft client, AvatarRenderState avatar) {
        var renderer = client.getEntityRenderDispatcher().getRenderer(avatar);
        return new Vec3(avatar.x, avatar.y, avatar.z).add(renderer.getRenderOffset(avatar));
    }

    private static void renderLocal(PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera, ParticleCosmetic cosmetic,
                                    double time, Vec3 position, float partialTick, boolean lowSpec, boolean firstPerson) {
        ParticleSettings config = MenuPreferences.get().particleSettings(cosmetic);
        if (firstPerson ? !config.firstPerson : !config.thirdPerson) return;
        var frame = ParticleEmitter.sample(cosmetic, config, time, lowSpec ? 24 : 64,
            age -> trailOffset(age, position, partialTick));
        ParticleRenderer.submit(pose, collector, position.subtract(camera.pos), camera.orientation, frame, config.glow, firstPerson);
    }

    private static Vec3 trailOffset(double ticksAgo, Vec3 position, float partialTick) {
        // The rendered feet are between the newest two tick samples.
        double age = Math.min(ticksAgo + 1 - partialTick, HISTORY.length - 1);
        int index = (int) age;
        Vec3 newer = HISTORY[Math.floorMod(head - index, HISTORY.length)];
        if (newer == null) return Vec3.ZERO;
        Vec3 older = index + 1 < HISTORY.length ? HISTORY[Math.floorMod(head - index - 1, HISTORY.length)] : null;
        return (older == null ? newer : newer.lerp(older, age - index)).subtract(position);
    }

    private ParticleCosmeticManager() { }
}
