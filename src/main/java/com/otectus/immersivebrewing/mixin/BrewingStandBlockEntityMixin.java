package com.otectus.immersivebrewing.mixin;

import com.otectus.immersivebrewing.event.BrewingStandGuard;
import net.minecraft.core.NonNullList;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BrewingStandBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Replacement mode (spec 14, 1.5.0 §3.5): {@code BrewingStandBlockEntity.serverTick} normally consumes one blaze powder
 * into {@code fuel = 20} BEFORE calling {@code isBrewable(items)}. In {@code REPLACE_COVERED}, both the initial fuel
 * priming read (ordinal 0 of {@code NonNullList.get(4)}) and {@code isBrewable} are guarded for covered attempts so
 * neither cold nor already-primed stands spend blaze powder or start a timer, while bottle blockstate bits, comparators
 * and uncovered/mixed cycles stay untouched. {@code PotionBrewEvent.Pre} in {@link BrewingStandGuard} remains the backstop.
 */
@Mixin(BrewingStandBlockEntity.class)
public abstract class BrewingStandBlockEntityMixin {
    @Redirect(method = "serverTick",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/core/NonNullList;get(I)Ljava/lang/Object;", ordinal = 0))
    private static Object immersiveBrewing$guardCoveredFuelPrime(NonNullList<ItemStack> items, int index) {
        ItemStack fuelStack = items.get(index);
        if (!fuelStack.isEmpty() && BrewingStandGuard.blocks(items)) {
            return ItemStack.EMPTY;
        }
        return fuelStack;
    }

    @Inject(method = "isBrewable", at = @At("HEAD"), cancellable = true)
    private static void immersiveBrewing$guardCovered(NonNullList<ItemStack> items, CallbackInfoReturnable<Boolean> cir) {
        if (BrewingStandGuard.blocks(items)) cir.setReturnValue(false);
    }
}
