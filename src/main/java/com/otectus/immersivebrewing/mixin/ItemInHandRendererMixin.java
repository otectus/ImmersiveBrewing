package com.otectus.immersivebrewing.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.otectus.immersivebrewing.client.ClientDrinkTiming;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Scales the eat/drink progress ratio by the NeoForge-composed drink duration without redirecting
 * {@link ItemStack#getUseDuration(net.minecraft.world.entity.LivingEntity)}, remaining composable with mods that
 * redirect it.
 */
@Mixin(ItemInHandRenderer.class)
public abstract class ItemInHandRendererMixin {
    @ModifyVariable(method = "applyEatTransform", at = @At(value = "STORE"), ordinal = 2)
    private float immersiveBrewing$scaleDrinkRatio(float ratio, PoseStack poseStack, float partialTick,
                                                   HumanoidArm arm, ItemStack stack, Player player) {
        return ClientDrinkTiming.adjustEatRatio(ratio, stack, player);
    }
}
