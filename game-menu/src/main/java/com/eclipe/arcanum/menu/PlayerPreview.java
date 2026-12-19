package com.eclipe.arcanum.menu;

import com.eclipe.arcanum.menu.mixin.SkinTextureDownloaderMixin;
import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.SkinTextureDownloader;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.core.ClientAsset;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.slf4j.Logger;

final class PlayerPreview extends AbstractWidget {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Pattern OFFICIAL_TEXTURE = Pattern.compile("https://textures\\.minecraft\\.net/texture/([0-9a-fA-F]{32,64})");
    private static Textures sharedTextures;
    private final MenuPreferences preferences = MenuPreferences.get();
    private final Minecraft client = Minecraft.getInstance();
    private final Textures textures;
    private final RenderState state = new RenderState();
    private final Vector3f translation = new Vector3f(0, .90f, 0);
    private final Quaternionf rotation = new Quaternionf();
    private final long origin = Util.getMillis();
    private long previousFrame = origin;
    private float yaw;
    private float targetYaw;
    private float lookYaw;
    private float lookPitch;
    private float zoom = 1f;
    private final GameplayUi.Fade smoothZoom = new GameplayUi.Fade(1);
    private boolean spinning;
    private boolean lookAtMouse = true;
    private ParticleCosmetic particlePreview;
    private ParticleSettings settingsPreview;

    PlayerPreview(int x, int y, int width, int height, float initialYaw) {
        super(x, y, width, Math.max(20, height), Component.literal("Rotate player preview"));
        yaw = targetYaw = initialYaw;
        if (sharedTextures == null) sharedTextures = new Textures(client, preferences.profile);
        textures = sharedTextures;
        state.entityType = EntityType.PLAYER;
        state.boundingBoxHeight = 1.8f;
        state.boundingBoxWidth = .6f;
        state.lightCoords = 0xf000f0;
        state.showHat = state.showJacket = state.showLeftSleeve = state.showRightSleeve = true;
        state.showLeftPants = state.showRightPants = state.showCape = true;
        setTooltip(Tooltip.create(Component.literal("Drag to rotate")));
    }

    @Override
    protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        long now = Util.getMillis();
        int center = getX() + getWidth() / 2;
        int modelHeight = getHeight() - 17;
        int middle = getY() + modelHeight / 2;
        ParticleCosmetic effect = state.offer == null && particlePreview == null ? ParticleCosmeticManager.equipped() : particlePreview;
        boolean aura = CosmeticUnlockRegistry.exclusive(effect);
        state.aura = aura ? effect : null;
        // Reserve the halo and ground ring space even when changing or clearing a particle.
        boolean wearable = state.offer != null && effect == null;
        float span = !wearable ? 2.86f : state.offer.slot().equals("Wings") ? 2.65f : 1.75f;
        float fit = Math.min(modelHeight / (wearable ? 2.55f : 3.06f), getWidth() / span);
        int scale = Math.round(fit * smoothZoom.to(zoom, 155));
        boolean motion = preferences.motion();
        float time = motion ? (now - origin) / 1000f * preferences.animationSpeed() : 0f;
        float smooth = motion ? 1f - (float) Math.exp(-Math.min(50, now - previousFrame) / 76f) : 1f;
        if (spinning) targetYaw = Mth.wrapDegrees(targetYaw + Math.min(50, now - previousFrame) * .045f);
        previousFrame = now;
        yaw += Mth.wrapDegrees(targetYaw - yaw) * smooth;
        boolean trackMouse = lookAtMouse && preferences.options.mouseLook;
        float targetLookX = trackMouse ? Mth.clamp((center - mouseX) * .19f, -37, 37) : 0;
        float targetLookY = trackMouse ? Mth.clamp((mouseY - middle + scale / 2) * .20f, -25, 29) : 0;
        lookYaw = Mth.lerp(smooth, lookYaw, targetLookX);
        lookPitch = Mth.lerp(smooth, lookPitch, targetLookY);

