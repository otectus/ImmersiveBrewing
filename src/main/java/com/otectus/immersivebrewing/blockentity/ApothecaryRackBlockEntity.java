package com.otectus.immersivebrewing.blockentity;

import com.otectus.immersivebrewing.config.ServerConfig;
import com.otectus.immersivebrewing.item.CarrierContents;
import com.otectus.immersivebrewing.menu.ApothecaryRackMenu;
import com.otectus.immersivebrewing.network.ModNetwork;
import com.otectus.immersivebrewing.potion.BrewingMetadata;
import com.otectus.immersivebrewing.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Containers;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemStackHandler;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** Six independent exact stacks, six reservation ghosts and short shelf labels. No ticker: sync happens on edits only. */
public class ApothecaryRackBlockEntity extends BlockEntity implements MenuProvider {
    public static final int SCHEMA = 1;
    public static final int SLOTS = 6;
    public static final int MAX_LABEL = 16;
    /** Item NBT compound holding an opaque future-schema rack payload across ordinary break/explosion/replacement (§3.3). */
    public static final String OPAQUE_ITEM_KEY = "immersive_brewing_rack_opaque";

    private final List<ItemStack> filters = emptyStacks();
    private final String[] labels = new String[SLOTS];
    private final ItemStackHandler inventory = new ItemStackHandler(SLOTS) {
        @Override public boolean isItemValid(int slot, @NotNull ItemStack stack) {
            return readable() && CarrierContents.accepts(stack) && filterMatches(slot, stack);
        }
        @Override public int getSlotLimit(int slot) { return 64; }
        @Override protected void onContentsChanged(int slot) {
            if (!batchingUpdates) contentChanged();
        }
    };
    private boolean batchingUpdates;
    private LazyOptional<IItemHandler> itemHandler = LazyOptional.of(RackAutomationHandler::new);
    @Nullable private CompoundTag futurePayload;
    private boolean dropped;
    private long displayRevision;

    private static final int RACK_PREVIEW_TTL_TICKS = 200;

    private record BoundRackPreview(
            ApothecaryRackMenu menu,
            BlockPos pos,
            int menuId,
            int request,
            com.otectus.immersivebrewing.network.packet.RackTransferC2S.Direction direction,
            int carrierSlot,
            List<ItemStack> shelves,
            List<ItemStack> filters,
            @Nullable com.otectus.immersivebrewing.integration.curios.CuriosCarrierCompat.EquippedCarrier curioHandle,
            ItemStack carrierStack,
            long expiresTick) {}

    private static final java.util.Map<java.util.UUID, BoundRackPreview> RACK_PREVIEWS = new java.util.HashMap<>();

    public static void forgetRackPreview(java.util.UUID playerId) {
        RACK_PREVIEWS.remove(playerId);
    }

    public static void clearRackPreviews() {
        RACK_PREVIEWS.clear();
    }
    public long displayRevision() { return displayRevision; }
    public static java.util.function.Consumer<ApothecaryRackBlockEntity> clientRemoved = rack -> {};
    @Override public void setRemoved() {
        if (level != null && level.isClientSide) clientRemoved.accept(this);
        super.setRemoved();
    }

