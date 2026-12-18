package com.eclipe.arcanum.menu.mixin;

import com.eclipe.arcanum.menu.ClientSettings;
import com.eclipe.arcanum.menu.GameplayEffects;
import com.eclipe.arcanum.menu.GameplayEffects.EntityOcclusion;
import com.eclipe.arcanum.menu.GameplayEffects.GroundItem;
import com.eclipe.arcanum.menu.Modules;
import com.eclipe.arcanum.menu.Modules.Feature;
import com.eclipe.arcanum.menu.ParticleCosmeticManager;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.SkyRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.ItemEntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.ItemEntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.fog.FogRenderer;
import net.minecraft.client.renderer.state.CameraRenderState;
import net.minecraft.client.renderer.state.LevelRenderState;
import net.minecraft.client.renderer.state.SkyRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;

@Mixin(LevelRenderer.class)
abstract class GameplayWorldMixin {
    @Unique private final Map<UUID, EntityOcclusion> eclipe$occlusion = new HashMap<>();
    @Unique private ClientLevel eclipe$lastLevel;
    @Unique private long eclipe$budgetTick;
    @Unique private int eclipe$budget;

    @Inject(method = "submitEntities", at = @At("TAIL"))
    private void eclipe$cosmeticParticles(PoseStack pose, LevelRenderState state, SubmitNodeCollector collector, CallbackInfo callback) {
        ParticleCosmeticManager.submit(pose, collector, state.cameraRenderState);
    }

    @ModifyVariable(method = "renderHitOutline", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private int eclipe$blockOutline(int vanilla) {
        return Modules.enabled(Feature.BLOCK_OUTLINE) ? ClientSettings.color(Feature.BLOCK_OUTLINE, "color") : vanilla;
    }

    @Redirect(method = "extractVisibleEntities", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/renderer/entity/EntityRenderDispatcher;shouldRender(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/client/renderer/culling/Frustum;DDD)Z"))
    private boolean eclipe$renderEntity(EntityRenderDispatcher dispatcher, Entity entity, Frustum frustum, double x, double y, double z) {
        Minecraft client = Minecraft.getInstance();
        if (entity == client.player || entity.isCurrentlyGlowing() || client.player == null || client.player.isSpectator()) {
            return dispatcher.shouldRender(entity, frustum, x, y, z);
        }
        double distance = entity.distanceToSqr(x, y, z);
        if (Modules.enabled(Feature.ENTITY_DISTANCE)) {
            int limit = ClientSettings.integer(Feature.ENTITY_DISTANCE, "distance");
            if (distance > limit * limit) return false;
        }
        if (!dispatcher.shouldRender(entity, frustum, x, y, z)) return false;
        if (!Modules.enabled(Feature.CULLING) || client.level == null || !entity.isAlive() || entity.isPassenger() || entity.isVehicle()) return true;
        int start = ClientSettings.integer(Feature.CULLING, "distance");
        if (distance < start * start) return true;
        ClientLevel level = client.level;
        long tick = level.getGameTime();
        if (level != eclipe$lastLevel || eclipe$occlusion.size() > 2000) {
            eclipe$occlusion.clear();
            eclipe$lastLevel = level;
        }
        if (tick != eclipe$budgetTick) {
            eclipe$budget = 12;
            eclipe$budgetTick = tick;
        }
        Vec3 eye = new Vec3(x, y, z);
        Vec3 center = entity.getBoundingBox().getCenter();
        EntityOcclusion old = eclipe$occlusion.get(entity.getUUID());
        if (old != null && tick - old.tick() < 4 && old.camera().distanceToSqr(eye) < .09 && old.entity().distanceToSqr(center) < .09) return !old.hidden();
        if (eclipe$budget <= 0) return true;
        eclipe$budget--;
        double half = Math.min(.75, entity.getBbHeight() * .32);
        double side = Math.min(.6, entity.getBbWidth() * .42);
        boolean hidden = eclipe$blocked(level, client.player, eye, center) && eclipe$blocked(level, client.player, eye, center.add(side, half, side))
            && eclipe$blocked(level, client.player, eye, center.add(-side, -half, -side));
        eclipe$occlusion.put(entity.getUUID(), new EntityOcclusion(eye, center, tick, hidden));
        return !hidden;
    }

    @Unique private static boolean eclipe$blocked(ClientLevel level, Entity viewer, Vec3 from, Vec3 to) {
        var hit = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, viewer));
        return hit.getType() == HitResult.Type.BLOCK && to.distanceToSqr(hit.getLocation()) > 1.5
            && level.getBlockState(hit.getBlockPos()).isSolidRender();
    }

