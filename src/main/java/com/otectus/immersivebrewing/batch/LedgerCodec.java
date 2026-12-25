package com.otectus.immersivebrewing.batch;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import org.jetbrains.annotations.Nullable;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Versioned NBT form of a {@link JobLedger} (spec 20.3, 1.5.0 §3.1 P0-4). Bounded: list lengths, valid discriminators,
 * wrapped slots, positive counts, valid registry IDs and encoded NBT sizes are checked without silently truncating
 * prefixes. Unknown/oversized/malformed saves are retained intact as {@link JobLedger#unknown} rather than discarded
 * or throwing during chunk saving.
 */
public final class LedgerCodec {
    /** Schema 3 adds the physical-process payload; legacy ledgers are still written as schema 2. */
    public static final int SCHEMA = 3;
    public static final int LEGACY_SCHEMA = 2;
    public static final int MAX_PROCESS_BYTES = 32 * 1024;
    public static final int MAX_STACKS = 32;
    public static final int MAX_BYTES = 256 * 1024;
    public static final int MAX_ARRAY_LEN = 4096;

    private static final HolderLookup.Provider BUILTIN_REGISTRIES = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);

    public static HolderLookup.Provider defaultRegistries() {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        return server != null ? server.registryAccess() : BUILTIN_REGISTRIES;
    }

    public static CompoundTag save(JobLedger ledger) {
        return save(ledger, defaultRegistries());
    }

    /**
     * Strict serializer used for preflighting and normal saving. Throws {@link IllegalStateException} when a newly
     * built ledger violates size bounds (unknown/oversized raw payloads return their retained copy unmodified).
     */
    public static CompoundTag save(JobLedger ledger, HolderLookup.Provider registries) {
        if (ledger.unknownSchema() != null) return ledger.unknownSchema().copy();
        CompoundTag tag = buildTag(ledger, registries);
        if (ledger.process() != null) {
            int processSize = encodedSize(ledger.process());
            if (processSize > MAX_PROCESS_BYTES) {
                throw new IllegalStateException("physical process too large: " + processSize + " bytes");
            }
        }
        int size = encodedSize(tag);
        if (size > MAX_BYTES) {
            throw new IllegalStateException("job ledger too large: " + size + " bytes");
        }
        return tag;
    }

    public static CompoundTag saveForDisk(JobLedger ledger) {
        return saveForDisk(ledger, defaultRegistries());
    }

    /**
     * Chunk-save safe serializer: never lets an unexpected size exception abort chunk saving. Oversized or unreadable
     * ledgers retain their raw data on disk safely.
     */
    public static CompoundTag saveForDisk(JobLedger ledger, HolderLookup.Provider registries) {
        if (ledger.unknownSchema() != null) return ledger.unknownSchema().copy();
        try {
            return save(ledger, registries);
        } catch (RuntimeException e) {
            ImmersiveBrewing.LOGGER.error("Immersive Brewing: ledger {} exceeded normal bounds on disk save ({}); retaining raw payload",
                    ledger.jobId(), e.getMessage());
            return buildTagUnchecked(ledger, registries);
        }
    }

    private static CompoundTag buildTag(JobLedger ledger, HolderLookup.Provider registries) {
        if (ledger.inputs().size() > MAX_STACKS) {
            throw new IllegalStateException("too many input stacks in a ledger: " + ledger.inputs().size());
        }
        if (ledger.reserved().size() > MAX_STACKS) {
            throw new IllegalStateException("too many reserved stacks in a ledger: " + ledger.reserved().size());
        }
        return buildTagUnchecked(ledger, registries);
    }

    private static CompoundTag buildTagUnchecked(JobLedger ledger, HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("schema", ledger.process() == null ? LEGACY_SCHEMA : SCHEMA);
        tag.putUUID("job", ledger.jobId());
        tag.putString("state", ledger.state().name());
        tag.putString("operation", ledger.operation().name());
        ListTag inputsTag = new ListTag();
        for (ItemStack s : ledger.inputs()) inputsTag.add(saveStack(s, registries));
        tag.put("inputs", inputsTag);
        ListTag reserved = new ListTag();
        for (SlotStack s : ledger.reserved()) reserved.add(s.save(registries));
        tag.put("reserved", reserved);
        tag.putInt("fuel", ledger.fuelCharges());
        tag.put("snapshot", ledger.snapshot().copy());
        tag.put("output", saveStack(ledger.outputSnapshot(), registries));
        tag.put("params", new LongArrayTag(ledger.params()));
        tag.put("sim", new LongArrayTag(ledger.simState()));
        tag.putLong("seed", ledger.seed());
        tag.putInt("extraction", ledger.extraction());
        if (ledger.brewerId() != null) tag.putUUID("brewer", ledger.brewerId());
        if (ledger.brewerName() != null) tag.putString("brewerName", ledger.brewerName());
        ListTag assistants = new ListTag();
        for (String a : ledger.assistants()) assistants.add(StringTag.valueOf(a));
        tag.put("assistants", assistants);
        if (ledger.recoveryReason() != null) tag.putString("recovery", ledger.recoveryReason());
        tag.putInt("resumes", ledger.resumes());
        tag.putInt("generation", ledger.dataGeneration());
        tag.putLong("lineage", ledger.lineage());
        if (ledger.process() != null) {
            tag.put("process", ledger.process().copy());
        }
        return tag;
    }

    public static JobLedger load(CompoundTag tag) {
        return load(tag, defaultRegistries());
    }

    public static JobLedger load(CompoundTag tag, HolderLookup.Provider registries) {
        if (tag == null || tag.isEmpty()) {
            return JobLedger.unknown(new CompoundTag(), "recovery.immersive_brewing.state_unreadable");
        }
        int rawSize = encodedSize(tag);
        if (rawSize > MAX_BYTES) {
            return JobLedger.unknown(tag.copy(), "recovery.immersive_brewing.oversized", true);
        }
        int schema = tag.getInt("schema");
        if (schema > SCHEMA || schema < 1) {
            return JobLedger.unknown(tag.copy(), "recovery.immersive_brewing.newer_schema");
        }
        ListTag inputsTag = tag.getList("inputs", Tag.TAG_COMPOUND);
        ListTag reservedTag = tag.getList("reserved", Tag.TAG_COMPOUND);
        ListTag namesTag = tag.getList("assistants", Tag.TAG_STRING);
        long[] params = tag.getLongArray("params");
        long[] sim = tag.getLongArray("sim");
        if (inputsTag.size() > MAX_STACKS || reservedTag.size() > MAX_STACKS
                || namesTag.size() > JobLedger.MAX_ASSISTANTS
                || params.length > MAX_ARRAY_LEN || sim.length > MAX_ARRAY_LEN) {
            return JobLedger.unknown(tag.copy(), "recovery.immersive_brewing.state_unreadable");
        }
        if (hasUnknownItem(inputsTag, false) || hasUnknownItem(reservedTag, true)
                || hasUnknownItem(tag.getCompound("output"))) {
            return JobLedger.unknown(tag.copy(), "recovery.immersive_brewing.missing_item");
        }
        JobState state = parseEnum(JobState.class, tag.getString("state"));
        Operation operation = parseEnum(Operation.class, tag.getString("operation"));
        if (state == null || operation == null) {
            return JobLedger.unknown(tag.copy(), "recovery.immersive_brewing.state_unreadable");
        }

        List<ItemStack> inputs = new ArrayList<>(inputsTag.size());
        for (int i = 0; i < inputsTag.size(); i++) {
            CompoundTag entry = inputsTag.getCompound(i);
            if (!validStackTag(entry)) {
                return JobLedger.unknown(tag.copy(), "recovery.immersive_brewing.state_unreadable");
            }
            ItemStack s = loadStack(entry, registries);
            if (s.isEmpty() || s.getCount() <= 0) {
                return JobLedger.unknown(tag.copy(), "recovery.immersive_brewing.state_unreadable");
            }
            inputs.add(s);
        }

        List<SlotStack> reserved = new ArrayList<>(reservedTag.size());
        for (int i = 0; i < reservedTag.size(); i++) {
            CompoundTag entry = reservedTag.getCompound(i);
            int slot = entry.getInt("slot");
            CompoundTag stackTag = entry.getCompound("stack");
            if (slot < 0 || !validStackTag(stackTag)) {
                return JobLedger.unknown(tag.copy(), "recovery.immersive_brewing.state_unreadable");
            }
            SlotStack ss = SlotStack.load(entry, registries);
            if (ss.stack().isEmpty() || ss.stack().getCount() <= 0) {
                return JobLedger.unknown(tag.copy(), "recovery.immersive_brewing.state_unreadable");
            }
            reserved.add(ss);
        }

        List<String> assistants = new ArrayList<>(namesTag.size());
        for (int i = 0; i < namesTag.size(); i++) assistants.add(namesTag.getString(i));

        CompoundTag outputTag = tag.getCompound("output");
        if (!outputTag.isEmpty() && !validStackTag(outputTag)) {
            return JobLedger.unknown(tag.copy(), "recovery.immersive_brewing.state_unreadable");
        }

        JobLedger ledger = new JobLedger(
                tag.hasUUID("job") ? tag.getUUID("job") : UUID.randomUUID(),
                operation, state, inputs, reserved, Math.max(0, tag.getInt("fuel")),
                tag.getCompound("snapshot").copy(),
                loadStack(outputTag, registries), params, sim, tag.getLong("seed"),
                tag.getInt("extraction"),
                tag.hasUUID("brewer") ? tag.getUUID("brewer") : null,
                tag.contains("brewerName", Tag.TAG_STRING) ? tag.getString("brewerName") : null,
                assistants,
                tag.contains("recovery", Tag.TAG_STRING) ? tag.getString("recovery") : null,
                Math.max(0, tag.getInt("resumes")),
                tag.getInt("generation"),
                tag.getLong("lineage"));

        if (schema >= 3 && tag.contains("process", Tag.TAG_COMPOUND)) {
            CompoundTag process = tag.getCompound("process");
            if (encodedSize(process) > MAX_PROCESS_BYTES) {
                return JobLedger.unknown(tag.copy(), "recovery.immersive_brewing.oversized", true);
            }
            ledger.setProcess(process.copy());
            LedgerValidation.Result check = LedgerValidation.validateProcessConsistency(ledger);
            if (!check.valid()) {
                return JobLedger.unknown(tag.copy(), check.reasonKey() != null
                        ? check.reasonKey() : "recovery.immersive_brewing.process_unreadable");
            }
        }
        if (ledger.state() == JobState.RUNNING && (operation.interactive() || ledger.physical())) {
            ledger.setState(JobState.SEALED);
        }
        return ledger;
    }

    private static boolean validStackTag(CompoundTag stack) {
        if (stack.isEmpty() || !stack.contains("id", Tag.TAG_STRING)) return false;
        if (stack.contains("FullCount", Tag.TAG_ANY_NUMERIC) && stack.getInt("FullCount") <= 0) return false;
        if (!stack.contains("FullCount")) {
            if (stack.contains("count", Tag.TAG_ANY_NUMERIC) && stack.getInt("count") <= 0) return false;
            if (stack.contains("Count", Tag.TAG_ANY_NUMERIC) && stack.getInt("Count") <= 0) return false;
        }
        return true;
    }

    private static boolean hasUnknownItem(ListTag list, boolean wrapped) {
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = list.getCompound(i);
            if (hasUnknownItem(wrapped ? entry.getCompound("stack") : entry)) return true;
        }
        return false;
    }

    private static boolean hasUnknownItem(CompoundTag stack) {
        if (stack.isEmpty() || !stack.contains("id", Tag.TAG_STRING)) return false;
        ResourceLocation id = ResourceLocation.tryParse(stack.getString("id"));
        return id == null || !BuiltInRegistries.ITEM.containsKey(id);
    }

    public static CompoundTag saveStack(ItemStack stack) {
        return saveStack(stack, defaultRegistries());
    }

    public static ItemStack loadStack(CompoundTag tag) {
        return loadStack(tag, defaultRegistries());
    }

    public static CompoundTag saveStack(ItemStack stack, HolderLookup.Provider registries) {
        if (stack.isEmpty()) return new CompoundTag();
        int count = stack.getCount();
        ItemStack bounded = count > 99 ? stack.copyWithCount(99) : stack;
        CompoundTag tag = (CompoundTag) bounded.save(registries);
        tag.putInt("FullCount", count);
        return tag;
    }

    public static ItemStack loadStack(CompoundTag tag, HolderLookup.Provider registries) {
        if (tag.isEmpty()) return ItemStack.EMPTY;
        if (tag.contains("FullCount", Tag.TAG_INT) && tag.getInt("FullCount") <= 0) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = ItemStack.parseOptional(registries, tag);
        if (!stack.isEmpty() && tag.contains("FullCount", Tag.TAG_INT)) {
            int full = tag.getInt("FullCount");
            if (full <= 0) return ItemStack.EMPTY;
            stack.setCount(full);
        }
        return stack;
    }

    public static ListTag saveStacks(List<ItemStack> stacks) {
        return saveStacks(stacks, defaultRegistries());
    }

    public static ListTag saveStacks(List<ItemStack> stacks, HolderLookup.Provider registries) {
        if (stacks.size() > MAX_STACKS) throw new IllegalStateException("too many stacks in a ledger: " + stacks.size());
        ListTag list = new ListTag();
        for (ItemStack s : stacks) list.add(saveStack(s, registries));
        return list;
    }

    public static List<ItemStack> loadStacks(ListTag list) {
        return loadStacks(list, defaultRegistries());
    }

    public static List<ItemStack> loadStacks(ListTag list, HolderLookup.Provider registries) {
        if (list.size() > MAX_STACKS) throw new IllegalArgumentException("stack list exceeds " + MAX_STACKS);
        List<ItemStack> out = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) {
            ItemStack s = loadStack(list.getCompound(i), registries);
            if (!s.isEmpty()) out.add(s);
        }
        return out;
    }

    public static int encodedSize(CompoundTag tag) {
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            NbtIo.write(tag, new DataOutputStream(bytes));
            return bytes.size();
        } catch (IOException e) {
            return Integer.MAX_VALUE;
        }
    }

    @Nullable
    private static <E extends Enum<E>> E parseEnum(Class<E> type, String name) {
        if (name == null || name.isEmpty()) return null;
        try {
            return Enum.valueOf(type, name);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private LedgerCodec() {}
}
