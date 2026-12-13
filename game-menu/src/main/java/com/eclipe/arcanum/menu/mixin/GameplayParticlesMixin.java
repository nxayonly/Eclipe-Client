package com.eclipe.arcanum.menu.mixin;

import com.eclipe.arcanum.menu.ClientSettings;
import com.eclipe.arcanum.menu.Modules;
import com.eclipe.arcanum.menu.Modules.Feature;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.ARGB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ParticleEngine.class)
abstract class GameplayParticlesMixin {
    @Shadow public abstract void add(Particle particle);
    @Shadow private <T extends ParticleOptions> Particle makeParticle(T option, double x, double y, double z, double vx, double vy, double vz) { throw new AssertionError(); }
    @Unique private int eclipe$particlesThisTick;

    @Inject(method = "tick", at = @At("HEAD"))
    private void eclipe$newBudget(CallbackInfo callback) { eclipe$particlesThisTick = 0; }

    @Inject(method = "createParticle", at = @At("HEAD"), cancellable = true)
    private void eclipe$capCreation(ParticleOptions option, double x, double y, double z, double vx, double vy, double vz, CallbackInfoReturnable<Particle> callback) {
        if (Modules.enabled(Feature.PARTICLE_LIMIT) && eclipe$particlesThisTick >= ClientSettings.integer(Feature.PARTICLE_LIMIT, "count")) {
            callback.setReturnValue(null);
            return;
        }
        if (Modules.enabled(Feature.PARTICLE_OPT)) {
            var camera = Minecraft.getInstance().gameRenderer.getMainCamera();
            int distance = ClientSettings.integer(Feature.PARTICLE_OPT, "distance");
            if (camera.position().distanceToSqr(x, y, z) > distance * distance) callback.setReturnValue(null);
        }
    }

    @Inject(method = "createParticle", at = @At("RETURN"))
    private void eclipe$hitExtra(ParticleOptions option, double x, double y, double z, double vx, double vy, double vz, CallbackInfoReturnable<Particle> callback) {
        if (callback.getReturnValue() == null || !Modules.enabled(Feature.HIT_PARTICLES)) return;
        if (option.getType() != ParticleTypes.CRIT && option.getType() != ParticleTypes.ENCHANTED_HIT && option.getType() != ParticleTypes.DAMAGE_INDICATOR) return;
        int copies = ClientSettings.integer(Feature.HIT_PARTICLES, "count");
        for (int copy = 1; copy < copies; copy++) {
            if (Modules.enabled(Feature.PARTICLE_LIMIT) && eclipe$particlesThisTick >= ClientSettings.integer(Feature.PARTICLE_LIMIT, "count")) break;
            Particle extra = makeParticle(option, x + (copy - 2) * .08, y + copy * .038, z - (copy - 2) * .045, vx, vy, vz);
            if (extra != null) add(extra);
        }
    }

    @Inject(method = "add", at = @At("HEAD"), cancellable = true)
    private void eclipe$style(Particle particle, CallbackInfo callback) {
        if (Modules.enabled(Feature.PARTICLE_LIMIT) && eclipe$particlesThisTick >= ClientSettings.integer(Feature.PARTICLE_LIMIT, "count")) {
            callback.cancel();
            return;
        }
        eclipe$particlesThisTick++;
        if (particle instanceof SingleQuadParticle quad && Modules.enabled(Feature.PARTICLE_STYLE)) {
            int color = ClientSettings.color(Feature.PARTICLE_STYLE, "color");
            quad.setColor(ARGB.redFloat(color), ARGB.greenFloat(color), ARGB.blueFloat(color));
            var access = (GameplayParticleAlphaMixin) quad;
            access.eclipe$alpha(access.eclipe$alpha() * ClientSettings.number(Feature.PARTICLE_STYLE, "opacity"));
        }
    }
}