    @Inject(method = "getLightColor(Lnet/minecraft/client/renderer/LevelRenderer$BrightnessGetter;Lnet/minecraft/world/level/BlockAndTintGetter;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/BlockPos;)I",
        at = @At("RETURN"), cancellable = true)
    private static void eclipe$lightSamples(LevelRenderer.BrightnessGetter brightness, BlockAndTintGetter view,
                                          net.minecraft.world.level.block.state.BlockState state, BlockPos pos, CallbackInfoReturnable<Integer> callback) {
        int amount = GameplayEffects.heldLight(pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5);
        if (amount != 0) {
            int original = callback.getReturnValueI();
            callback.setReturnValue(LightTexture.pack(Math.max(amount, LightTexture.block(original)), LightTexture.sky(original)));
        }
    }
}

@Mixin(LightTexture.class)
abstract class GameplayLightmapMixin {
    @Redirect(method = "updateLightTexture", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/OptionInstance;get()Ljava/lang/Object;", ordinal = 2))
    private Object eclipe$gamma(OptionInstance<Double> gamma) {
        return Modules.enabled(Feature.FULLBRIGHT) ? (double) ClientSettings.number(Feature.FULLBRIGHT, "gamma") : gamma.get();
    }
}

@Mixin(FogRenderer.class)
abstract class GameplayFogMixin {
    @Inject(method = "computeFogColor", at = @At("RETURN"), cancellable = true)
    private void eclipe$fogColor(Camera camera, float delta, ClientLevel level, int distance, float darkness, CallbackInfoReturnable<Vector4f> callback) {
        if (!Modules.enabled(Feature.FOG) || camera.getFluidInCamera() != FogType.NONE) return;
        int color = ClientSettings.color(Feature.FOG, "color");
        callback.setReturnValue(new Vector4f(ARGB.redFloat(color), ARGB.greenFloat(color), ARGB.blueFloat(color), 1));
    }

    @ModifyArgs(method = "setupFog", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/fog/FogRenderer;updateBuffer(Ljava/nio/ByteBuffer;ILorg/joml/Vector4f;FFFFFF)V"))
    private void eclipe$fogDistance(Args args) {
        if (!Modules.enabled(Feature.FOG)) return;
        float distance = ClientSettings.number(Feature.FOG, "distance");
        args.set(5, args.<Float>get(5) * distance);
        args.set(6, args.<Float>get(6) * distance);
    }
}

@Mixin(SkyRenderer.class)
abstract class GameplaySkyMixin {
    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void eclipe$clientSky(ClientLevel level, float delta, Camera camera, SkyRenderState state, CallbackInfo callback) {
        if (!Modules.enabled(Feature.TIME) || !level.dimension().equals(Level.OVERWORLD)) return;
        float angle = (ClientSettings.integer(Feature.TIME, "ticks") - 6000) * Mth.TWO_PI / 24_000;
        float daylight = Math.clamp((Mth.cos(angle) + .12f) * 1.25f, 0, 1);
        state.sunAngle = angle;
        state.moonAngle = angle + Mth.PI;
        state.starAngle = angle;
        state.starBrightness = (1 - daylight) * (1 - daylight) * .60f;
        state.skyColor = ARGB.srgbLerp(daylight, 0xff10142b, 0xff81a9ff);
        state.sunriseAndSunsetColor = ARGB.color(Math.round(Math.max(0, 1 - Math.abs(Mth.cos(angle)) * 5) * 255), 0xffff8848);
    }
}

@Mixin(Level.class)
abstract class GameplayWeatherMixin {
    @Inject(method = "getRainLevel", at = @At("HEAD"), cancellable = true)
    private void eclipe$rain(float delta, CallbackInfoReturnable<Float> callback) {
        if ((Object) this instanceof ClientLevel && Modules.enabled(Feature.WEATHER)) {
            callback.setReturnValue(ClientSettings.text(Feature.WEATHER, "weather").equals("Clear") ? 0f : 1f);
        }
    }

