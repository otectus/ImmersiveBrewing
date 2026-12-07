package com.otectus.immersivebrewing.batch;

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

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Versioned NBT form of a {@link JobLedger} (spec 20.3). Bounded: list lengths and the total encoded size are checked
 * on save and load.
 */
public final class LedgerCodec {
    public static final int SCHEMA = 3;
    public static final int LEGACY_SCHEMA = 2;
    public static final int MAX_PROCESS_BYTES = 32 * 1024;
    public static final int MAX_STACKS = 32;
    public static final int MAX_BYTES = 256 * 1024;

    public static CompoundTag save(JobLedger ledger, HolderLookup.Provider registries) {
        if (ledger.unknownSchema() != null) return ledger.unknownSchema().copy();
        CompoundTag tag = new CompoundTag();
        tag.putInt("schema", ledger.process() == null ? LEGACY_SCHEMA : SCHEMA);
        tag.putUUID("job", ledger.jobId());
        tag.putString("state", ledger.state().name());
        tag.putString("operation", ledger.operation().name());
        tag.put("inputs", saveStacks(ledger.inputs(), registries));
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
            int processSize = encodedSize(ledger.process());
            if (processSize > MAX_PROCESS_BYTES) throw new IllegalStateException("physical process too large: " + processSize + " bytes");
            tag.put("process", ledger.process().copy());
        }
        int size = encodedSize(tag);
        if (size > MAX_BYTES) throw new IllegalStateException("job ledger too large: " + size + " bytes");
        return tag;
    }

    public static JobLedger load(CompoundTag tag, HolderLookup.Provider registries) {
        int schema = tag.getInt("schema");
        if (schema > SCHEMA || schema < 1) return JobLedger.unknown(tag.copy(), "recovery.immersive_brewing.newer_schema");
        if (hasUnknownItem(tag.getList("inputs", Tag.TAG_COMPOUND), false)
                || hasUnknownItem(tag.getList("reserved", Tag.TAG_COMPOUND), true)
                || hasUnknownItem(tag.getCompound("output"))) {
            return JobLedger.unknown(tag.copy(), "recovery.immersive_brewing.missing_item");
        }
        JobState state = enumOr(JobState.class, tag.getString("state"), JobState.RECOVERY);
        Operation operation = enumOr(Operation.class, tag.getString("operation"), Operation.BREW);
        List<SlotStack> reserved = new ArrayList<>();
        ListTag list = tag.getList("reserved", Tag.TAG_COMPOUND);
        for (int i = 0; i < Math.min(list.size(), MAX_STACKS); i++) reserved.add(SlotStack.load(list.getCompound(i), registries));
        List<String> assistants = new ArrayList<>();
        ListTag names = tag.getList("assistants", Tag.TAG_STRING);
        for (int i = 0; i < Math.min(names.size(), JobLedger.MAX_ASSISTANTS); i++) assistants.add(names.getString(i));
        JobLedger ledger = new JobLedger(tag.hasUUID("job") ? tag.getUUID("job") : UUID.randomUUID(), operation, state,
                loadStacks(tag.getList("inputs", Tag.TAG_COMPOUND), registries), reserved, tag.getInt("fuel"), tag.getCompound("snapshot"),
                loadStack(tag.getCompound("output"), registries), tag.getLongArray("params"), tag.getLongArray("sim"), tag.getLong("seed"),
                tag.getInt("extraction"), tag.hasUUID("brewer") ? tag.getUUID("brewer") : null,
                tag.contains("brewerName", Tag.TAG_STRING) ? tag.getString("brewerName") : null, assistants,
                tag.contains("recovery", Tag.TAG_STRING) ? tag.getString("recovery") : null, tag.getInt("resumes"),
                tag.getInt("generation"), tag.getLong("lineage"));
        if (schema >= 3 && tag.contains("process", Tag.TAG_COMPOUND)) {
            CompoundTag process = tag.getCompound("process");
            if (encodedSize(process) > MAX_PROCESS_BYTES) return JobLedger.unknown(tag.copy(), "recovery.immersive_brewing.process_unreadable");
            ledger.setProcess(process.copy());
        }
        if (ledger.state() == JobState.RUNNING && (operation.interactive() || ledger.physical())) ledger.setState(JobState.SEALED);
        return ledger;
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

    private static final HolderLookup.Provider BUILTIN_REGISTRIES = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);

    public static HolderLookup.Provider defaultRegistries() {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        return server != null ? server.registryAccess() : BUILTIN_REGISTRIES;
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
        ItemStack stack = ItemStack.parseOptional(registries, tag);
        if (!stack.isEmpty() && tag.contains("FullCount", Tag.TAG_INT)) {
            stack.setCount(Math.max(0, tag.getInt("FullCount")));
        }
        return stack;
    }

    public static ListTag saveStacks(List<ItemStack> stacks, HolderLookup.Provider registries) {
        if (stacks.size() > MAX_STACKS) throw new IllegalStateException("too many stacks in a ledger: " + stacks.size());
        ListTag list = new ListTag();
        for (ItemStack s : stacks) list.add(saveStack(s, registries));
        return list;
    }

    public static List<ItemStack> loadStacks(ListTag list, HolderLookup.Provider registries) {
        List<ItemStack> out = new ArrayList<>();
        for (int i = 0; i < Math.min(list.size(), MAX_STACKS); i++) {
            ItemStack s = loadStack(list.getCompound(i), registries);
            if (!s.isEmpty()) out.add(s);
        }
        return out;
    }

    static int encodedSize(CompoundTag tag) {
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            NbtIo.write(tag, new DataOutputStream(bytes));
            return bytes.size();
        } catch (IOException e) {
            return Integer.MAX_VALUE;
        }
    }

    private static <E extends Enum<E>> E enumOr(Class<E> type, String name, E fallback) {
        try {
            return Enum.valueOf(type, name);
        } catch (IllegalArgumentException e) {
            return fallback;
        }
    }

    private LedgerCodec() {}
}
