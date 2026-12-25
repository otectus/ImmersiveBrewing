package com.otectus.immersivebrewing.item;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.otectus.immersivebrewing.batch.LedgerCodec;
import com.otectus.immersivebrewing.potion.BrewingMetadata;
import com.otectus.immersivebrewing.registry.ModDataComponents;
import com.otectus.immersivebrewing.registry.ModTags;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.PotionItem;
import net.minecraft.world.item.TippedArrowItem;
import net.minecraft.world.item.component.CustomData;
import net.neoforged.neoforge.capabilities.Capabilities;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Exact stacks and expedition preferences inside a Batch Carrier (schema 1, 1.5.0 §3.4), backed by
 * {@link ModDataComponents#CARRIER_CONTENTS} and {@link ModDataComponents#CARRIER_META}.
 *
 * <p>Before mutating any carrier, {@link #inspect(ItemStack)} verifies schema bounds, unique valid slot indices (0..5),
 * and resolvable item IDs across both typed components and raw {@link DataComponents#CUSTOM_DATA}. Malformed,
 * duplicate-slot, missing-mod, or future-schema carriers are kept byte-for-byte intact (read-only with an explicit
 * reason). Resolvable items that later lost their storage tag remain safely withdrawable and are never auto-deleted.
 */
public final class CarrierContents {
    public static final String KEY = "immersive_brewing_carrier";
    public static final String META_KEY = "immersive_brewing_carrier_meta";
    public static final int SCHEMA = 1;
    public static final int SLOTS = 6;
    public static final int MAX_LOADOUT_NAME = 24;
    public static final int DEFAULT_LABEL_COLOR = 0x8B5A2B;
    public static final int COLOR_COUNT = 8;
    public static final int EMBLEM_COUNT = 6;

    /** Read-only integrity inspection of a carrier's components and raw custom data before any write. */
    public record Inspection(boolean writable, @Nullable String reasonKey) {
        public static final Inspection OK = new Inspection(true, null);
    }

    /** Six-slot contents component with structural equality and defensive copying. */
    public record Slots(List<ItemStack> items) {
        public static final Codec<Slots> CODEC = ItemStack.OPTIONAL_CODEC.listOf()
                .xmap(Slots::new, Slots::copyList);
        public static final StreamCodec<RegistryFriendlyByteBuf, Slots> STREAM_CODEC =
                ItemStack.OPTIONAL_STREAM_CODEC.apply(ByteBufCodecs.list())
                        .map(Slots::new, Slots::copyList);

        public Slots {
            List<ItemStack> copy = emptySlots();
            if (items != null) {
                for (int i = 0; i < Math.min(SLOTS, items.size()); i++) {
                    ItemStack s = items.get(i);
                    if (s != null && !s.isEmpty()) copy.set(i, s.copy());
                }
            }
            items = List.copyOf(copy);
        }

        public List<ItemStack> copyList() {
            List<ItemStack> out = emptySlots();
            for (int i = 0; i < Math.min(SLOTS, items.size()); i++) {
                ItemStack s = items.get(i);
                if (!s.isEmpty()) out.set(i, s.copy());
            }
            return out;
        }

        @Override
        public boolean equals(Object obj) {
            return obj instanceof Slots other && ItemStack.listMatches(items, other.items);
        }

        @Override
        public int hashCode() {
            return ItemStack.hashStackList(items);
        }
    }

    /** Versioned preferences. Templates are exact, slot-specific loadout ghosts and never own real items. */
    public record Meta(int schema, int selected, @Nullable String loadoutName, int labelColor, int emblem,
                       boolean advanceOnEmpty, List<ItemStack> templates) {
        public static final Codec<Meta> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.INT.optionalFieldOf("schema", SCHEMA).forGetter(Meta::schema),
                Codec.INT.optionalFieldOf("selected", 0).forGetter(Meta::selected),
                Codec.STRING.optionalFieldOf("loadout").forGetter(m -> Optional.ofNullable(m.loadoutName)),
                Codec.INT.optionalFieldOf("color", DEFAULT_LABEL_COLOR).forGetter(Meta::labelColor),
                Codec.INT.optionalFieldOf("emblem", 0).forGetter(Meta::emblem),
                Codec.BOOL.optionalFieldOf("advance_on_empty", false).forGetter(Meta::advanceOnEmpty),
                ItemStack.OPTIONAL_CODEC.listOf().optionalFieldOf("templates", List.of()).forGetter(Meta::templates)
        ).apply(instance, (schema, sel, loadout, color, emblem, adv, tmpl) ->
                new Meta(schema, sel, loadout.orElse(null), color, emblem, adv, tmpl)));

        public static final StreamCodec<RegistryFriendlyByteBuf, Meta> STREAM_CODEC = new StreamCodec<>() {
            @Override
            public Meta decode(RegistryFriendlyByteBuf buf) {
                int schema = buf.readVarInt();
                int selected = buf.readByte();
                String loadout = buf.readBoolean() ? buf.readUtf(MAX_LOADOUT_NAME) : null;
                int color = buf.readInt();
                int emblem = buf.readByte();
                boolean adv = buf.readBoolean();
                int count = Math.min(SLOTS, buf.readVarInt());
                List<ItemStack> templates = emptySlots();
                for (int i = 0; i < count; i++) {
                    templates.set(i, ItemStack.OPTIONAL_STREAM_CODEC.decode(buf));
                }
                return new Meta(schema, selected, loadout, color, emblem, adv, templates);
            }

            @Override
            public void encode(RegistryFriendlyByteBuf buf, Meta m) {
                buf.writeVarInt(m.schema);
                buf.writeByte(m.selected);
                buf.writeBoolean(m.loadoutName != null);
                if (m.loadoutName != null) buf.writeUtf(m.loadoutName, MAX_LOADOUT_NAME);
                buf.writeInt(m.labelColor);
                buf.writeByte(m.emblem);
                buf.writeBoolean(m.advanceOnEmpty);
                buf.writeVarInt(m.templates.size());
                for (ItemStack s : m.templates) {
                    ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, s);
                }
            }
        };

        public Meta(int selected, @Nullable String loadoutName, int labelColor, int emblem, boolean advanceOnEmpty,
                    List<ItemStack> templates) {
            this(SCHEMA, selected, loadoutName, labelColor, emblem, advanceOnEmpty, templates);
        }

        public Meta {
            selected = Math.max(0, Math.min(SLOTS - 1, selected));
            loadoutName = BrewingMetadata.Text.limit(loadoutName, MAX_LOADOUT_NAME);
            labelColor &= 0xFFFFFF;
            emblem = Math.max(0, Math.min(EMBLEM_COUNT - 1, emblem));
            templates = normalized(templates);
        }

        @Override
        public boolean equals(Object obj) {
            if (this == obj) return true;
            if (!(obj instanceof Meta other)) return false;
            return schema == other.schema
                    && selected == other.selected
                    && labelColor == other.labelColor
                    && emblem == other.emblem
                    && advanceOnEmpty == other.advanceOnEmpty
                    && Objects.equals(loadoutName, other.loadoutName)
                    && ItemStack.listMatches(templates, other.templates);
        }

        @Override
        public int hashCode() {
            return Objects.hash(schema, selected, loadoutName, labelColor, emblem, advanceOnEmpty, ItemStack.hashStackList(templates));
        }
    }

    public static boolean accepts(ItemStack stack) {
        if (stack.isEmpty() || stack.is(ModTags.CARRIER_EXCLUDED)) return false;
        if (stack.getItem() instanceof BatchCarrierItem || stack.getItem() instanceof RecoveryBatchItem) return false;
        if (!stack.getItem().canFitInsideContainerItems()) return false;
        if (stack.getCapability(Capabilities.ItemHandler.ITEM) != null) return false;
        return stack.getItem() instanceof PotionItem || stack.getItem() instanceof TippedArrowItem
                || stack.is(ModTags.CARRIER_STORABLE) || stack.is(Items.GLASS_BOTTLE);
    }

    /**
     * Inspects both contents and metadata before any mutation (§3.4): rejects unsupported schemas, invalid or duplicate
     * slot indices, malformed tag types, and unavailable item IDs so raw data is never silently rewritten.
     */
    public static Inspection inspect(ItemStack carrier) {
        if (carrier.isEmpty() || !(carrier.getItem() instanceof BatchCarrierItem)) {
            return new Inspection(false, "notice.immersive_brewing.carrier.equip.not_a_carrier");
        }
        Meta componentMeta = carrier.get(ModDataComponents.CARRIER_META.get());
        if (componentMeta != null && (componentMeta.schema() < 1 || componentMeta.schema() > SCHEMA)) {
            return new Inspection(false, "recovery.immersive_brewing.newer_schema");
        }
        CustomData custom = carrier.get(DataComponents.CUSTOM_DATA);
        if (custom == null) return Inspection.OK;

        CompoundTag root = custom.copyTag();
        if (root.contains(META_KEY)) {
            if (!root.contains(META_KEY, Tag.TAG_COMPOUND)) {
                return new Inspection(false, "recovery.immersive_brewing.state_unreadable");
            }
            CompoundTag metaTag = root.getCompound(META_KEY);
            if (metaTag.contains("schema", Tag.TAG_ANY_NUMERIC)) {
                int schema = metaTag.getInt("schema");
                if (schema < 1 || schema > SCHEMA) {
                    return new Inspection(false, "recovery.immersive_brewing.newer_schema");
                }
            }
        }

        if (root.contains(KEY)) {
            if (!root.contains(KEY, Tag.TAG_LIST)) {
                return new Inspection(false, "recovery.immersive_brewing.state_unreadable");
            }
            Tag rawList = root.get(KEY);
            if (rawList instanceof ListTag lt && !lt.isEmpty() && lt.getElementType() != Tag.TAG_COMPOUND) {
                return new Inspection(false, "recovery.immersive_brewing.state_unreadable");
            }
            ListTag list = root.getList(KEY, Tag.TAG_COMPOUND);
            boolean[] seen = new boolean[SLOTS];
            for (int i = 0; i < list.size(); i++) {
                CompoundTag entry = list.getCompound(i);
                if (!entry.contains("Slot", Tag.TAG_ANY_NUMERIC)) {
                    return new Inspection(false, "recovery.immersive_brewing.state_unreadable");
                }
                int slot = entry.getInt("Slot");
                if (slot < 0 || slot >= SLOTS || seen[slot]) {
                    return new Inspection(false, "recovery.immersive_brewing.state_unreadable");
                }
                seen[slot] = true;
                String rawId = entry.getString("id");
                ResourceLocation itemId = ResourceLocation.tryParse(rawId);
                if (itemId == null || !BuiltInRegistries.ITEM.containsKey(itemId)) {
                    return new Inspection(false, "recovery.immersive_brewing.missing_item");
                }
                Item resolved = BuiltInRegistries.ITEM.get(itemId);
                if (resolved == null || resolved == Items.AIR) {
                    return new Inspection(false, "recovery.immersive_brewing.missing_item");
                }
                if (entry.contains("count", Tag.TAG_ANY_NUMERIC) && entry.getInt("count") <= 0) {
                    return new Inspection(false, "recovery.immersive_brewing.state_unreadable");
                }
                if (entry.contains("Count", Tag.TAG_ANY_NUMERIC) && entry.getInt("Count") <= 0) {
                    return new Inspection(false, "recovery.immersive_brewing.state_unreadable");
                }
            }
        }
        return Inspection.OK;
    }

    public static boolean isWritable(ItemStack carrier) {
        return inspect(carrier).writable();
    }

    public static boolean sameSlots(List<ItemStack> a, List<ItemStack> b) {
        if (a.size() != SLOTS || b.size() != SLOTS) return false;
        for (int i = 0; i < SLOTS; i++) {
            if (!ItemStack.matches(a.get(i), b.get(i))) return false;
        }
        return true;
    }

    public static List<ItemStack> read(ItemStack carrier) {
        if (carrier.isEmpty()) return emptySlots();
        Slots slots = carrier.get(ModDataComponents.CARRIER_CONTENTS.get());
        if (slots != null) return slots.copyList();

        CustomData custom = carrier.get(DataComponents.CUSTOM_DATA);
        if (custom == null || !custom.contains(KEY)) return emptySlots();
        CompoundTag root = custom.copyTag();
        if (!root.contains(KEY, Tag.TAG_LIST)) return emptySlots();
        ListTag list = root.getList(KEY, Tag.TAG_COMPOUND);
        List<ItemStack> out = emptySlots();
        boolean[] seen = new boolean[SLOTS];
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = list.getCompound(i);
            if (!entry.contains("Slot", Tag.TAG_ANY_NUMERIC)) continue;
            int slot = entry.getInt("Slot");
            if (slot < 0 || slot >= SLOTS || seen[slot]) continue;
            seen[slot] = true;
            out.set(slot, parseLegacyOrCurrentEntry(entry));
        }
        return out;
    }

    private static ItemStack parseLegacyOrCurrentEntry(CompoundTag entry) {
        CompoundTag normalized = entry.copy();
        normalized.remove("Slot");
        if (!normalized.contains("count", Tag.TAG_ANY_NUMERIC) && normalized.contains("Count", Tag.TAG_ANY_NUMERIC)) {
            normalized.putInt("count", normalized.getInt("Count"));
            normalized.remove("Count");
        }
        ItemStack parsed = ItemStack.parseOptional(LedgerCodec.defaultRegistries(), normalized);
        if (!parsed.isEmpty()) return parsed;
        ResourceLocation id = ResourceLocation.tryParse(entry.getString("id"));
        if (id == null || !BuiltInRegistries.ITEM.containsKey(id)) return ItemStack.EMPTY;
        Item item = BuiltInRegistries.ITEM.get(id);
        if (item == Items.AIR) return ItemStack.EMPTY;
        int cnt = entry.contains("count", Tag.TAG_ANY_NUMERIC) ? entry.getInt("count")
                : (entry.contains("Count", Tag.TAG_ANY_NUMERIC) ? entry.getInt("Count") : 0);
        return cnt <= 0 ? ItemStack.EMPTY : new ItemStack(item, Math.min(cnt, item.getDefaultMaxStackSize()));
    }

    /** Writes slots only when {@link #isWritable(ItemStack)} holds, returning false without mutating unreadable carriers. */
    public static boolean tryWrite(ItemStack carrier, List<ItemStack> contents) {
        if (!isWritable(carrier)) return false;
        boolean allEmpty = contents == null || contents.stream().limit(SLOTS).allMatch(ItemStack::isEmpty);
        if (allEmpty) {
            carrier.remove(ModDataComponents.CARRIER_CONTENTS.get());
        } else {
            carrier.set(ModDataComponents.CARRIER_CONTENTS.get(), new Slots(contents));
        }
        CustomData custom = carrier.get(DataComponents.CUSTOM_DATA);
        if (custom != null && custom.contains(KEY)) {
            CompoundTag cleaned = custom.copyTag();
            cleaned.remove(KEY);
            if (cleaned.isEmpty()) carrier.remove(DataComponents.CUSTOM_DATA);
            else carrier.set(DataComponents.CUSTOM_DATA, CustomData.of(cleaned));
        }
        return true;
    }

    public static void write(ItemStack carrier, List<ItemStack> contents) {
        tryWrite(carrier, contents);
    }

    public static Meta meta(ItemStack carrier) {
        if (carrier.isEmpty()) return defaults();
        Meta m = carrier.get(ModDataComponents.CARRIER_META.get());
        if (m == null || m.schema() < 1 || m.schema() > SCHEMA) return defaults();
        return m;
    }

    /** False means a future schema or unreadable/missing-item contents own the payload and must stay untouched. */
    public static boolean metadataWritable(ItemStack carrier) {
        return isWritable(carrier);
    }

    public static boolean writeMeta(ItemStack carrier, Meta meta) {
        if (!metadataWritable(carrier)) return false;
        carrier.set(ModDataComponents.CARRIER_META.get(),
                new Meta(SCHEMA, meta.selected(), meta.loadoutName(), meta.labelColor(), meta.emblem(), meta.advanceOnEmpty(), meta.templates()));
        return true;
    }

    public static boolean setSelected(ItemStack carrier, int selected) {
        Meta m = meta(carrier);
        return writeMeta(carrier, new Meta(selected, m.loadoutName(), m.labelColor(), m.emblem(), m.advanceOnEmpty(), m.templates()));
    }

    public static boolean saveLoadout(ItemStack carrier, @Nullable String name) {
        Meta m = meta(carrier);
        return writeMeta(carrier, new Meta(m.selected(), name, m.labelColor(), m.emblem(), m.advanceOnEmpty(), read(carrier)));
    }

    public static boolean isMissing(ItemStack carrier, int slot) {
        if (slot < 0 || slot >= SLOTS) return false;
        ItemStack expected = meta(carrier).templates().get(slot);
        if (expected.isEmpty()) return false;
        ItemStack actual = read(carrier).get(slot);
        return actual.isEmpty() || !ItemStack.isSameItemSameComponents(expected, actual) || actual.getCount() < expected.getCount();
    }

    public static boolean isEmpty(ItemStack carrier) {
        return read(carrier).stream().allMatch(ItemStack::isEmpty);
    }

    public static int count(ItemStack carrier) {
        int n = 0;
        for (ItemStack s : read(carrier)) n += s.getCount();
        return n;
    }

    private static Meta defaults() {
        return new Meta(0, null, DEFAULT_LABEL_COLOR, 0, false, emptySlots());
    }

    private static List<ItemStack> emptySlots() {
        List<ItemStack> out = new ArrayList<>(SLOTS);
        for (int i = 0; i < SLOTS; i++) out.add(ItemStack.EMPTY);
        return out;
    }

    private static List<ItemStack> normalized(List<ItemStack> source) {
        List<ItemStack> out = emptySlots();
        if (source == null) return List.copyOf(out);
        for (int i = 0; i < Math.min(SLOTS, source.size()); i++) {
            ItemStack stack = source.get(i);
            if (stack != null && accepts(stack)) out.set(i, stack.copy());
        }
        return List.copyOf(out);
    }

    private CarrierContents() {}
}
