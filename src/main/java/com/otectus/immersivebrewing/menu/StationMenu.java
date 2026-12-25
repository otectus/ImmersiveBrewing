package com.otectus.immersivebrewing.menu;

import com.otectus.immersivebrewing.blockentity.StationBlockEntity;
import com.otectus.immersivebrewing.config.ServerConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.SlotItemHandler;
import org.jetbrains.annotations.Nullable;

/**
 * Base menu of a station. Every slot is backed by the station's own {@code StationInventory}, so clicks, shift-clicks,
 * drags and hotbar swaps all pass through the station's placement and reservation rules (spec 5.3).
 */
public abstract class StationMenu extends AbstractContainerMenu {
    protected final BlockPos pos;
    @Nullable
    protected final StationBlockEntity station;
    protected final int stationSlots;
    /**
     * Stands in for the station's inventory on a client that has not received the block entity yet (a station placed a
     * moment before its menu opened): the menu still has the server's slot layout, so the contents the server sends land
     * in the right slots instead of overflowing the player's.
     */
    @Nullable
    private final net.neoforged.neoforge.items.ItemStackHandler placeholder;

    protected StationMenu(@Nullable MenuType<?> type, int id, Inventory inventory, BlockPos pos, int stationSlots) {
        super(type, id);
        this.pos = pos;
        this.station = inventory.player.level().getBlockEntity(pos) instanceof StationBlockEntity be ? be : null;
        this.stationSlots = stationSlots;
        this.placeholder = station == null ? new net.neoforged.neoforge.items.ItemStackHandler(stationSlots) : null;
        if (inventory.player instanceof ServerPlayer sp && station != null && sp.connection != null) {
            var pkt = station.getUpdatePacket();
            if (pkt != null) sp.connection.send(pkt);
        }
    }

    public BlockPos pos() {
        return pos;
    }

    @Nullable
    public StationBlockEntity station() {
        return station;
    }

