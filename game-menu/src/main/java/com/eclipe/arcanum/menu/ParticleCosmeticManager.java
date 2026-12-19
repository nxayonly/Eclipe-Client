package com.eclipe.arcanum.menu;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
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
    private static final TrailHistory LOCAL_TRAIL = new TrailHistory();
    private static final Map<Player, TrailHistory> REMOTE_TRAILS = new HashMap<>();
    private static List<? extends Player> nearby = List.of();
    private static ClientLevel world;
    private static Player owner;
    private static long lastFrameNanos;
    private static double animationSeconds;
    private static boolean animationPaused = true;

    static ParticleCosmetic equipped() { return ParticleRegistry.find(MenuPreferences.get().equipment("Particles")); }

    static void tick(Minecraft client) {
        Player player = client.player;
        if (player != null && (world != client.level || owner != player)) CosmeticOwnershipManager.refresh();
        if (world != client.level) {
            animationSeconds = 0;
            animationPaused = true;
            REMOTE_TRAILS.clear();
        }
        if (world != client.level || owner != player) {
            LOCAL_TRAIL.clear();
            world = client.level;
            owner = player;
        }
        if (player == null || world == null) {
            nearby = List.of();
            REMOTE_TRAILS.clear();
            return;
        }
        LOCAL_TRAIL.record(player.position());
        nearby = world.players().stream().filter(other -> other != player && !other.isInvisible()
            && other.distanceToSqr(player) <= 24 * 24)
            .sorted(Comparator.comparingDouble(other -> other.distanceToSqr(player))).limit(32).toList();
        REMOTE_TRAILS.keySet().retainAll(nearby);
        for (Player other : nearby) REMOTE_TRAILS.computeIfAbsent(other, ignored -> new TrailHistory()).record(other.position());
    }

    static List<? extends Player> nearbyPlayers() { return nearby; }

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
            var config = remote.particle();
            if (config == null) continue;
            var position = renderedPosition(client, avatar);
            var trail = REMOTE_TRAILS.get(other);
            var remoteTick = client.getDeltaTracker().getGameTimeDeltaPartialTick(!client.level.tickRateManager().isEntityFrozen(other));
            var frame = ParticleEmitter.sample(cosmetic, config, time + other.getId() * .37, lowSpec ? 24 : 64,
                age -> trail == null ? Vec3.ZERO : trail.offset(age, position, remoteTick));
            ParticleRenderer.submit(pose, collector, position.subtract(camera.pos), camera.orientation, frame, config.glow, false);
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
        if (CosmeticUnlockRegistry.exclusive(cosmetic)) {
            Player player = Minecraft.getInstance().player;
            if (player == null) return;
            Vec3 feet = player.getPosition(partialTick);
            Vec3 offset = feet.subtract(camera.pos);
            if (offset.lengthSqr() > 48*48) return;
            double prone = player.isFallFlying() ? Math.min(1, (player.getFallFlyingTicks()+partialTick)/8d)
                : player.getSwimAmount(partialTick);
            double tilt = prone * Math.toRadians(90 + player.getXRot(partialTick));
            if (firstPerson && prone > .1) return;
            double head = player.isCrouching() ? 1.5 : 1.8;
            ExclusiveCosmeticManager.submit(pose, collector, offset, camera.orientation, cosmetic, time,
                lowSpec || offset.lengthSqr() > 14*14, firstPerson, head, tilt,
                Math.toRadians(player.getPreciseBodyRotation(partialTick)),
                age -> LOCAL_TRAIL.offset(age, feet, partialTick));
            return;
        }
        ParticleSettings config = MenuPreferences.get().particleSettings(cosmetic);
        if (firstPerson ? !config.firstPerson : !config.thirdPerson) return;
        var frame = ParticleEmitter.sample(cosmetic, config, time, lowSpec ? 24 : 64,
            age -> LOCAL_TRAIL.offset(age, position, partialTick));
        ParticleRenderer.submit(pose, collector, position.subtract(camera.pos), camera.orientation, frame, config.glow, firstPerson);
    }

    private static final class TrailHistory {
        private final Vec3[] samples = new Vec3[18];
        private int head;

        void clear() {
            Arrays.fill(samples, null);
            head = 0;
        }

        void record(Vec3 position) {
            if (samples[head] != null && samples[head].distanceToSqr(position) > 16) clear();
            head = (head + 1) % samples.length;
            samples[head] = position;
        }

        Vec3 offset(double ticksAgo, Vec3 position, float partialTick) {
            // The rendered feet are between the newest two tick samples.
            double age = Math.min(ticksAgo + 1 - partialTick, samples.length - 1);
            int index = (int) age;
            Vec3 newer = samples[Math.floorMod(head - index, samples.length)];
            if (newer == null) return Vec3.ZERO;
            Vec3 older = index + 1 < samples.length ? samples[Math.floorMod(head - index - 1, samples.length)] : null;
            return (older == null ? newer : newer.lerp(older, age - index)).subtract(position);
        }
    }

    private ParticleCosmeticManager() { }
}
