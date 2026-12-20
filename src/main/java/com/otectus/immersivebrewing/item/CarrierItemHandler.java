package com.otectus.immersivebrewing.item;

import com.otectus.immersivebrewing.config.ServerConfig;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * The narrow item handler of a Batch Carrier stack: six slots, potion containers only, item stack limits respected,
 * every change written straight back to the carrier's NBT. Simulation never writes.
 */
public final class CarrierItemHandler implements IItemHandler {
    private final ItemStack carrier;

    public CarrierItemHandler(ItemStack carrier) {
        this.carrier = carrier;
    }

    private boolean accessible() {
        return !carrier.isEmpty() && carrier.getItem() instanceof BatchCarrierItem;
    }

    @Override
    public int getSlots() {
        return CarrierContents.SLOTS;
    }

    @Override
    public @NotNull ItemStack getStackInSlot(int slot) {
        if (slot < 0 || slot >= CarrierContents.SLOTS || !accessible()) return ItemStack.EMPTY;
        return CarrierContents.read(carrier).get(slot);
    }

    @Override
    public @NotNull ItemStack insertItem(int slot, @NotNull ItemStack stack, boolean simulate) {
        if (!accessible() || !ServerConfig.get(ServerConfig.ALLOW_AUTOMATION_INPUTS)
                || stack.isEmpty() || slot < 0 || slot >= CarrierContents.SLOTS || !isItemValid(slot, stack)) {
            return stack;
        }
        List<ItemStack> contents = CarrierContents.read(carrier);
        ItemStack existing = contents.get(slot);
        int limit = Math.min(getSlotLimit(slot), stack.getMaxStackSize());
        if (!existing.isEmpty()) {
            if (!ItemStack.isSameItemSameComponents(existing, stack)) return stack;
            limit -= existing.getCount();
        }
        if (limit <= 0) return stack;
        int moved = Math.min(limit, stack.getCount());
        if (!simulate) {
            contents.set(slot, existing.isEmpty() ? stack.copyWithCount(moved) : existing.copyWithCount(existing.getCount() + moved));
            CarrierContents.write(carrier, contents);
        }
        return moved == stack.getCount() ? ItemStack.EMPTY : stack.copyWithCount(stack.getCount() - moved);
    }

    @Override
    public @NotNull ItemStack extractItem(int slot, int amount, boolean simulate) {
        if (!accessible() || !ServerConfig.get(ServerConfig.ALLOW_AUTOMATION_OUTPUTS)
                || amount <= 0 || slot < 0 || slot >= CarrierContents.SLOTS) {
            return ItemStack.EMPTY;
        }
        List<ItemStack> contents = CarrierContents.read(carrier);
        ItemStack existing = contents.get(slot);
        if (existing.isEmpty()) return ItemStack.EMPTY;
        int moved = Math.min(amount, existing.getCount());
        if (!simulate) {
            contents.set(slot, moved == existing.getCount() ? ItemStack.EMPTY : existing.copyWithCount(existing.getCount() - moved));
            CarrierContents.write(carrier, contents);
        }
        return existing.copyWithCount(moved);
    }

    @Override
    public int getSlotLimit(int slot) {
        return 64;
    }

    @Override
    public boolean isItemValid(int slot, @NotNull ItemStack stack) {
        return accessible() && ServerConfig.get(ServerConfig.ALLOW_AUTOMATION_INPUTS) && CarrierContents.accepts(stack);
    }
}