    public ApothecaryRackBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.APOTHECARY_RACK.get(), pos, state);
    }

    public ItemStackHandler inventory() { return inventory; }
    public boolean readable() { return futurePayload == null; }

    public ItemStack filter(int slot) {
        return slot < 0 || slot >= SLOTS ? ItemStack.EMPTY : filters.get(slot).copy();
    }

    public boolean setFilter(int slot, ItemStack stack) {
        if (!readable() || slot < 0 || slot >= SLOTS || (!stack.isEmpty() && !CarrierContents.accepts(stack))) return false;
        ItemStack existing = inventory.getStackInSlot(slot);
        ItemStack ghost = stack.isEmpty() ? ItemStack.EMPTY : stack.copyWithCount(Math.max(1, stack.getCount()));
        if (!existing.isEmpty() && !ghost.isEmpty() && !ItemStack.isSameItemSameTags(existing, ghost)) return false;
        filters.set(slot, ghost);
        contentChanged();
        return true;
    }

    private boolean filterMatches(int slot, ItemStack stack) {
        ItemStack filter = filters.get(slot);
        return filter.isEmpty() || ItemStack.isSameItemSameTags(filter, stack);
    }

    public String label(int slot) {
        if (slot < 0 || slot >= SLOTS) return "";
        String explicit = labels[slot];
        if (explicit != null && !explicit.isEmpty()) return explicit;
        return BrewingMetadata.read(inventory.getStackInSlot(slot)).map(BrewingMetadata::label).orElse("");
    }

    public boolean setLabel(int slot, String label) {
        if (!readable() || slot < 0 || slot >= SLOTS || !BrewingMetadata.Text.valid(label, MAX_LABEL)) return false;
        labels[slot] = label.isBlank() ? null : label.strip();
        contentChanged();
        return true;
    }

    private record TransferPlan(int movable, int remaining, int firstBlockingShelf, String reasonKey,
                                List<ItemStack> finalShelves, List<ItemStack> finalCarrierContents) {}

    @Nullable
    private static ItemStack resolveCarrierStack(ServerPlayer player, int carrierSlot) {
        if (carrierSlot >= 0 && carrierSlot < 36) {
            ItemStack s = player.getInventory().getItem(carrierSlot);
            return s.getItem() instanceof com.otectus.immersivebrewing.item.BatchCarrierItem ? s : null;
        }
        if (carrierSlot == BatchStaging.OFFHAND_CARRIER) {
            ItemStack s = player.getOffhandItem();
            return s.getItem() instanceof com.otectus.immersivebrewing.item.BatchCarrierItem ? s : null;
        }
        if (carrierSlot == BatchStaging.CURIOS_CARRIER) {
            var equipped = com.otectus.immersivebrewing.integration.curios.CuriosCarrierCompat.findEquippedCarrier(player);
            return equipped != null && equipped.stack().getItem() instanceof com.otectus.immersivebrewing.item.BatchCarrierItem
                    ? equipped.stack() : null;
        }
        return null;
    }

    private TransferPlan dryRunTransfer(ItemStack carrier, com.otectus.immersivebrewing.network.packet.RackTransferC2S.Direction direction) {
        List<ItemStack> shelves = new ArrayList<>(SLOTS);
        for (int i = 0; i < SLOTS; i++) shelves.add(inventory.getStackInSlot(i).copy());
        List<ItemStack> contents = CarrierContents.read(carrier);
        int movable = 0;
        int remaining = 0;
        int firstBlocking = -1;
        if (direction == com.otectus.immersivebrewing.network.packet.RackTransferC2S.Direction.PACK) {
            for (int slot = 0; slot < SLOTS; slot++) {
                ItemStack source = shelves.get(slot);
                if (source.isEmpty()) continue;
                ItemStack left = source.copy();
                for (int c = 0; c < CarrierContents.SLOTS && !left.isEmpty(); c++) {
                    ItemStack target = contents.get(c);
                    if (target.isEmpty()) {
                        int n = Math.min(left.getCount(), left.getMaxStackSize());
                        contents.set(c, left.copyWithCount(n));
                        left.shrink(n);
                    } else if (ItemStack.isSameItemSameTags(target, left)) {
                        int n = Math.min(left.getCount(), target.getMaxStackSize() - target.getCount());
                        if (n > 0) {
                            contents.set(c, target.copyWithCount(target.getCount() + n));
                            left.shrink(n);
                        }
                    }
                }
                int delta = source.getCount() - left.getCount();
                if (delta > 0) {
                    shelves.set(slot, left);
                    movable += delta;
                }
                if (!left.isEmpty()) {
                    remaining += left.getCount();
                    if (firstBlocking < 0) firstBlocking = slot;
                }
            }
            String reason = movable > 0
                    ? (remaining > 0 ? "screen.immersive_brewing.rack.preview.partial" : "")
                    : (remaining > 0 ? "screen.immersive_brewing.rack.preview.carrier_full" : "screen.immersive_brewing.rack.preview.empty");
            return new TransferPlan(Math.min(384, movable), Math.min(384, remaining), firstBlocking, reason, shelves, contents);
        } else {
            // RESTOCK: preserve occupied shelves; filtered empty shelves get first refusal, then unfiltered empty shelves.
            for (int pass = 0; pass < 2; pass++) {
                for (int slot = 0; slot < SLOTS; slot++) {
                    if (!shelves.get(slot).isEmpty()) continue;
                    ItemStack wanted = filters.get(slot);
                    if ((pass == 0) == wanted.isEmpty()) continue;
                    int sourceSlot = -1;
                    for (int c = 0; c < CarrierContents.SLOTS; c++) {
                        ItemStack candidate = contents.get(c);
                        if (!candidate.isEmpty() && CarrierContents.accepts(candidate)
                                && (wanted.isEmpty() || ItemStack.isSameItemSameTags(wanted, candidate))) {
                            sourceSlot = c;
                            break;
                        }
                    }
                    if (sourceSlot < 0) {
                        if (!wanted.isEmpty() && firstBlocking < 0) firstBlocking = slot;
                        continue;
                    }
                    ItemStack source = contents.get(sourceSlot);
                    int limit = source.getMaxStackSize();
                    int count = wanted.isEmpty() ? source.getCount() : Math.min(source.getCount(), Math.max(1, wanted.getCount()));
                    count = Math.min(count, limit);
                    if (count <= 0) continue;
                    shelves.set(slot, source.copyWithCount(count));
                    contents.set(sourceSlot, source.copyWithCount(source.getCount() - count));
                    movable += count;
                }
            }
            for (ItemStack left : contents) if (!left.isEmpty()) remaining += left.getCount();
            if (movable == 0 && firstBlocking < 0) {
                for (int slot = 0; slot < SLOTS; slot++) {
                    if (!shelves.get(slot).isEmpty()) { firstBlocking = slot; break; }
                }
            }
            String reason = movable > 0 ? ""
                    : (remaining == 0 ? "screen.immersive_brewing.rack.preview.carrier_empty" : "screen.immersive_brewing.rack.preview.no_matching_shelf");
            return new TransferPlan(Math.min(384, movable), Math.min(384, remaining), firstBlocking, reason, shelves, contents);
        }
    }

    /** Server-bound 200-tick preview & commit transaction for menu-initiated rack transfers (Protocol 10 §3.4, §3.6). */
    public void handleRackTransfer(ServerPlayer player, ApothecaryRackMenu menu,
                                   com.otectus.immersivebrewing.network.packet.RackTransferC2S msg) {
        if (!readable()) {
            ModNetwork.sendTo(player, new com.otectus.immersivebrewing.network.packet.RackPreviewS2C(
                    worldPosition, msg.menuId(), msg.request(), msg.direction(), msg.carrierSlot(),
                    0, 0, -1, "recovery.immersive_brewing.newer_schema"));
            return;
        }
        com.otectus.immersivebrewing.integration.curios.CuriosCarrierCompat.EquippedCarrier liveCurio =
                msg.carrierSlot() == BatchStaging.CURIOS_CARRIER
                        ? com.otectus.immersivebrewing.integration.curios.CuriosCarrierCompat.findEquippedCarrier(player)
                        : null;
        ItemStack carrier = msg.carrierSlot() == BatchStaging.CURIOS_CARRIER
                ? (liveCurio != null && liveCurio.stack().getItem() instanceof com.otectus.immersivebrewing.item.BatchCarrierItem ? liveCurio.stack() : null)
                : resolveCarrierStack(player, msg.carrierSlot());
        if (carrier == null || !CarrierContents.isWritable(carrier)) {
            RACK_PREVIEWS.remove(player.getUUID());
            String why = carrier == null ? "staging.immersive_brewing.carrier_missing" : "notice.immersive_brewing.carrier.equip.unreadable_data";
            ModNetwork.sendTo(player, new com.otectus.immersivebrewing.network.packet.RackPreviewS2C(
                    worldPosition, msg.menuId(), msg.request(), msg.direction(), msg.carrierSlot(),
                    0, 0, -1, why));
            if (msg.commit()) ModNetwork.notice(player, Component.translatable(why), true);
            return;
        }
        long now = player.server == null ? 0L : player.server.getTickCount();
        if (!msg.commit()) {
            TransferPlan plan = dryRunTransfer(carrier, msg.direction());
            List<ItemStack> shelfSnap = new ArrayList<>(SLOTS);
            List<ItemStack> filterSnap = new ArrayList<>(SLOTS);
            for (int i = 0; i < SLOTS; i++) {
                shelfSnap.add(inventory.getStackInSlot(i).copy());
                filterSnap.add(filters.get(i).copy());
            }
            RACK_PREVIEWS.put(player.getUUID(), new BoundRackPreview(
                    menu, worldPosition.immutable(), msg.menuId(), msg.request(), msg.direction(), msg.carrierSlot(),
                    List.copyOf(shelfSnap), List.copyOf(filterSnap), liveCurio, carrier.copy(), now + RACK_PREVIEW_TTL_TICKS));
            ModNetwork.sendTo(player, new com.otectus.immersivebrewing.network.packet.RackPreviewS2C(
                    worldPosition, msg.menuId(), msg.request(), msg.direction(), msg.carrierSlot(),
                    plan.movable(), plan.remaining(), plan.firstBlockingShelf(), plan.reasonKey()));
            return;
        }
        if (!BatchStaging.tryBeginTransaction(player.getUUID())) {
            ModNetwork.notice(player, Component.translatable("notice.immersive_brewing.busy"), true);
            return;
        }
        try {
            BoundRackPreview bound = RACK_PREVIEWS.remove(player.getUUID());
            boolean valid = bound != null
                    && now <= bound.expiresTick()
                    && bound.menu() == menu
                    && bound.menuId() == msg.menuId()
                    && bound.pos().equals(worldPosition)
                    && bound.request() == msg.request()
                    && bound.direction() == msg.direction()
                    && bound.carrierSlot() == msg.carrierSlot()
                    && ItemStack.matches(bound.carrierStack(), carrier);
            if (valid && msg.carrierSlot() == BatchStaging.CURIOS_CARRIER) {
                valid = bound.curioHandle() != null && liveCurio != null
                        && bound.curioHandle().identifier().equals(liveCurio.identifier())
                        && bound.curioHandle().index() == liveCurio.index();
            }
            if (valid) {
                for (int i = 0; i < SLOTS; i++) {
                    if (!ItemStack.matches(bound.shelves().get(i), inventory.getStackInSlot(i))
                            || !ItemStack.matches(bound.filters().get(i), filters.get(i))) {
                        valid = false;
                        break;
                    }
                }
            }
            if (!valid) {
                ModNetwork.notice(player, Component.translatable("staging.immersive_brewing.changed"), true);
                TransferPlan fresh = dryRunTransfer(carrier, msg.direction());
                ModNetwork.sendTo(player, new com.otectus.immersivebrewing.network.packet.RackPreviewS2C(
                        worldPosition, msg.menuId(), msg.request(), msg.direction(), msg.carrierSlot(),
                        fresh.movable(), fresh.remaining(), fresh.firstBlockingShelf(), "staging.immersive_brewing.changed"));
                return;
            }
            TransferPlan plan = dryRunTransfer(carrier, msg.direction());
            if (plan.movable() <= 0) {
                ModNetwork.sendTo(player, new com.otectus.immersivebrewing.network.packet.RackPreviewS2C(
                        worldPosition, msg.menuId(), msg.request(), msg.direction(), msg.carrierSlot(),
                        0, plan.remaining(), plan.firstBlockingShelf(), plan.reasonKey()));
                return;
            }
            // Commit external Curios slot FIRST on the originally captured slot handle; fail closed before touching shelves.
            if (msg.carrierSlot() == BatchStaging.CURIOS_CARRIER) {
                ItemStack updated = bound.carrierStack().copy();
                if (!CarrierContents.tryWrite(updated, plan.finalCarrierContents())) {
                    ModNetwork.notice(player, Component.translatable("notice.immersive_brewing.carrier.equip.unreadable_data"), true);
                    return;
                }
                var status = bound.curioHandle().tryCommit(player, bound.carrierStack(), updated);
                if (status != com.otectus.immersivebrewing.integration.curios.CuriosCarrierCompat.CommitStatus.COMMITTED) {
                    ModNetwork.notice(player, Component.translatable("staging.immersive_brewing.changed"), true);
                    return;
                }
            } else {
                if (!CarrierContents.tryWrite(carrier, plan.finalCarrierContents())) {
                    ModNetwork.notice(player, Component.translatable("notice.immersive_brewing.carrier.equip.unreadable_data"), true);
                    return;
                }
            }
            batchingUpdates = true;
            try {
                for (int i = 0; i < SLOTS; i++) {
                    inventory.setStackInSlot(i, plan.finalShelves().get(i).copy());
                }
            } finally {
                batchingUpdates = false;
            }
            contentChanged();
            player.getInventory().setChanged();
            menu.broadcastChanges();
            boolean packing = msg.direction() == com.otectus.immersivebrewing.network.packet.RackTransferC2S.Direction.PACK;
            ModNetwork.notice(player, Component.translatable(packing
                    ? "notice.immersive_brewing.rack.remaining" : "notice.immersive_brewing.rack.transferred", plan.movable()), false);
            ItemStack afterCarrier = resolveCarrierStack(player, msg.carrierSlot());
            TransferPlan after = afterCarrier != null ? dryRunTransfer(afterCarrier, msg.direction())
                    : new TransferPlan(0, 0, -1, "staging.immersive_brewing.carrier_missing", List.of(), List.of());
            ModNetwork.sendTo(player, new com.otectus.immersivebrewing.network.packet.RackPreviewS2C(
                    worldPosition, msg.menuId(), msg.request(), msg.direction(), msg.carrierSlot(),
                    after.movable(), after.remaining(), after.firstBlockingShelf(), after.reasonKey()));
        } finally {
            BatchStaging.endTransaction(player.getUUID());
        }
    }

    /** Rack -> carrier when anything is displayed; otherwise carrier -> rack using exact reservation ghosts. */
    public int exchangeWithCarrier(Player player, ItemStack carrier) {
        if (!readable() || !CarrierContents.isWritable(carrier)) return 0;
        boolean packing = hasContents();
        int moved = packing ? packInto(carrier) : restockFrom(carrier);
        if (player instanceof ServerPlayer sp) ModNetwork.notice(sp, Component.translatable(packing
                ? "notice.immersive_brewing.rack.remaining" : "notice.immersive_brewing.rack.transferred", moved), moved == 0);
        return moved;
    }

    /** Conservation-safe packing: commit each source only after its exact remainder is known, batching updates once. */
    public int packInto(ItemStack carrier) {
        if (!readable() || !CarrierContents.isWritable(carrier)) return 0;
        List<ItemStack> contents = CarrierContents.read(carrier);
        int moved = 0;
        batchingUpdates = true;
        try {
            for (int slot = 0; slot < SLOTS; slot++) {
                ItemStack source = inventory.getStackInSlot(slot);
                if (source.isEmpty()) continue;
                ItemStack left = source.copy();
                for (int c = 0; c < CarrierContents.SLOTS && !left.isEmpty(); c++) {
                    ItemStack target = contents.get(c);
                    if (target.isEmpty()) {
                        int n = Math.min(left.getCount(), left.getMaxStackSize());
                        contents.set(c, left.copyWithCount(n));
                        left.shrink(n);
                    } else if (ItemStack.isSameItemSameTags(target, left)) {
                        int n = Math.min(left.getCount(), target.getMaxStackSize() - target.getCount());
                        if (n > 0) {
                            contents.set(c, target.copyWithCount(target.getCount() + n));
                            left.shrink(n);
                        }
                    }
                }
                int delta = source.getCount() - left.getCount();
                if (delta > 0) {
                    inventory.setStackInSlot(slot, left);
                    moved += delta;
                }
            }
        } finally {
            batchingUpdates = false;
        }
        if (moved > 0) {
            CarrierContents.write(carrier, contents);
            contentChanged();
        }
        return moved;
    }

    public int restockFrom(ItemStack carrier) {
        if (!readable() || !CarrierContents.isWritable(carrier)) return 0;
        List<ItemStack> contents = CarrierContents.read(carrier);
        int moved = 0;
        // Reservations get first refusal. Otherwise an earlier generic empty shelf can consume the only exact stack
        // intended for a later labelled/filter slot, leaving the visible loadout promise unfulfilled.
        batchingUpdates = true;
        try {
            for (int pass = 0; pass < 2; pass++) {
                for (int slot = 0; slot < SLOTS; slot++) {
                    if (!inventory.getStackInSlot(slot).isEmpty()) continue;
                    ItemStack wanted = filters.get(slot);
                    if ((pass == 0) == wanted.isEmpty()) continue;
                    int sourceSlot = -1;
                    for (int c = 0; c < CarrierContents.SLOTS; c++) {
                        ItemStack candidate = contents.get(c);
                        if (!candidate.isEmpty() && CarrierContents.accepts(candidate)
                                && (wanted.isEmpty() || ItemStack.isSameItemSameTags(wanted, candidate))) {
                            sourceSlot = c;
                            break;
                        }
                    }
                    if (sourceSlot < 0) continue;
                    ItemStack source = contents.get(sourceSlot);
                    int limit = source.getMaxStackSize();
                    int count = wanted.isEmpty() ? source.getCount() : Math.min(source.getCount(), Math.max(1, wanted.getCount()));
                    count = Math.min(count, limit);
                    ItemStack insert = source.copyWithCount(count);
                    if (!inventory.insertItem(slot, insert, true).isEmpty()) continue;
                    inventory.setStackInSlot(slot, insert);
                    contents.set(sourceSlot, source.copyWithCount(source.getCount() - count));
                    moved += count;
                }
            }
        } finally {
            batchingUpdates = false;
        }
        if (moved > 0) {
            CarrierContents.write(carrier, contents);
            contentChanged();
        }
        return moved;
    }

    private boolean hasContents() {
        for (int i = 0; i < SLOTS; i++) if (!inventory.getStackInSlot(i).isEmpty()) return true;
        return false;
    }

    public int comparatorSignal() {
        int occupied = 0;
        for (int i = 0; i < SLOTS; i++) if (!inventory.getStackInSlot(i).isEmpty()) occupied++;
        return occupied == 0 ? 0 : Math.max(1, Math.round(15F * occupied / SLOTS));
    }

    /** Marks the single opaque rack drop as emitted so breaking/exploding never duplicates it. */
    public boolean markOpaqueDropped() {
        if (dropped) return false;
        dropped = true;
        return true;
    }

    /** Creates the single Apothecary Rack item carrying the untouched opaque future payload (§3.3). */
    public ItemStack createOpaqueRackItem() {
        ItemStack stack = new ItemStack(com.otectus.immersivebrewing.registry.ModItems.APOTHECARY_RACK.get());
        if (futurePayload != null) {
            CompoundTag payload = new CompoundTag();
            for (String key : futurePayload.getAllKeys()) {
                if ("id".equals(key) || "x".equals(key) || "y".equals(key) || "z".equals(key)) continue;
                Tag value = futurePayload.get(key);
                if (value != null) payload.put(key, value.copy());
            }
            stack.getOrCreateTag().put(OPAQUE_ITEM_KEY, payload);
        }
        return stack;
    }

    /** Restores an opaque rack item payload on compatible placement. */
    public void restoreOpaqueFromItem(ItemStack stack) {
        if (stack.isEmpty() || !stack.hasTag() || !stack.getTag().contains(OPAQUE_ITEM_KEY, Tag.TAG_COMPOUND)) return;
        CompoundTag payload = stack.getTag().getCompound(OPAQUE_ITEM_KEY);
        if (!payload.contains("schema", Tag.TAG_ANY_NUMERIC)) return;
        int schema = payload.getInt("schema");
        if (schema < 1) return;
        if (schema > SCHEMA) {
            futurePayload = payload.copy();
            contentChanged();
        } else {
            load(payload.copy());
            contentChanged();
        }
    }

    public void dropContentsOnce() {
        if (dropped || level == null || level.isClientSide || !readable()) return;
        dropped = true;
        for (int i = 0; i < SLOTS; i++) {
            ItemStack stack = inventory.getStackInSlot(i);
            if (!stack.isEmpty()) Containers.dropItemStack(level, worldPosition.getX() + .5, worldPosition.getY() + .5, worldPosition.getZ() + .5, stack.copy());
            inventory.setStackInSlot(i, ItemStack.EMPTY);
        }
    }

    private void contentChanged() {
        displayRevision++;
        setChanged();
        if (level != null && !level.isClientSide) {
            level.updateNeighbourForOutputSignal(worldPosition, getBlockState().getBlock());
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        displayRevision++;
        int schema = tag.contains("schema", Tag.TAG_ANY_NUMERIC) ? tag.getInt("schema") : 1;
        if (schema > SCHEMA) {
            futurePayload = tag.copy();
            return;
        }
        futurePayload = null;
        if (tag.contains("Inventory", Tag.TAG_COMPOUND)) inventory.deserializeNBT(tag.getCompound("Inventory"));
        for (int i = 0; i < SLOTS; i++) filters.set(i, ItemStack.EMPTY);
        if (tag.contains("Filters", Tag.TAG_LIST)) {
            ListTag list = tag.getList("Filters", Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) {
                CompoundTag entry = list.getCompound(i);
                int slot = entry.getByte("Slot");
                ItemStack stack = ItemStack.of(entry);
                if (slot >= 0 && slot < SLOTS && CarrierContents.accepts(stack)) filters.set(slot, stack);
            }
        }
        ListTag savedLabels = tag.getList("Labels", Tag.TAG_STRING);
        for (int i = 0; i < SLOTS; i++) labels[i] = i < savedLabels.size() ? BrewingMetadata.Text.limit(savedLabels.getString(i), MAX_LABEL) : null;
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        if (futurePayload != null) {
            for (String key : futurePayload.getAllKeys()) if (!key.equals("id") && !key.equals("x") && !key.equals("y") && !key.equals("z")) {
                Tag value = futurePayload.get(key);
                if (value != null) tag.put(key, value.copy());
            }
            return;
        }
        tag.putInt("schema", SCHEMA);
        tag.put("Inventory", inventory.serializeNBT());
        ListTag filterList = new ListTag();
        for (int i = 0; i < SLOTS; i++) {
            if (filters.get(i).isEmpty()) continue;
            CompoundTag entry = filters.get(i).save(new CompoundTag());
            entry.putByte("Slot", (byte) i);
            filterList.add(entry);
        }
        if (!filterList.isEmpty()) tag.put("Filters", filterList);
        ListTag labelList = new ListTag();
        for (String label : labels) labelList.add(StringTag.valueOf(label == null ? "" : label));
        tag.put("Labels", labelList);
    }

    @Override
    public CompoundTag getUpdateTag() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("schema", SCHEMA);
        if (futurePayload != null) {
            // Observer updates exclude opaque future payloads (§3.6).
            tag.putBoolean("opaque", true);
            return tag;
        }
        CompoundTag invTag = inventory.serializeNBT();
        if (com.otectus.immersivebrewing.network.DisplayStacks.measuredNbtSize(invTag) > com.otectus.immersivebrewing.network.DisplayStacks.MAX_UPDATE_TAG_BYTES - 16384) {
            ItemStackHandler projected = new ItemStackHandler(SLOTS);
            for (int i = 0; i < SLOTS; i++) {
                ItemStack s = inventory.getStackInSlot(i);
                if (s.isEmpty()) continue;
                ItemStack b = com.otectus.immersivebrewing.network.DisplayStacks.boundDisplayStack(s);
                if (!b.isEmpty()) b.setCount(Math.min(s.getCount(), Math.max(1, b.getMaxStackSize())));
                projected.setStackInSlot(i, b);
            }
            invTag = projected.serializeNBT();
        }
        tag.put("Inventory", invTag);
        ListTag filterList = new ListTag();
        for (int i = 0; i < SLOTS; i++) {
            if (filters.get(i).isEmpty()) continue;
            ItemStack bounded = com.otectus.immersivebrewing.network.DisplayStacks.boundDisplayStack(filters.get(i));
            if (!bounded.isEmpty()) bounded.setCount(Math.min(filters.get(i).getCount(), Math.max(1, bounded.getMaxStackSize())));
            CompoundTag entry = bounded.save(new CompoundTag());
            entry.putByte("Slot", (byte) i);
            filterList.add(entry);
        }
        if (!filterList.isEmpty()) tag.put("Filters", filterList);
        ListTag labelList = new ListTag();
        for (String label : labels) labelList.add(StringTag.valueOf(label == null ? "" : label));
        tag.put("Labels", labelList);
        return tag;
    }
    @Override public Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }

    @Override public Component getDisplayName() { return Component.translatable("container.immersive_brewing.apothecary_rack"); }
    @Nullable @Override public AbstractContainerMenu createMenu(int id, Inventory inventory, Player player) {
        return readable() ? new ApothecaryRackMenu(id, inventory, worldPosition) : null;
    }

    @Override
    public <T> @NotNull LazyOptional<T> getCapability(@NotNull Capability<T> cap, @Nullable Direction side) {
        if (cap == ForgeCapabilities.ITEM_HANDLER && !remove && readable()) return itemHandler.cast();
        return super.getCapability(cap, side);
    }
    @Override public void invalidateCaps() { super.invalidateCaps(); itemHandler.invalidate(); }
    @Override public void reviveCaps() { super.reviveCaps(); itemHandler = LazyOptional.of(RackAutomationHandler::new); }

    /** Gates external hopper/pipe transfers behind ServerConfig and owner liveness while keeping GUI transfers on {@link #inventory()}. */
    private final class RackAutomationHandler implements IItemHandler {
        private boolean accessible() {
            return !isRemoved() && level != null && level.isLoaded(worldPosition) && readable();
        }

        @Override public int getSlots() { return inventory.getSlots(); }
        @Override public @NotNull ItemStack getStackInSlot(int slot) {
            if (!accessible() || slot < 0 || slot >= SLOTS) return ItemStack.EMPTY;
            return inventory.getStackInSlot(slot);
        }

        @Override
        public @NotNull ItemStack insertItem(int slot, @NotNull ItemStack stack, boolean simulate) {
            if (!accessible() || slot < 0 || slot >= SLOTS || stack.isEmpty()
                    || !ServerConfig.get(ServerConfig.ALLOW_AUTOMATION_INPUTS)
                    || !inventory.isItemValid(slot, stack)) return stack;
            return inventory.insertItem(slot, stack, simulate);
        }

        @Override
        public @NotNull ItemStack extractItem(int slot, int amount, boolean simulate) {
            if (!accessible() || slot < 0 || slot >= SLOTS || amount <= 0
                    || !ServerConfig.get(ServerConfig.ALLOW_AUTOMATION_OUTPUTS)) return ItemStack.EMPTY;
            return inventory.extractItem(slot, amount, simulate);
        }

        @Override public int getSlotLimit(int slot) { return slot < 0 || slot >= SLOTS ? 0 : inventory.getSlotLimit(slot); }
        @Override public boolean isItemValid(int slot, @NotNull ItemStack stack) {
            return accessible() && slot >= 0 && slot < SLOTS
                    && ServerConfig.get(ServerConfig.ALLOW_AUTOMATION_INPUTS) && inventory.isItemValid(slot, stack);
        }
    }

    private static List<ItemStack> emptyStacks() {
        List<ItemStack> out = new ArrayList<>(SLOTS);
        for (int i = 0; i < SLOTS; i++) out.add(ItemStack.EMPTY);
        return out;
    }
}
