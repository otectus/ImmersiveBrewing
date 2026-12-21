package com.otectus.immersivebrewing.item;

import com.otectus.immersivebrewing.potion.BrewingMetadata;
import com.otectus.immersivebrewing.registry.ModTags;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.PotionItem;
import net.minecraft.world.item.TippedArrowItem;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Exact stacks and expedition preferences inside a Batch Carrier (schema 1, 1.5.0 §3.4).
 *
 * <p>Before mutating any carrier, {@link #inspect(ItemStack)} verifies schema bounds, unique valid slot indices (0..5),
 * and resolvable item IDs. Malformed, duplicate-slot, missing-mod, or future-schema carriers are kept byte-for-byte
 * intact (read-only with an explicit reason). Resolvable items that later lost their storage tag remain safely
 * withdrawable and are never auto-deleted.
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

    /** Read-only integrity inspection of a carrier's raw NBT before any write. */
    public record Inspection(boolean writable, @Nullable String reasonKey) {
        public static final Inspection OK = new Inspection(true, null);
    }

    /** Versioned preferences. Templates are exact, slot-specific loadout ghosts and never own real items. */
    public record Meta(int selected, @Nullable String loadoutName, int labelColor, int emblem, boolean advanceOnEmpty,
                       List<ItemStack> templates) {
        public Meta {
            selected = Math.max(0, Math.min(SLOTS - 1, selected));
            loadoutName = BrewingMetadata.Text.limit(loadoutName, MAX_LOADOUT_NAME);
            labelColor &= 0xFFFFFF;
            emblem = Math.max(0, Math.min(EMBLEM_COUNT - 1, emblem));
            templates = normalized(templates);
        }
    }

    public static boolean accepts(ItemStack stack) {
        if (stack.isEmpty() || stack.is(ModTags.CARRIER_EXCLUDED)) return false;
        if (stack.getItem() instanceof BatchCarrierItem || stack.getItem() instanceof RecoveryBatchItem) return false;
        if (!stack.getItem().canFitInsideContainerItems()) return false;
        if (stack.getCapability(ForgeCapabilities.ITEM_HANDLER).isPresent()) return false;
        return stack.getItem() instanceof PotionItem || stack.getItem() instanceof TippedArrowItem || stack.is(ModTags.CARRIER_STORABLE)
                || stack.is(Items.GLASS_BOTTLE);
    }

    /**
     * Inspects both contents and metadata NBT before any mutation (§3.4): rejects unsupported schemas, invalid or
     * duplicate slot indices, malformed tag types, and unavailable item IDs so raw data is never silently rewritten.
     */
    public static Inspection inspect(ItemStack carrier) {
        if (carrier.isEmpty() || !(carrier.getItem() instanceof BatchCarrierItem)) {
            return new Inspection(false, "notice.immersive_brewing.carrier.equip.not_a_carrier");
        }
        CompoundTag root = carrier.getTag();
        if (root == null) return Inspection.OK;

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
            ListTag list = root.getList(KEY, Tag.TAG_COMPOUND);
            Tag rawList = root.get(KEY);
            if (rawList instanceof ListTag lt && !lt.isEmpty() && lt.getElementType() != Tag.TAG_COMPOUND) {
                return new Inspection(false, "recovery.immersive_brewing.state_unreadable");
            }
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
                if (itemId == null) {
                    return new Inspection(false, "recovery.immersive_brewing.missing_item");
                }
                if (ForgeRegistries.ITEMS != null) {
                    if (!ForgeRegistries.ITEMS.containsKey(itemId)) {
                        return new Inspection(false, "recovery.immersive_brewing.missing_item");
                    }
                    Item resolved = ForgeRegistries.ITEMS.getValue(itemId);
                    if (resolved == null || resolved == Items.AIR) {
                        return new Inspection(false, "recovery.immersive_brewing.missing_item");
                    }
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
        List<ItemStack> out = emptySlots();
        CompoundTag root = carrier.getTag();
        if (root == null || !root.contains(KEY, Tag.TAG_LIST)) return out;
        ListTag list = root.getList(KEY, Tag.TAG_COMPOUND);
        boolean[] seen = new boolean[SLOTS];
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = list.getCompound(i);
            if (!entry.contains("Slot", Tag.TAG_ANY_NUMERIC)) continue;
            int slot = entry.getInt("Slot");
            if (slot < 0 || slot >= SLOTS || seen[slot]) continue;
            seen[slot] = true;
            // Resolvable items that later lost their storage tag stay visible and withdrawable; never auto-deleted.
            out.set(slot, ItemStack.of(entry));
        }
        return out;
    }

    /** Writes slots only when {@link #isWritable(ItemStack)} holds, returning false without mutating unreadable carriers. */
    public static boolean tryWrite(ItemStack carrier, List<ItemStack> contents) {
        if (!isWritable(carrier)) return false;
        ListTag list = new ListTag();
        for (int i = 0; i < Math.min(SLOTS, contents.size()); i++) {
            ItemStack s = contents.get(i);
            if (s.isEmpty()) continue;
            CompoundTag entry = s.save(new CompoundTag());
            entry.putByte("Slot", (byte) i);
            list.add(entry);
        }
        if (list.isEmpty()) {
            CompoundTag root = carrier.getTag();
            if (root != null) {
                root.remove(KEY);
                if (root.isEmpty()) carrier.setTag(null);
            }
        } else {
            carrier.getOrCreateTag().put(KEY, list);
        }
        return true;
    }

    public static void write(ItemStack carrier, List<ItemStack> contents) {
        tryWrite(carrier, contents);
    }

    public static Meta meta(ItemStack carrier) {
        CompoundTag root = carrier.getTag();
        if (root == null || !root.contains(META_KEY, Tag.TAG_COMPOUND)) return defaults();
        CompoundTag tag = root.getCompound(META_KEY);
        if (!tag.contains("schema", Tag.TAG_ANY_NUMERIC) || tag.getInt("schema") < 1 || tag.getInt("schema") > SCHEMA) return defaults();
        List<ItemStack> templates = emptySlots();
        if (tag.contains("Templates", Tag.TAG_LIST)) {
            ListTag list = tag.getList("Templates", Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) {
                CompoundTag entry = list.getCompound(i);
                int slot = entry.getByte("Slot");
                if (slot < 0 || slot >= SLOTS) continue;
                ItemStack stack = ItemStack.of(entry);
                if (accepts(stack)) templates.set(slot, stack.copy());
            }
        }
        String name = tag.contains("Loadout", Tag.TAG_STRING) ? tag.getString("Loadout") : null;
        int color = tag.contains("Color", Tag.TAG_ANY_NUMERIC) ? tag.getInt("Color") : DEFAULT_LABEL_COLOR;
        return new Meta(tag.getByte("Selected"), name, color, tag.getByte("Emblem"), tag.getBoolean("AdvanceOnEmpty"), templates);
    }

    /** False means a future schema or unreadable/missing-item contents own the payload and must stay untouched. */
    public static boolean metadataWritable(ItemStack carrier) {
        return isWritable(carrier);
    }

    public static boolean writeMeta(ItemStack carrier, Meta meta) {
        if (!metadataWritable(carrier)) return false;
        CompoundTag root = carrier.getOrCreateTag();
        CompoundTag tag = root.contains(META_KEY, Tag.TAG_COMPOUND) ? root.getCompound(META_KEY).copy() : new CompoundTag();
        tag.putInt("schema", SCHEMA);
        tag.putByte("Selected", (byte) meta.selected());
        if (meta.loadoutName() == null) tag.remove("Loadout");
        else tag.putString("Loadout", meta.loadoutName());
        tag.putInt("Color", meta.labelColor());
        tag.putByte("Emblem", (byte) meta.emblem());
        tag.putBoolean("AdvanceOnEmpty", meta.advanceOnEmpty());
        ListTag templates = new ListTag();
        for (int i = 0; i < SLOTS; i++) {
            ItemStack stack = meta.templates().get(i);
            if (stack.isEmpty()) continue;
            CompoundTag entry = stack.save(new CompoundTag());
            entry.putByte("Slot", (byte) i);
            templates.add(entry);
        }
        if (templates.isEmpty()) tag.remove("Templates");
        else tag.put("Templates", templates);
        root.put(META_KEY, tag);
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
        return actual.isEmpty() || !ItemStack.isSameItemSameTags(expected, actual) || actual.getCount() < expected.getCount();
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
