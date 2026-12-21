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
import net.minecraftforge.items.ItemStackHandler;
import net.minecraftforge.items.SlotItemHandler;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * The open Batch Carrier (1.5.0 §3.4 P0-2): bound to opening hand, hotbar index (when main hand) and the exact server
 * {@link ItemStack} instance. Hydrates with writes disabled, commits dirty edits only after verifying the stack and
 * last-committed contents are unchanged, and invalidates cleanly on replacement, selection change, owner loss, or
 * external mutation so closing an invalid menu never flushes stale state.
 */
public class BatchCarrierMenu extends AbstractContainerMenu {
    public static final int WIDTH = 248, HEIGHT = 234;
    private final InteractionHand hand;
    private final int openedHotbarSlot;
    private final int lockedSlot;
    private final Player player;
    private final ItemStack openedStack;
    private final CarrierContents.Inspection inspection;
    private final boolean writable;
    private final ItemStackHandler handler;
    private final ContainerData preferences = new SimpleContainerData(5);

    private boolean hydrating;
    private boolean dirty;
    private boolean invalidated;
    private List<ItemStack> lastCommittedContents;

    public BatchCarrierMenu(int id, Inventory inventory, InteractionHand hand) {
        super(ModMenus.BATCH_CARRIER.get(), id);
        this.hand = hand;
        this.player = inventory.player;
        this.openedHotbarSlot = hand == InteractionHand.MAIN_HAND ? inventory.selected : -1;
        this.openedStack = inventory.player.getItemInHand(hand);
        this.inspection = CarrierContents.inspect(openedStack);
        this.writable = inspection.writable();
        this.hydrating = true;

        this.handler = new ItemStackHandler(CarrierContents.SLOTS) {
            @Override
            public boolean isItemValid(int slot, @NotNull ItemStack stack) {
                return writable && !invalidated && CarrierContents.accepts(stack);
            }

            @Override
            protected void onContentsChanged(int slot) {
                if (!hydrating && !player.level().isClientSide && writable && !invalidated) {
                    dirty = true;
                }
            }
        };

        List<ItemStack> contents = CarrierContents.read(openedStack);
        for (int i = 0; i < CarrierContents.SLOTS; i++) {
            handler.setStackInSlot(i, contents.get(i).copy());
        }
        this.lastCommittedContents = copySlots(contents);
        this.hydrating = false;

        for (int i = 0; i < CarrierContents.SLOTS; i++) {
            addSlot(new SlotItemHandler(handler, i, 70 + i * 18, 28) {
                @Override
                public boolean mayPlace(@NotNull ItemStack stack) {
                    return writable && !invalidated && stillValid(player) && CarrierContents.accepts(stack);
                }

                @Override
                public boolean mayPickup(Player p) {
                    // Resolvable items that later lost their storage tag remain safely withdrawable when writable.
                    return writable && !invalidated && stillValid(p) && super.mayPickup(p);
                }

                @Override
                public void setChanged() {
                    super.setChanged();
                    if (!hydrating && !player.level().isClientSide && writable && !invalidated) {
                        dirty = true;
                    }
                }
            });
        }
        int locked = -1;
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) addSlot(new Slot(inventory, col + row * 9 + 9, 43 + col * 18, 152 + row * 18));
        }
        for (int col = 0; col < 9; col++) {
            final int hotbarCol = col;
            Slot slot = new Slot(inventory, col, 43 + col * 18, 210) {
                @Override
                public boolean mayPickup(Player p) {
                    return !(hand == InteractionHand.MAIN_HAND && hotbarCol == openedHotbarSlot);
                }

                @Override
                public boolean mayPlace(@NotNull ItemStack stack) {
                    return !(hand == InteractionHand.MAIN_HAND && hotbarCol == openedHotbarSlot);
                }
            };
            addSlot(slot);
            if (hand == InteractionHand.MAIN_HAND && col == openedHotbarSlot) locked = slots.size() - 1;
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

    public int openedHotbarSlot() {
        return openedHotbarSlot;
    }

    public boolean isWritable() {
        return writable && !invalidated;
    }

    @Nullable
    public String readOnlyReason() {
        return inspection.reasonKey();
    }

    /** True when {@code candidate} is the same carrier stack currently opened by this menu. */
    public boolean ownsStack(ItemStack candidate) {
        return !invalidated && candidate != null && !candidate.isEmpty() && candidate == openedStack;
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
        ItemStack live = carrier();
        CarrierContents.Meta meta = CarrierContents.meta(live);
        preferences.set(0, meta.selected());
        preferences.set(1, encodeColorHigh(meta.labelColor()));
        preferences.set(2, encodeColorLow(meta.labelColor()));
        preferences.set(3, meta.emblem());
        preferences.set(4, meta.advanceOnEmpty() ? 1 : 0);
    }

    @Override
    public void clicked(int slotId, int button, ClickType type, Player p) {
        if (!stillValid(p)) return;
        if (slotId == lockedSlot) return;
        if (type == ClickType.SWAP && ((hand == InteractionHand.MAIN_HAND && button == openedHotbarSlot)
                || (hand == InteractionHand.OFF_HAND && button == 40))) {
            return;
        }
        if (!writable && slotId >= 0 && slotId < CarrierContents.SLOTS) return;
        super.clicked(slotId, button, type, p);
        commitIfDirty();
    }

    /**
     * Commits handler edits ONLY when the menu is still bound to the exact opened stack AND the carrier's on-stack
     * contents still match our last committed snapshot (detecting concurrent capability/external mutations).
     */
    private void commitIfDirty() {
        if (player.level().isClientSide || handler == null || hydrating || !dirty || !writable || invalidated) return;
        if (!verifyServerBinding(player)) {
            dirty = false;
            return;
        }
        List<ItemStack> next = new ArrayList<>(CarrierContents.SLOTS);
        for (int i = 0; i < CarrierContents.SLOTS; i++) next.add(handler.getStackInSlot(i).copy());
        if (!CarrierContents.sameSlots(next, lastCommittedContents)) {
            if (!CarrierContents.tryWrite(openedStack, next)) {
                invalidated = true;
                dirty = false;
                return;
            }
            lastCommittedContents = copySlots(next);
            player.getInventory().setChanged();
        }
        dirty = false;
    }

    private boolean verifyServerBinding(Player p) {
        if (invalidated) return false;
        if (p == null || p != player || !p.isAlive() || p.isRemoved()) {
            invalidated = true;
            return false;
        }
        if (hand == InteractionHand.MAIN_HAND && p.getInventory().selected != openedHotbarSlot) {
            invalidated = true;
            return false;
        }
        ItemStack live = p.getItemInHand(hand);
        if (live.isEmpty() || !(live.getItem() instanceof BatchCarrierItem)) {
            invalidated = true;
            return false;
        }
        if (!p.level().isClientSide) {
            if (live != openedStack) {
                invalidated = true;
                return false;
            }
            // Detect external concurrent mutation of contents (e.g. capability/command edit while menu is open).
            if (!CarrierContents.sameSlots(CarrierContents.read(live), lastCommittedContents)) {
                invalidated = true;
                return false;
            }
        }
        return true;
    }

    @Override
    public void broadcastChanges() {
        if (!player.level().isClientSide) {
            if (verifyServerBinding(player)) {
                commitIfDirty();
                refreshPreferences();
            }
        }
        super.broadcastChanges();
    }

    @Override
    public void removed(Player p) {
        // Closing an invalidated menu never flushes stale detached state (§3.4 P0-2).
        if (!player.level().isClientSide && dirty && !invalidated && verifyServerBinding(p)) {
            commitIfDirty();
        }
        dirty = false;
        super.removed(p);
    }

    @Override
    public boolean stillValid(Player p) {
        return verifyServerBinding(p);
    }

    @Override
    public ItemStack quickMoveStack(Player p, int index) {
        if (!writable || !stillValid(p)) return ItemStack.EMPTY;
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
        dirty = true;
        commitIfDirty();
        return original;
    }

    private static List<ItemStack> copySlots(List<ItemStack> source) {
        List<ItemStack> copy = new ArrayList<>(CarrierContents.SLOTS);
        for (int i = 0; i < CarrierContents.SLOTS; i++) {
            copy.add(i < source.size() ? source.get(i).copy() : ItemStack.EMPTY);
        }
        return copy;
    }
}
