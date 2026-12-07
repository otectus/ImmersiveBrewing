package com.otectus.immersivebrewing.mixin.compat;

import com.otectus.immersivebrewing.potion.PotionContentsService;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.alchemy.Potion;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.List;

/**
 * AreaEffectCloud3D replaces vanilla {@code AreaEffectCloud} with {@code Cloud3DEntity}, whose {@code tick} overrides
 * vanilla without calling {@code super.tick()}. Redirecting its {@code Potion.getEffects()} call preserves lingering
 * quality duration scaling when AreaEffectCloud3D is installed.
 */
@Pseudo
@Mixin(targets = "insane96mcp.areaeffectcloud3d.entity.Cloud3DEntity", remap = false)
public abstract class AreaEffectCloud3DMixin {
    @Redirect(
            method = "m_8119_()V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/alchemy/Potion;m_43488_()Ljava/util/List;"),
            remap = false,
            require = 0
    )
    private List<MobEffectInstance> immersiveBrewing$effectiveEffectsSrg(Potion potion) {
        return PotionContentsService.entityPotionEffects((Entity) (Object) this, potion);
    }

    @Redirect(
            method = "tick()V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/alchemy/Potion;getEffects()Ljava/util/List;"),
            remap = false,
            require = 0
    )
    private List<MobEffectInstance> immersiveBrewing$effectiveEffectsDev(Potion potion) {
        return PotionContentsService.entityPotionEffects((Entity) (Object) this, potion);
    }
}
