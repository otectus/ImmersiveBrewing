package com.otectus.immersivebrewing.blockentity;

import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Pure, copy-only output & refund placement dry-runner shared by all station commit, recovery, and cancellation paths
 * (1.5.0 §3.1–§3.2).
 *
 * <p>Merges equal item + full tags into non-reserved compatible stacks first, then splits into empty compatible slots
 * in ascending index order, respecting both slot limits and {@link ItemStack#getMaxStackSize()}. Fixed destinations
 * (such as Kettle rail holes) stay pinned and reject duplicates or occupied destinations. Computes totals with checked
 * {@code long} arithmetic and never mutates live station inventories until {@link #apply} is called.
 */
public final class OutputPlacement {

    public record Plan(
            boolean ok,
            int baseSlot,
            List<ItemStack> initialSlots,
            List<ItemStack> finalSlots,
            boolean[] finishedFlags,
            @Nullable String refusalKey,
            int[] affectedIndices,
            int requiredSlots,
            int availableSlots) {

        public void apply(StationBlockEntity station) {
            if (!ok) throw new IllegalStateException("Cannot apply failed OutputPlacement plan: " + refusalKey);
            for (int i = 0; i < finalSlots.size(); i++) {
                int abs = baseSlot + i;
                station.putDirect(abs, finalSlots.get(i).copy());
                if (finishedFlags[i]) {
                    station.finished[abs] = true;
                }
            }
        }
    }

    /**
     * Plans pooled insertion of {@code outputs} into {@code [baseSlot, baseSlot + slotCount)} of {@code station}.
     * Existing stacks merge first (only into non-reserved slots where item + full tags match), then empty slots in
     * ascending order.
     */
    public static Plan planPooled(
            StationBlockEntity station,
            int baseSlot,
            int slotCount,
            List<ItemStack> outputs,
            boolean markFinished,
            String refusalKey) {
        List<ItemStack> current = new ArrayList<>(slotCount);
        int[] limits = new int[slotCount];
        boolean[] finished = new boolean[slotCount];
        for (int i = 0; i < slotCount; i++) {
            int abs = baseSlot + i;
            current.add(station.inventory().getStackInSlot(abs).copy());
            limits[i] = Math.max(1, station.slotLimit(abs));
            finished[i] = station.finishedAt(abs);
        }
        return planPooled(baseSlot, current, limits, finished, outputs, markFinished, refusalKey);
    }

    /** Pure overload for unit testing without a live block entity. */
    public static Plan planPooled(
            int baseSlot,
            List<ItemStack> currentSlots,
            int[] slotLimits,
            boolean[] currentFinished,
            List<ItemStack> outputs,
            boolean markFinished,
            String refusalKey) {
        int n = currentSlots.size();
        List<ItemStack> initial = new ArrayList<>(n);
        List<ItemStack> working = new ArrayList<>(n);
        boolean[] finished = Arrays.copyOf(currentFinished, n);
        int availableEmpty = 0;
        for (int i = 0; i < n; i++) {
            ItemStack copy = currentSlots.get(i).copy();
            initial.add(copy.copy());
            working.add(copy);
            if (copy.isEmpty()) availableEmpty++;
        }

        List<Integer> touched = new ArrayList<>();
        long totalUnits = 0L;
        int slotsNeededEstimate = 0;
        for (ItemStack raw : outputs) {
            if (raw == null || raw.isEmpty()) continue;
            if (raw.getCount() <= 0) continue;
            try {
                totalUnits = Math.addExact(totalUnits, raw.getCount());
            } catch (ArithmeticException overflow) {
                return new Plan(false, baseSlot, List.copyOf(initial), List.copyOf(initial),
                        finished, refusalKey, new int[0], Integer.MAX_VALUE, availableEmpty);
            }
            int maxStack = Math.max(1, raw.getMaxStackSize());
            slotsNeededEstimate += (int) Math.min(Integer.MAX_VALUE, ((long) raw.getCount() + maxStack - 1L) / maxStack);

            int remaining = raw.getCount();
            // Pass 1: merge into existing equal item + full component stacks in ascending order.
            for (int i = 0; i < n && remaining > 0; i++) {
                ItemStack slot = working.get(i);
                if (slot.isEmpty() || !ItemStack.isSameItemSameComponents(slot, raw)) continue;
                int cap = Math.min(slotLimits[i], slot.getMaxStackSize());
                int room = Math.max(0, cap - slot.getCount());
                if (room <= 0) continue;
                int move = Math.min(remaining, room);
                working.set(i, slot.copyWithCount(slot.getCount() + move));
                if (markFinished) finished[i] = true;
                if (!touched.contains(baseSlot + i)) touched.add(baseSlot + i);
                remaining -= move;
            }
            // Pass 2: split into empty slots in ascending order.
            for (int i = 0; i < n && remaining > 0; i++) {
                ItemStack slot = working.get(i);
                if (!slot.isEmpty()) continue;
                int cap = Math.min(slotLimits[i], raw.getMaxStackSize());
                if (cap <= 0) continue;
                int move = Math.min(remaining, cap);
                working.set(i, raw.copyWithCount(move));
                if (markFinished) finished[i] = true;
                if (!touched.contains(baseSlot + i)) touched.add(baseSlot + i);
                remaining -= move;
            }
            if (remaining > 0) {
                int[] affected = new int[n];
                for (int i = 0; i < n; i++) affected[i] = baseSlot + i;
                return new Plan(false, baseSlot, List.copyOf(initial), List.copyOf(initial),
                        Arrays.copyOf(currentFinished, n), refusalKey, affected, Math.max(1, slotsNeededEstimate), availableEmpty);
            }
        }
        int[] affected = touched.stream().mapToInt(Integer::intValue).toArray();
        return new Plan(true, baseSlot, List.copyOf(initial), List.copyOf(working),
                finished, null, affected, slotsNeededEstimate, availableEmpty);
    }

    /**
     * Plans fixed-slot placement (e.g. Kettle finishing rail holes): each output goes to its exact designated relative
     * index in {@code [0, slotCount)}. Rejects out-of-range indices, duplicate destinations, or occupied slots.
     */
    public static Plan planFixed(
            StationBlockEntity station,
            int baseSlot,
            int slotCount,
            int[] targetRelativeSlots,
            List<ItemStack> outputs,
            boolean markFinished,
            String refusalKey) {
        List<ItemStack> current = new ArrayList<>(slotCount);
        int[] limits = new int[slotCount];
        boolean[] finished = new boolean[slotCount];
        for (int i = 0; i < slotCount; i++) {
            int abs = baseSlot + i;
            current.add(station.inventory().getStackInSlot(abs).copy());
            limits[i] = Math.max(1, station.slotLimit(abs));
            finished[i] = station.finishedAt(abs);
        }
        return planFixed(baseSlot, current, limits, finished, targetRelativeSlots, outputs, markFinished, refusalKey);
    }

    public static Plan planFixed(
            int baseSlot,
            List<ItemStack> currentSlots,
            int[] slotLimits,
            boolean[] currentFinished,
            int[] targetRelativeSlots,
            List<ItemStack> outputs,
            boolean markFinished,
            String refusalKey) {
        int n = currentSlots.size();
        List<ItemStack> initial = new ArrayList<>(n);
        List<ItemStack> working = new ArrayList<>(n);
        boolean[] finished = Arrays.copyOf(currentFinished, n);
        int available = 0;
        for (int i = 0; i < n; i++) {
            ItemStack copy = currentSlots.get(i).copy();
            initial.add(copy.copy());
            working.add(copy);
            if (copy.isEmpty()) available++;
        }
        if (targetRelativeSlots == null || targetRelativeSlots.length != outputs.size()) {
            return new Plan(false, baseSlot, List.copyOf(initial), List.copyOf(initial),
                    Arrays.copyOf(currentFinished, n), refusalKey, new int[0], outputs.size(), available);
        }
        Set<Integer> seen = new LinkedHashSet<>();
        List<Integer> blocked = new ArrayList<>();
        for (int i = 0; i < outputs.size(); i++) {
            int rel = targetRelativeSlots[i];
            if (rel < 0 || rel >= n || !seen.add(rel)) {
                return new Plan(false, baseSlot, List.copyOf(initial), List.copyOf(initial),
                        Arrays.copyOf(currentFinished, n), refusalKey, new int[] {rel}, outputs.size(), available);
            }
            ItemStack out = outputs.get(i);
            if (out == null || out.isEmpty()) continue;
            int cap = Math.min(slotLimits[rel], out.getMaxStackSize());
            if (!working.get(rel).isEmpty() || out.getCount() > cap) {
                blocked.add(baseSlot + rel);
            } else {
                working.set(rel, out.copy());
                if (markFinished) finished[rel] = true;
            }
        }
        if (!blocked.isEmpty()) {
            return new Plan(false, baseSlot, List.copyOf(initial), List.copyOf(initial),
                    Arrays.copyOf(currentFinished, n), refusalKey,
                    blocked.stream().mapToInt(Integer::intValue).toArray(), outputs.size(), available);
        }
        int[] affected = seen.stream().mapToInt(r -> baseSlot + r).toArray();
        return new Plan(true, baseSlot, List.copyOf(initial), List.copyOf(working),
                finished, null, affected, outputs.size(), available);
    }

    /**
     * Checks whether {@code outputs} could EVER fit on an completely empty shelf of {@code slotCount} slots with
     * {@code slotLimit}, used to distinguish permanently impossible recipes from temporarily full shelves.
     */
    public static boolean fitsEmptyShelf(int slotCount, int slotLimit, List<ItemStack> outputs) {
        List<ItemStack> empty = new ArrayList<>(slotCount);
        int[] limits = new int[slotCount];
        boolean[] finished = new boolean[slotCount];
        for (int i = 0; i < slotCount; i++) {
            empty.add(ItemStack.EMPTY);
            limits[i] = slotLimit;
        }
        return planPooled(0, empty, limits, finished, outputs, false, "no_room").ok();
    }

    private OutputPlacement() {}
}
