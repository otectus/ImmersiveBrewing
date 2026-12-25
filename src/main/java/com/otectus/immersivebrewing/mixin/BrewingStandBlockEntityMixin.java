package com.otectus.immersivebrewing.mixin;

import com.otectus.immersivebrewing.event.BrewingStandGuard;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.alchemy.PotionBrewing;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BrewingStandBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Replacement mode (spec 14, 1.5.0 §3.5): {@code BrewingStandBlockEntity.serverTick} normally consumes one blaze powder
 * into {@code fuel = 20} BEFORE calling {@code isBrewable(potionBrewing, items)}. In {@code REPLACE_COVERED}, both the
 * initial fuel priming read (ordinal 0 of {@code NonNullList.get(4)}) and {@code isBrewable} are guarded for covered
 * attempts so neither cold nor already-primed stands spend blaze powder or start a timer, while bottle blockstate bits,
 * comparators and uncovered/mixed cycles stay untouched. {@code PotionBrewEvent.Pre} in {@link BrewingStandGuard}
 * remains the backstop.
 */
@Mixin(BrewingStandBlockEntity.class)
public abstract class BrewingStandBlockEntityMixin {
    @Redirect(method = "serverTick",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/core/NonNullList;get(I)Ljava/lang/Object;", ordinal = 0))
    private static Object immersiveBrewing$guardCoveredFuelPrime(
            NonNullList<ItemStack> items, int index,
            Level level, BlockPos pos, BlockState state, BrewingStandBlockEntity stand) {
        ItemStack fuelStack = items.get(index);
        if (!fuelStack.isEmpty() && BrewingStandGuard.blocks(level.potionBrewing(), items)) {
            return ItemStack.EMPTY;
        }
        return fuelStack;
    }

    @Inject(method = "isBrewable", at = @At("HEAD"), cancellable = true)
    private static void immersiveBrewing$guardCovered(
            PotionBrewing potionBrewing, NonNullList<ItemStack> items, CallbackInfoReturnable<Boolean> cir) {
        if (BrewingStandGuard.blocks(potionBrewing, items)) cir.setReturnValue(false);
    }
}