        MenuArt.rim(graphics, center - scale, middle - scale, scale * 2, scale * 2, .28f);
        MenuArt.rim(graphics, center - scale, middle + scale * 6 / 10, scale * 2, Math.max(8, scale / 2), .43f);
        ParticleSettings settings = effect == null || aura ? null : settingsPreview == null ? preferences.particleSettings(effect) : settingsPreview;
        ParticleEmitter.Frame frame = settings == null ? null : ParticleEmitter.sample(effect, settings, time,
            preferences.profile.lowPerformance ? 16 : 40, null);
        float anchor = (wearable ? 1.05f : 1.17f) + Mth.sin(time * 1.9f) * .012f;
        int feet = middle + Math.round(scale * anchor);
        if (frame != null) {
            graphics.enableScissor(getX(), getY(), getX() + getWidth(), getY() + modelHeight);
            ParticlePreviewRenderer.draw(graphics, frame, center, feet, scale, settings.glow, ParticlePreviewRenderer.Layer.BEHIND);
        } else if (!aura && motion && preferences.options.particles) {
            MenuArt.particles(graphics, center - scale, getY(), scale * 2, modelHeight, time, 8, 0xffdb9cff);
        }

        state.skin = textures.equippedSkin(state.offer);
        state.bodyRot = yaw + Mth.sin(time * 1.4f) * 2.7f;
        state.yRot = lookYaw;
        state.xRot = lookPitch;
        state.ageInTicks = time * 20f;
        state.capeFlap = 4f + Mth.sin(time * 2.2f) * 2f;
        state.capeLean = 7.5f + Mth.sin(time * 1.6f) * 3f;
        state.capeLean2 = Mth.sin(time * 1.85f) * 4f;
        rotation.rotationZ(Mth.PI).rotateX(.21f);
        translation.y = anchor;
        graphics.submitEntityRenderState(state, Math.max(1, scale), translation, rotation, null,
            getX(), getY(), getX() + getWidth(), getY() + modelHeight);
        if (frame != null) {
            graphics.nextStratum();
            ParticlePreviewRenderer.draw(graphics, frame, center, feet, scale, settings.glow, ParticlePreviewRenderer.Layer.FRONT);
            graphics.disableScissor();
        }