    protected void addStationSlot(int index, int x, int y, boolean takeOnly) {
        if (station == null) {
            addSlot(new SlotItemHandler(placeholder, index, x, y));
            return;
        }
        StationBlockEntity owner = station;
        addSlot(new SlotItemHandler(station.inventory(), index, x, y) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return !takeOnly && super.mayPlace(stack);
            }

            @Override
            public boolean mayPickup(Player player) {
                return owner.canTake(index) && super.mayPickup(player);
            }

            @Override
            public void setChanged() {
                // Menus grow and shrink the live stack in place; tell the station so it saves, syncs and updates comparators.
                super.setChanged();
                owner.slotChanged(index);
            }
        });
    }

    protected void addPlayerSlots(Inventory inventory, int x, int y) {
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) addSlot(new Slot(inventory, col + row * 9 + 9, x + col * 18, y + row * 18));
        }
        for (int col = 0; col < 9; col++) addSlot(new Slot(inventory, col, x + col * 18, y + 58));
    }

    @Override
    public boolean stillValid(Player player) {
        if (station == null || station.isRemoved() || player.level().getBlockEntity(pos) != station) return false;
        double max = ServerConfig.get(ServerConfig.MAX_STATION_DISTANCE) + 2;
        return player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) <= max * max;
    }

    /** One acknowledgment per accepted player transaction, including drag, swap and shift-click. */
    @Override
    public void clicked(int slotId, int button, net.minecraft.world.inventory.ClickType type, Player player) {
        if (!(player instanceof ServerPlayer) || station == null || !stillValid(player)) {
            super.clicked(slotId, button, type, player);
            return;
        }
        ItemStack[] before = new ItemStack[stationSlots];
        for (int i = 0; i < stationSlots; i++) before[i] = slots.get(i).getItem().copy();
        super.clicked(slotId, button, type, player);
        boolean changed = false, inserted = false;
        for (int i = 0; i < stationSlots; i++) {
            ItemStack after = slots.get(i).getItem();
            if (!ItemStack.matches(before[i], after)) {
                changed = true;
                inserted |= !after.isEmpty() && (!ItemStack.isSameItemSameComponents(before[i], after) || after.getCount() > before[i].getCount());
            }
        }
        if (changed) station.effect(inserted
                ? com.otectus.immersivebrewing.network.packet.StationEffectEvent.Kind.LOAD
                : com.otectus.immersivebrewing.network.packet.StationEffectEvent.Kind.COLLECT,
                station.visual().jobId(), station.visual().simulationStep(), 0, 0);
    }

    /** Station slot indices a stack moved from the player inventory should try, in order. */
    protected abstract int[] routeFor(ItemStack stack);

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem() || !slot.mayPickup(player)) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        ItemStack original = stack.copy();
        if (index < stationSlots) {
            if (!moveItemStackTo(stack, stationSlots, slots.size(), true)) return ItemStack.EMPTY;
        } else {
            boolean moved = false;
            for (int target : routeFor(stack)) {
                if (stack.isEmpty()) break;
                if (moveItemStackTo(stack, target, target + 1, false)) moved = true;
            }
            if (!moved) return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) slot.set(ItemStack.EMPTY);
        else slot.setChanged();
        return original;
    }

    /** Menu ID sentinel for planner requests launched from the hands-on working view (paired with a positive focus epoch). */
    public static final int FOCUS_MENU_ID = -1;

    /** Menu/focus ownership context verified on server-bound station and planner packets (Protocol 10 §3.6). */
    public record OpenContext(int menuId, int focusEpoch) {
        public static OpenContext forMenu(int menuId) {
            return new OpenContext(Math.max(0, menuId), 0);
        }

        public static OpenContext forFocus(int focusEpoch) {
            return new OpenContext(FOCUS_MENU_ID, Math.max(0, focusEpoch));
        }

        public boolean isFocus() {
            return menuId == FOCUS_MENU_ID;
        }
    }

    /**
     * Resolves the station a player is legitimately interacting with for an explicit menu ID or working-view focus epoch.
     * A real drawer requires {@code menuId >= 0} matching {@code player.containerMenu.containerId} and {@code stillValid}.
     * A working-view planner uses {@code menuId == -1} paired with a positive {@code focusEpoch} matching
     * {@link com.otectus.immersivebrewing.interaction.WorkshopPresence#epoch(java.util.UUID)}.
     */
    @Nullable
    public static StationBlockEntity openStation(ServerPlayer player, BlockPos pos, int menuId, int focusEpoch) {
        if (menuId >= 0) {
            if (player.containerMenu instanceof StationMenu menu
                    && menu.containerId == menuId
                    && menu.pos.equals(pos)
                    && menu.station != null
                    && menu.stillValid(player)) {
                return menu.station;
            }
            return null;
        }
        if (menuId == FOCUS_MENU_ID && focusEpoch > 0) {
            if (com.otectus.immersivebrewing.interaction.WorkshopPresence.at(player, pos)
                    && com.otectus.immersivebrewing.interaction.WorkshopPresence.epoch(player.getUUID()) == focusEpoch
                    && player.level().isLoaded(pos)
                    && player.level().getBlockEntity(pos) instanceof StationBlockEntity station
                    && !station.isRemoved()) {
                double max = Math.max(ServerConfig.get(ServerConfig.MAX_STATION_DISTANCE) + 2,
                        com.otectus.immersivebrewing.interaction.WorkshopPresence.viewReach());
                if (player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) <= max * max) {
                    return station;
                }
            }
        }
        return null;
    }

    /**
     * Server-internal resolution without a wire context (e.g. Notebook repeat shortcut or internal commands).
     */
    @Nullable
    public static StationBlockEntity openStation(ServerPlayer player, BlockPos pos) {
        if (player.containerMenu instanceof StationMenu menu && menu.pos.equals(pos) && menu.station != null && menu.stillValid(player)) {
            return menu.station;
        }
        // The hands-on working view counts like an open menu: the same station, opened by an ordinary use, still in reach.
        if (com.otectus.immersivebrewing.interaction.WorkshopPresence.at(player, pos) && player.level().isLoaded(pos)
                && player.level().getBlockEntity(pos) instanceof StationBlockEntity station && !station.isRemoved()) {
            double max = ServerConfig.get(ServerConfig.MAX_STATION_DISTANCE) + 2;
            if (player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) <= max * max) return station;
        }
        return null;
    }
}