    @Inject(method = "getThunderLevel", at = @At("HEAD"), cancellable = true)
    private void eclipe$thunder(float delta, CallbackInfoReturnable<Float> callback) {
        if ((Object) this instanceof ClientLevel && Modules.enabled(Feature.WEATHER)) {
            callback.setReturnValue(ClientSettings.text(Feature.WEATHER, "weather").equals("Thunder") ? 1f : 0f);
        }
    }
}

@Mixin(LivingEntityRenderer.class)
abstract class GameplayHitColorMixin {
    @Inject(method = "getModelTint", at = @At("RETURN"), cancellable = true)
    private void eclipe$hurtTint(LivingEntityRenderState state, CallbackInfoReturnable<Integer> callback) {
        if (state.hasRedOverlay && Modules.enabled(Feature.HIT_COLOR)) {
            callback.setReturnValue(ARGB.multiply(callback.getReturnValueI(), ClientSettings.color(Feature.HIT_COLOR, "color")));
        }
    }

    @Inject(method = "getOverlayCoords", at = @At("HEAD"), cancellable = true)
    private static void eclipe$vanillaRed(LivingEntityRenderState state, float progress, CallbackInfoReturnable<Integer> callback) {
        if (state.hasRedOverlay && Modules.enabled(Feature.HIT_COLOR)) {
            callback.setReturnValue(OverlayTexture.pack(OverlayTexture.u(progress), OverlayTexture.v(false)));
        }
    }
}

@Mixin(ItemEntityRenderState.class)
abstract class GameplayGroundItemStateMixin implements GroundItem {
    @Unique private boolean eclipe$grounded;
    @Override public boolean eclipe$grounded() { return eclipe$grounded; }
    @Override public void eclipe$setGrounded(boolean grounded) { eclipe$grounded = grounded; }
}

@Mixin(ItemEntityRenderer.class)
abstract class GameplayItemPhysicsMixin {
    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/item/ItemEntity;Lnet/minecraft/client/renderer/entity/state/ItemEntityRenderState;F)V", at = @At("TAIL"))
    private void eclipe$onGround(ItemEntity item, ItemEntityRenderState state, float delta, CallbackInfo callback) {
        ((GroundItem) state).eclipe$setGrounded(item.onGround());
    }

    @Inject(method = "submit(Lnet/minecraft/client/renderer/entity/state/ItemEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/CameraRenderState;)V",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/entity/ItemEntityRenderer;submitMultipleFromCount(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/client/renderer/entity/state/ItemClusterRenderState;Lnet/minecraft/util/RandomSource;Lnet/minecraft/world/phys/AABB;)V"))
    private void eclipe$settle(ItemEntityRenderState state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera, CallbackInfo callback) {
        if (Modules.enabled(Feature.ITEM_PHYSICS) && ((GroundItem) state).eclipe$grounded()) {
            float bob = Mth.sin(state.ageInTicks / 10 + state.bobOffset) * .1f + .1f;
            pose.translate(0, -bob, 0);
            pose.mulPose(Axis.XP.rotationDegrees(90));
        }
    }
}

