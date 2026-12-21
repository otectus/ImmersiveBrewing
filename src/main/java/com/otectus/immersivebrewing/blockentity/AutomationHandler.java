package com.otectus.immersivebrewing.blockentity;

import com.otectus.immersivebrewing.item.BatchCarrierItem;
import com.otectus.immersivebrewing.item.RecoveryBatchItem;
import com.otectus.immersivebrewing.registry.ModTags;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.items.IItemHandler;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The face-specific view hoppers and pipes get (spec 22, 1.5.0 §3.3). Enforces live config switches, owner liveness,
 * loaded chunk status, valid slots, locked/future data, recursive container rejection, and direction rules in
 * validation, simulation, and execution. Simulation never mutates state.
 */
final class AutomationHandler implements IItemHandler {
    private final StationBlockEntity station;
    @Nullable
    private final Direction side;

    AutomationHandler(StationBlockEntity station, @Nullable Direction side) {
        this.station = station;
        this.side = side;
    }

    private boolean validSlot(int slot) {
        return slot >= 0 && slot < station.inventory().getSlots();
    }

    private static boolean rejectedContainer(ItemStack stack) {
        if (stack.isEmpty() || stack.is(ModTags.CARRIER_EXCLUDED)) return true;
        if (stack.getItem() instanceof BatchCarrierItem || stack.getItem() instanceof RecoveryBatchItem) return true;
        return stack.getCapability(ForgeCapabilities.ITEM_HANDLER).isPresent();
    }

    @Override
    public int getSlots() {
        return station.inventory().getSlots();
    }

    @Override
    public @NotNull ItemStack getStackInSlot(int slot) {
        if (!station.automationOwnerValid() || !validSlot(slot)) return ItemStack.EMPTY;
        return station.inventory().getStackInSlot(slot);
    }

    @Override
    public @NotNull ItemStack insertItem(int slot, @NotNull ItemStack stack, boolean simulate) {
        if (!station.automationOwnerValid() || !validSlot(slot) || rejectedContainer(stack)
                || !station.automationAllowedIn() || !station.automationInsert(side, slot, stack)) {
            return stack;
        }
        return station.inventory().insertItem(slot, stack, simulate);
    }

    @Override
    public @NotNull ItemStack extractItem(int slot, int amount, boolean simulate) {
        if (!station.automationOwnerValid() || !validSlot(slot) || amount <= 0
                || !station.automationAllowedOut() || !station.automationExtract(side, slot)) {
            return ItemStack.EMPTY;
        }
        return station.inventory().extractItem(slot, amount, simulate);
    }

    @Override
    public int getSlotLimit(int slot) {
        return validSlot(slot) ? station.inventory().getSlotLimit(slot) : 0;
    }

    @Override
    public boolean isItemValid(int slot, @NotNull ItemStack stack) {
        return station.automationOwnerValid() && validSlot(slot) && !rejectedContainer(stack)
                && station.automationAllowedIn() && station.automationInsert(side, slot, stack);
    }
}
