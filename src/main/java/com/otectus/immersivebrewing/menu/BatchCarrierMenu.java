package com.otectus.immersivebrewing.menu;

import com.otectus.immersivebrewing.item.BatchCarrierItem;
import com.otectus.immersivebrewing.item.CarrierContents;
import com.otectus.immersivebrewing.registry.ModMenus;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.items.SlotItemHandler;
import org.jetbrains.annotations.NotNull;

/**
 * The open Batch Carrier: six slots written straight into the held carrier. The carrier itself is locked in place while
 * open (no click, swap or drop can move it), so its contents can not be duplicated or lost.
 */
public class BatchCarrierMenu extends AbstractContainerMenu {
    public static final int WIDTH = 248, HEIGHT = 234;
    private final InteractionHand hand;
    private final int lockedSlot;
    private final Player player;
    private final ItemStackHandler handler;
    private final ContainerData preferences = new SimpleContainerData(5);

    public BatchCarrierMenu(int id, Inventory inventory, InteractionHand hand) {
        super(ModMenus.BATCH_CARRIER.get(), id);
        this.hand = hand;
        this.player = inventory.player;
        ItemStack carrier = inventory.player.getItemInHand(hand);
        this.handler = new ItemStackHandler(CarrierContents.SLOTS) {
            @Override
            public boolean isItemValid(int slot, @NotNull ItemStack stack) {
                return CarrierContents.accepts(stack);
            }

            @Override
            protected void onContentsChanged(int slot) {
                save();
            }
        };
        List<ItemStack> contents = CarrierContents.read(carrier);
        for (int i = 0; i < CarrierContents.SLOTS; i++) handler.setStackInSlot(i, contents.get(i));
        for (int i = 0; i < CarrierContents.SLOTS; i++) {
            addSlot(new SlotItemHandler(handler, i, 70 + i * 18, 28) {
                @Override
                public void setChanged() {
                    super.setChanged();
                    save();
                }
            });
        }
        int locked = -1;
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) addSlot(new Slot(inventory, col + row * 9 + 9, 43 + col * 18, 152 + row * 18));
        }
        for (int col = 0; col < 9; col++) {
            Slot slot = new Slot(inventory, col, 43 + col * 18, 210) {
                @Override
                public boolean mayPickup(Player p) {
                    return !(getItem().getItem() instanceof BatchCarrierItem) || hand != InteractionHand.MAIN_HAND || getContainerSlot() != p.getInventory().selected;
                }
            };
            addSlot(slot);
            if (hand == InteractionHand.MAIN_HAND && col == inventory.selected) locked = slots.size() - 1;
        }
        this.lockedSlot = locked;
        refreshPreferences();
        addDataSlots(preferences);
    }

    public static BatchCarrierMenu fromNetwork(int id, Inventory inventory, FriendlyByteBuf buf) {
        return new BatchCarrierMenu(id, inventory, buf.readEnum(InteractionHand.class));
    }

    public InteractionHand hand() {
        return hand;
    }

    public ItemStack carrier() {
        return player.getItemInHand(hand);
    }

    public int selected() { return preferences.get(0); }
    public int labelColor() { return decodeColor(preferences.get(1), preferences.get(2)); }
    public int emblem() { return preferences.get(3); }
    public boolean advanceOnEmpty() { return preferences.get(4) != 0; }

    public int containerDataCount() { return preferences.getCount(); }
    public int containerData(int index) { return preferences.get(index); }

    public static int encodeColorHigh(int rgb) { return (rgb >>> 12) & 0xFFF; }
    public static int encodeColorLow(int rgb) { return rgb & 0xFFF; }
    public static int decodeColor(int high, int low) { return ((high & 0xFFF) << 12) | (low & 0xFFF); }

    private void refreshPreferences() {
        CarrierContents.Meta meta = CarrierContents.meta(carrier());
        preferences.set(0, meta.selected());
        preferences.set(1, encodeColorHigh(meta.labelColor()));
        preferences.set(2, encodeColorLow(meta.labelColor()));
        preferences.set(3, meta.emblem());
        preferences.set(4, meta.advanceOnEmpty() ? 1 : 0);
    }

    @Override
    public void clicked(int slotId, int button, ClickType type, Player p) {
        if (slotId == lockedSlot) return;
        if (type == ClickType.SWAP && (hand == InteractionHand.MAIN_HAND && button == p.getInventory().selected || hand == InteractionHand.OFF_HAND && button == 40)) return;
        super.clicked(slotId, button, type, p);
    }

    /** Writes the live slots back into the held carrier (server side only; the client copy follows by sync). */
    private void save() {
        if (player.level().isClientSide || handler == null) return;
        ItemStack carrier = player.getItemInHand(hand);
        if (!(carrier.getItem() instanceof BatchCarrierItem)) return;
        List<ItemStack> contents = new java.util.ArrayList<>();
        for (int i = 0; i < CarrierContents.SLOTS; i++) contents.add(handler.getStackInSlot(i).copy());
        CarrierContents.write(carrier, contents);
    }

    @Override
    public void broadcastChanges() {
        save();
        if (!player.level().isClientSide) refreshPreferences();
        super.broadcastChanges();
    }

    @Override
    public void removed(Player p) {
        save();
        super.removed(p);
    }

    @Override
    public boolean stillValid(Player p) {
        return p.getItemInHand(hand).getItem() instanceof BatchCarrierItem;
    }

    @Override
    public ItemStack quickMoveStack(Player p, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem() || index == lockedSlot) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        ItemStack original = stack.copy();
        if (index < CarrierContents.SLOTS) {
            if (!moveItemStackTo(stack, CarrierContents.SLOTS, slots.size(), true)) return ItemStack.EMPTY;
        } else {
            if (!CarrierContents.accepts(stack) || !moveItemStackTo(stack, 0, CarrierContents.SLOTS, false)) return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) slot.set(ItemStack.EMPTY);
        else slot.setChanged();
        return original;
    }
}
