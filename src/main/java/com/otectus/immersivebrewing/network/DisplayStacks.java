package com.otectus.immersivebrewing.network;

import com.otectus.immersivebrewing.batch.LedgerCodec;
import com.otectus.immersivebrewing.item.CarrierContents;
import com.otectus.immersivebrewing.potion.BrewingMetadata;
import com.otectus.immersivebrewing.registry.ModDataComponents;
import io.netty.buffer.Unpooled;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.item.component.DyedItemColor;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Bounded display-only stack summaries and wire byte-budget checks (1.5.0 §3.6, NeoForge 1.21.1 DataComponents).
 *
 * <p>Grouping happens on exact {@code item + full components} identity in first-seen order BEFORE any display
 * projection. Every encoded icon carries count {@code 1} with its positive exact total encoded separately as a VarInt,
 * followed by {@code omittedKinds} and {@code omittedUnits}. Stacks exceeding {@link #MAX_STACK_BYTES} are projected
 * to a safe display-only exemplar carrying {@link #SHORTENED_TAG}; authoritative server state is never reconstructed
 * from these copies.
 */
public final class DisplayStacks {
    public static final int MAX_ROWS = 32;
    public static final int MAX_STACK_BYTES = 4 * 1024;
    public static final int MAX_DISPLAY_NBT_BYTES = MAX_STACK_BYTES;
    public static final int MAX_PAGE_BYTES = 256 * 1024;
    public static final int MAX_REQUEST_BYTES = 24 * 1024;
    public static final int MAX_UPDATE_TAG_BYTES = 128 * 1024;
    public static final int MAX_WORKSHOP_NBT_BYTES = 8 * 1024;
    public static final int MAX_PRACTICE_NBT_BYTES = 16 * 1024;
    public static final int MAX_PLAN_ASSEMBLY_BYTES = 1024 * 1024;
    public static final int MAX_PLAN_PARTS = 24;
    public static final String SHORTENED_TAG = "immersive_brewing_shortened";

    public record Entry(ItemStack icon, int total, boolean shortened) {
        public Entry {
            if (icon == null || icon.isEmpty() || icon.getCount() != 1) {
                throw new IllegalArgumentException("display entry icon must be a non-empty count-1 stack");
            }
            if (total <= 0) {
                throw new IllegalArgumentException("display entry total must be positive: " + total);
            }
            icon = icon.copy();
        }
    }

    public record Summary(List<Entry> entries, int omittedKinds, int omittedUnits) {
        public static final Summary EMPTY = new Summary(List.of(), 0, 0);

        public Summary {
            if (entries.size() > MAX_ROWS) {
                throw new IllegalArgumentException("display summary rows exceed " + MAX_ROWS + ": " + entries.size());
            }
            if (omittedKinds < 0 || omittedUnits < 0) {
                throw new IllegalArgumentException("negative omitted counts");
            }
            if ((omittedKinds == 0) != (omittedUnits == 0)) {
                throw new IllegalArgumentException("inconsistent omitted kinds/units: " + omittedKinds + "/" + omittedUnits);
            }
            entries = List.copyOf(entries);
        }

        public boolean isEmpty() {
            return entries.isEmpty() && omittedKinds == 0;
        }

        public boolean hasShortened() {
            for (Entry e : entries) if (e.shortened()) return true;
            return false;
        }

        public void write(FriendlyByteBuf buf) {
            buf.writeVarInt(entries.size());
            for (Entry e : entries) {
                writeDisplay(buf, e.icon());
                buf.writeVarInt(e.total());
            }
            buf.writeVarInt(omittedKinds);
            buf.writeVarInt(omittedUnits);
        }

        public static Summary read(FriendlyByteBuf buf) {
            int rows = buf.readVarInt();
            if (rows < 0 || rows > MAX_ROWS) {
                throw new IllegalArgumentException("display stack row count out of bounds: " + rows);
            }
            List<Entry> entries = new ArrayList<>(rows);
            long grandTotal = 0L;
            for (int i = 0; i < rows; i++) {
                int start = buf.readerIndex();
                ItemStack icon = readDisplay(buf);
                int bytes = buf.readerIndex() - start;
                if (bytes > MAX_STACK_BYTES) {
                    throw new IllegalArgumentException("display stack exceeds " + MAX_STACK_BYTES + " bytes: " + bytes);
                }
                if (icon.isEmpty() || icon.getCount() != 1) {
                    throw new IllegalArgumentException("display stack must be non-empty count 1, got count=" + icon.getCount());
                }
                int total = buf.readVarInt();
                if (total <= 0) {
                    throw new IllegalArgumentException("display stack total must be positive: " + total);
                }
                try {
                    grandTotal = Math.addExact(grandTotal, total);
                } catch (ArithmeticException overflow) {
                    throw new IllegalArgumentException("display stack total overflow");
                }
                entries.add(new Entry(icon, total, isShortened(icon)));
            }
            int omittedKinds = buf.readVarInt();
            int omittedUnits = buf.readVarInt();
            if (omittedKinds < 0 || omittedUnits < 0 || (omittedKinds == 0) != (omittedUnits == 0)) {
                throw new IllegalArgumentException("malformed omitted display summary counts");
            }
            try {
                Math.addExact(grandTotal, omittedUnits);
            } catch (ArithmeticException overflow) {
                throw new IllegalArgumentException("display stack omitted total overflow");
            }
            return new Summary(entries, omittedKinds, omittedUnits);
        }

        /** Legacy list view (count-1 icons) for display helpers that inspect items without using count as quantity. */
        public List<ItemStack> icons() {
            List<ItemStack> out = new ArrayList<>(entries.size());
            for (Entry e : entries) out.add(e.icon().copy());
            return List.copyOf(out);
        }
    }

    /**
     * Wraps a plain {@link FriendlyByteBuf} in a {@link RegistryFriendlyByteBuf} backed by
     * {@link LedgerCodec#defaultRegistries()} when called from unit/GameTest buffers, or returns {@code buf} directly
     * when it is already a {@link RegistryFriendlyByteBuf}. Never touches registries during class initialization.
     */
    public static RegistryFriendlyByteBuf asRegistryBuf(FriendlyByteBuf buf) {
        if (buf instanceof RegistryFriendlyByteBuf rbuf) {
            return rbuf;
        }
        HolderLookup.Provider provider = LedgerCodec.defaultRegistries();
        RegistryAccess access = provider instanceof RegistryAccess ra
                ? ra
                : RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        return new RegistryFriendlyByteBuf(buf, access);
    }

    public static void writeDisplay(FriendlyByteBuf buf, ItemStack stack) {
        ItemStack.OPTIONAL_STREAM_CODEC.encode(asRegistryBuf(buf), stack == null ? ItemStack.EMPTY : stack);
    }

    public static ItemStack readDisplay(FriendlyByteBuf buf) {
        return ItemStack.OPTIONAL_STREAM_CODEC.decode(asRegistryBuf(buf));
    }

    public static void writeComponent(FriendlyByteBuf buf, Component component) {
        ComponentSerialization.TRUSTED_STREAM_CODEC.encode(asRegistryBuf(buf), component);
    }

    public static Component readComponent(FriendlyByteBuf buf) {
        return ComponentSerialization.TRUSTED_STREAM_CODEC.decode(asRegistryBuf(buf));
    }

    public static void writeItemId(FriendlyByteBuf buf, Item item) {
        ByteBufCodecs.registry(Registries.ITEM).encode(asRegistryBuf(buf), item);
    }

    public static Item readItemId(FriendlyByteBuf buf) {
        return ByteBufCodecs.registry(Registries.ITEM).decode(asRegistryBuf(buf));
    }

    /**
     * Groups raw stacks by exact {@code item + full components} identity in first-seen order using checked {@code long}
     * arithmetic, projects each visible row to a bounded count-1 display copy (≤4 KiB), and records any overflow past
     * {@link #MAX_ROWS} in {@code omittedKinds} and {@code omittedUnits}.
     */
    public static Summary summarize(List<ItemStack> raw) {
        if (raw == null || raw.isEmpty()) return Summary.EMPTY;
        List<ItemStack> uniqueKeys = new ArrayList<>();
        List<Long> totals = new ArrayList<>();
        for (ItemStack stack : raw) {
            if (stack == null || stack.isEmpty()) continue;
            int c = stack.getCount();
            if (c <= 0) throw new IllegalArgumentException("non-positive stack count: " + c);
            int idx = -1;
            for (int i = 0; i < uniqueKeys.size(); i++) {
                if (ItemStack.isSameItemSameComponents(uniqueKeys.get(i), stack)) {
                    idx = i;
                    break;
                }
            }
            if (idx >= 0) {
                long next = Math.addExact(totals.get(idx), c);
                if (next > Integer.MAX_VALUE) {
                    throw new IllegalArgumentException("display stack total exceeds Integer.MAX_VALUE");
                }
                totals.set(idx, next);
            } else {
                uniqueKeys.add(stack.copyWithCount(1));
                totals.add((long) c);
            }
        }
        List<Entry> visible = new ArrayList<>(Math.min(MAX_ROWS, uniqueKeys.size()));
        int omittedKinds = 0;
        long omittedUnits = 0L;
        for (int i = 0; i < uniqueKeys.size(); i++) {
            int total = Math.toIntExact(totals.get(i));
            if (visible.size() < MAX_ROWS) {
                ItemStack bounded = boundDisplayStack(uniqueKeys.get(i));
                visible.add(new Entry(bounded, total, isShortened(bounded)));
            } else {
                omittedKinds++;
                omittedUnits = Math.addExact(omittedUnits, total);
                if (omittedUnits > Integer.MAX_VALUE) {
                    throw new IllegalArgumentException("omitted display units exceed Integer.MAX_VALUE");
                }
            }
        }
        return new Summary(visible, omittedKinds, Math.toIntExact(omittedUnits));
    }

    /** Alias for {@link #boundDisplayStack(ItemStack)}. */
    public static ItemStack forDisplay(ItemStack stack) {
        return boundDisplayStack(stack);
    }

    /**
     * Ensures a single display-only stack has count 1 (when non-empty), strips heavy nested container payloads, and
     * encodes within {@link #MAX_STACK_BYTES}. Oversized stacks are projected to item + safe display components +
     * {@link #SHORTENED_TAG}.
     */
    public static ItemStack boundDisplayStack(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return ItemStack.EMPTY;
        ItemStack one = stack.copyWithCount(1);
        boolean wasOversized = measuredItemSize(one) > MAX_STACK_BYTES;
        stripNestedContainers(one);
        if (!wasOversized && measuredItemSize(one) <= MAX_STACK_BYTES) {
            return one;
        }

        ItemStack shortened = new ItemStack(one.getItem(), 1);
        PotionContents pc = one.get(DataComponents.POTION_CONTENTS);
        if (pc != null) {
            shortened.set(DataComponents.POTION_CONTENTS, new PotionContents(pc.potion(), pc.customColor(), List.of()));
        }
        Component customName = one.get(DataComponents.CUSTOM_NAME);
        if (customName != null && customName.getString().length() <= 512) {
            shortened.set(DataComponents.CUSTOM_NAME, customName);
        }
        Component itemName = one.get(DataComponents.ITEM_NAME);
        if (itemName != null && itemName.getString().length() <= 512) {
            shortened.set(DataComponents.ITEM_NAME, itemName);
        }
        CustomModelData cmd = one.get(DataComponents.CUSTOM_MODEL_DATA);
        if (cmd != null) {
            shortened.set(DataComponents.CUSTOM_MODEL_DATA, cmd);
        }
        Integer damage = one.get(DataComponents.DAMAGE);
        if (damage != null) {
            shortened.set(DataComponents.DAMAGE, damage);
        }
        Integer maxDamage = one.get(DataComponents.MAX_DAMAGE);
        if (maxDamage != null) {
            shortened.set(DataComponents.MAX_DAMAGE, maxDamage);
        }
        DyedItemColor dyed = one.get(DataComponents.DYED_COLOR);
        if (dyed != null) {
            shortened.set(DataComponents.DYED_COLOR, dyed);
        }
        if (ModDataComponents.BREWING_METADATA.isBound()) {
            BrewingMetadata meta = one.get(ModDataComponents.BREWING_METADATA.get());
            if (meta != null) shortened.set(ModDataComponents.BREWING_METADATA.get(), meta);
        }
        if (ModDataComponents.PREPARED_KIT.isBound()) {
            var kit = one.get(ModDataComponents.PREPARED_KIT.get());
            if (kit != null) shortened.set(ModDataComponents.PREPARED_KIT.get(), kit);
        }
        if (ModDataComponents.CARRIER_STRAPPED.isBound()) {
            Boolean strapped = one.get(ModDataComponents.CARRIER_STRAPPED.get());
            if (strapped != null) shortened.set(ModDataComponents.CARRIER_STRAPPED.get(), strapped);
        }
        if (ModDataComponents.CARRIER_META.isBound()) {
            CarrierContents.Meta meta = one.get(ModDataComponents.CARRIER_META.get());
            if (meta != null) {
                shortened.set(ModDataComponents.CARRIER_META.get(), new CarrierContents.Meta(
                        meta.schema(), meta.selected(), meta.loadoutName(), meta.labelColor(),
                        meta.emblem(), meta.advanceOnEmpty(), List.of()));
            }
        }
        markShortened(shortened);
        if (measuredItemSize(shortened) > MAX_STACK_BYTES) {
            shortened = new ItemStack(one.getItem(), 1);
            if (pc != null) {
                shortened.set(DataComponents.POTION_CONTENTS, new PotionContents(pc.potion(), pc.customColor(), List.of()));
            }
            markShortened(shortened);
        }
        return shortened;
    }

    private static void stripNestedContainers(ItemStack stack) {
        stack.remove(DataComponents.CONTAINER);
        stack.remove(DataComponents.BUNDLE_CONTENTS);
        if (ModDataComponents.CARRIER_CONTENTS.isBound()) {
            stack.remove(ModDataComponents.CARRIER_CONTENTS.get());
        }
        if (ModDataComponents.RECOVERY_BATCH.isBound()) {
            stack.remove(ModDataComponents.RECOVERY_BATCH.get());
        }
        if (ModDataComponents.CARRIER_META.isBound()) {
            CarrierContents.Meta meta = stack.get(ModDataComponents.CARRIER_META.get());
            if (meta != null && meta.templates().stream().anyMatch(s -> !s.isEmpty())) {
                stack.set(ModDataComponents.CARRIER_META.get(), new CarrierContents.Meta(
                        meta.schema(), meta.selected(), meta.loadoutName(), meta.labelColor(),
                        meta.emblem(), meta.advanceOnEmpty(), List.of()));
            }
        }
    }

    private static void markShortened(ItemStack stack) {
        CompoundTag marker = new CompoundTag();
        marker.putBoolean(SHORTENED_TAG, true);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(marker));
    }

    public static boolean isShortened(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        CustomData custom = stack.get(DataComponents.CUSTOM_DATA);
        return custom != null && custom.contains(SHORTENED_TAG) && custom.copyTag().getBoolean(SHORTENED_TAG);
    }

    /** Measures actual wire bytes written by {@code writer} using a temporary buffer released in {@code finally}. */
    public static int measuredByteSize(Consumer<FriendlyByteBuf> writer) {
        FriendlyByteBuf tmp = new FriendlyByteBuf(Unpooled.buffer());
        try {
            writer.accept(tmp);
            return tmp.readableBytes();
        } finally {
            tmp.release();
        }
    }

    public static int measuredItemSize(ItemStack stack) {
        return measuredByteSize(buf -> writeDisplay(buf, stack));
    }

    public static int measuredNbtSize(CompoundTag tag) {
        return measuredByteSize(buf -> buf.writeNbt(tag));
    }

    private DisplayStacks() {}
}