        String username = client.getUser().getName();
        int half = Math.min(getWidth() / 2, client.font.width(username) / 2 + 12);
        int label = getY() + modelHeight + 2;
        graphics.fill(center - half, label - 2, center + half, label + 11, 0xd011081c);
        graphics.fill(center - half, label + 11, center + half, label + 12, 0xff713ea1);
        graphics.drawCenteredString(client.font, username, center, label, MenuArt.WHITE);
    }

    @Override
    protected void onDrag(MouseButtonEvent event, double dx, double dy) {
        spinning = false;
        targetYaw = Mth.wrapDegrees(targetYaw + (float) dx * 1.85f);
    }

    void face(float angle) { spinning = false; targetYaw = angle; }
    void lookAtMouse(boolean enabled) { lookAtMouse = enabled; }
    void previewParticle(ParticleCosmetic cosmetic, ParticleSettings config) {
        particlePreview = cosmetic;
        settingsPreview = config;
    }
    void tryOn(WardrobeCatalog.Extra offer) {
        setTooltip(null);
        state.offer = offer;
        previewParticle(ParticleRegistry.find(offer.item().id()), null);
        state.showCape = offer.slot().equals("Capes");
        lookAtMouse = false;
    }
    void spin() { spinning = !spinning; }
    boolean spinning() { return spinning; }
    void zoom(float step) { zoom = Math.clamp(zoom + step, .60f, 1.70f); }
    void resetZoom() { zoom = 1; }
    int zoomPercent() { return Math.round(zoom * 100); }

    void copyView(PlayerPreview old) {
        yaw = old.yaw;
        targetYaw = old.targetYaw;
        zoom = old.zoom;
        spinning = old.spinning;
    }

    float targetYaw() {
        return targetYaw;
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        defaultButtonNarrationText(output);
    }

    static final class RenderState extends AvatarRenderState {
        ParticleCosmetic aura;
        WardrobeCatalog.Extra offer;
    }

    private static final class Textures {
        private final MenuPreferences.Profile profile;
        private final Supplier<PlayerSkin> official;
        private final CompletableFuture<ClientAsset.Texture> launcherBody;
        private final CompletableFuture<ClientAsset.Texture> launcherCape;
        private PlayerSkin lastSource;
        private ClientAsset.Texture lastBody;
        private ClientAsset.Texture lastCape;
        private PlayerSkin lastSkin;

        Textures(Minecraft client, MenuPreferences.Profile profile) {
            this.profile = profile;
            UUID id = client.getUser().getProfileId();
            official = profile.offline ? () -> DefaultPlayerSkin.get(id) : client.getSkinManager()
                .createLookup(new GameProfile(id, client.getUser().getName()), true);
            var downloader = new SkinTextureDownloader(client.getProxy(), client.getTextureManager(), client);
            Path cache = client.gameDirectory.toPath().resolve(".eclipe/menu-textures");
            ClientAsset.Texture local = localSkin(client, profile.localSkin);
            launcherBody = local == null ? download(downloader, cache, profile.skinUrl, true) : CompletableFuture.completedFuture(local);
            launcherCape = download(downloader, cache, profile.capeUrl, false);
        }

        PlayerSkin equippedSkin(WardrobeCatalog.Extra offer) {
            PlayerSkin source = official.get();
            ClientAsset.Texture body = launcherBody.getNow(null);
            WardrobeCatalog.Item capeItem = offer == null ? WardrobeCatalog.active("Capes") : offer.item();
            ClientAsset.Texture cape = capeItem == null ? launcherCape.getNow(null) : WardrobeCatalog.capeTexture(capeItem);
            if (source != lastSource || body != lastBody || cape != lastCape) {
                lastSource = source;
                lastBody = body;
                lastCape = cape;
                PlayerModelType model = body == null ? source.model() : "slim".equals(profile.model) ? PlayerModelType.SLIM : PlayerModelType.WIDE;
                lastSkin = PlayerSkin.insecure(body == null ? source.body() : body, cape == null ? source.cape() : cape, cape == null ? source.elytra() : cape, model);
            }
            return lastSkin;
        }

        private CompletableFuture<ClientAsset.Texture> download(SkinTextureDownloader downloader, Path cache, String url, boolean skin) {
            var match = OFFICIAL_TEXTURE.matcher(url == null ? "" : url);
            if (!match.matches()) return CompletableFuture.completedFuture(null);
            String key = (skin ? "skin-" : "cape-") + match.group(1).toLowerCase(java.util.Locale.ROOT);
            Path file = cache.resolve(key + ".png");
            if (profile.offline && !Files.isRegularFile(file)) return CompletableFuture.completedFuture(null);
            Identifier identifier = Identifier.fromNamespaceAndPath("eclipe_menu", "profile/" + key);
            return downloader.downloadAndRegisterSkin(identifier, file, url, skin).exceptionally(error -> {
                LOGGER.debug("Could not load Eclipe profile texture {}", key, error);
                return null;
            });
        }

        private static ClientAsset.Texture localSkin(Minecraft client, String data) {
            if (data == null || data.length() > 100_000) return null;
            Identifier id = Identifier.fromNamespaceAndPath("eclipe_menu", "profile/local-skin");
            try {
                NativeImage original = NativeImage.read(Base64.getDecoder().decode(data));
                NativeImage image = SkinTextureDownloaderMixin.eclipe$normalize(original, "Eclipe profile");
                client.getTextureManager().register(id, new DynamicTexture(id::toString, image));
                return new ClientAsset.ResourceTexture(id, id);
            } catch (IOException | RuntimeException e) {
                LOGGER.warn("Could not load Eclipe local skin", e);
                return null;
            }
        }
    }
}
