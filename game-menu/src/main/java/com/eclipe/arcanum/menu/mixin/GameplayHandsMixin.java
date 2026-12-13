package com.eclipe.arcanum.menu.mixin;

import com.eclipe.arcanum.menu.ClientSettings;
import com.eclipe.arcanum.menu.Modules;
import com.eclipe.arcanum.menu.Modules.Feature;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemInHandRenderer.class)
abstract class GameplayHandsMixin {
    @Inject(method = "renderArmWithItem", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;pushPose()V", shift = At.Shift.AFTER, ordinal = 0))
    private void eclipe$viewModel(AbstractClientPlayer player, float delta, float pitch, InteractionHand hand,
                                 float swing, ItemStack stack, float equip, PoseStack pose, SubmitNodeCollector collector, int light, CallbackInfo callback) {
        var arm = hand == InteractionHand.MAIN_HAND ? player.getMainArm() : player.getMainArm().getOpposite();
        int side = arm == HumanoidArm.RIGHT ? 1 : -1;
        if (Modules.enabled(Feature.VIEWMODEL)) {
            float scale = ClientSettings.number(Feature.VIEWMODEL, "scale");
            pose.translate(side * ClientSettings.number(Feature.VIEWMODEL, "x"), ClientSettings.number(Feature.VIEWMODEL, "y"), ClientSettings.number(Feature.VIEWMODEL, "z"));
            pose.scale(scale, scale, scale);
        }
        if (stack.is(Items.SHIELD) && Modules.enabled(Feature.SHIELD)) {
            float scale = ClientSettings.number(Feature.SHIELD, "scale");
            pose.scale(scale, scale, scale);
        }
    }

    @Inject(method = "applyItemArmAttackTransform", at = @At("HEAD"), cancellable = true)
    private void eclipe$classicSwing(PoseStack pose, HumanoidArm arm, float swing, CallbackInfo callback) {
        if (!Modules.enabled(Feature.OLD_ANIMATIONS) || swing <= 0) return;
        float intensity = ClientSettings.number(Feature.OLD_ANIMATIONS, "strength");
        float arc = Mth.sin(Mth.sqrt(swing) * Mth.PI);
        float end = Mth.sin(swing * swing * Mth.PI);
        int side = arm == HumanoidArm.RIGHT ? 1 : -1;
        pose.mulPose(Axis.YP.rotationDegrees(side * (-18 * end * intensity)));
        pose.mulPose(Axis.ZP.rotationDegrees(side * (-24 * arc * intensity)));
        pose.mulPose(Axis.XP.rotationDegrees(-72 * arc * intensity));
        callback.cancel();
    }
}
