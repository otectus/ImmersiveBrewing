package com.otectus.immersivebrewing.item;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.otectus.immersivebrewing.potion.BrewingMetadata;
import com.otectus.immersivebrewing.registry.ModDataComponents;
import com.otectus.immersivebrewing.registry.ModTags;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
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
 * Exact stacks and expedition preferences inside a Batch Carrier, backed by {@link ModDataComponents#CARRIER_CONTENTS}
 * and {@link ModDataComponents#CARRIER_META}.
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

    public static List<ItemStack> read(ItemStack carrier) {
        if (carrier.isEmpty()) return emptySlots();
        Slots slots = carrier.get(ModDataComponents.CARRIER_CONTENTS.get());
        return slots == null ? emptySlots() : slots.copyList();
    }

    public static void write(ItemStack carrier, List<ItemStack> contents) {
        if (carrier.isEmpty()) return;
        boolean allEmpty = contents == null || contents.stream().limit(SLOTS).allMatch(ItemStack::isEmpty);
        if (allEmpty) {
            carrier.remove(ModDataComponents.CARRIER_CONTENTS.get());
        } else {
            carrier.set(ModDataComponents.CARRIER_CONTENTS.get(), new Slots(contents));
        }
    }

    public static Meta meta(ItemStack carrier) {
        if (carrier.isEmpty()) return defaults();
        Meta m = carrier.get(ModDataComponents.CARRIER_META.get());
        if (m == null || m.schema() < 1 || m.schema() > SCHEMA) return defaults();
        return m;
    }

    /** False means a future schema owns the payload and this version must leave it alone. */
    public static boolean metadataWritable(ItemStack carrier) {
        if (carrier.isEmpty()) return true;
        Meta m = carrier.get(ModDataComponents.CARRIER_META.get());
        if (m != null && m.schema() > SCHEMA) return false;
        CustomData custom = carrier.get(DataComponents.CUSTOM_DATA);
        if (custom != null && custom.contains(META_KEY)) {
            CompoundTag tag = custom.copyTag().getCompound(META_KEY);
            if (tag.getInt("schema") > SCHEMA) return false;
        }
        return true;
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
