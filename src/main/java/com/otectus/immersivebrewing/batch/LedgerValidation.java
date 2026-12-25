package com.otectus.immersivebrewing.batch;

import com.otectus.immersivebrewing.workshop.FinishingProcess;
import com.otectus.immersivebrewing.workshop.KettleProcess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Preflight & structural validation for {@link JobLedger} payloads before admission and on load (1.5.0 §3.1 P0-4).
 * Verifies stack count caps, encoded NBT byte budgets (both process ≤32 KiB and combined ledger ≤256 KiB including
 * worst-case outputs, assistants, and terminal state), unique slot indices, and step/reservation consistency so no
 * start path can debit inputs and then throw on save.
 */
public final class LedgerValidation {

    /** Safety margin reserved for terminal state growth (assistants, control scores, finalized state). */
    public static final int TERMINAL_HEADROOM_BYTES = 2048;

    public record Result(boolean valid, @Nullable String reasonKey, @Nullable String detail) {
        public static final Result OK = new Result(true, null, null);

        public static Result fail(String reasonKey, String detail) {
            return new Result(false, reasonKey, detail);
        }
    }

    /**
     * Preflights a candidate ledger before mutating any station inventory slot. Simulates worst-case assistants and
     * terminal outputs and verifies both process and combined ledger byte budgets.
     */
    public static Result preflight(JobLedger candidate) {
        return preflight(candidate, List.of());
    }

    public static Result preflight(JobLedger candidate, List<ItemStack> projectedOutputs) {
        if (candidate == null) return Result.fail("notice.immersive_brewing.job_too_large", "null ledger");
        if (candidate.inputs().size() > LedgerCodec.MAX_STACKS) {
            return Result.fail("notice.immersive_brewing.job_too_large", "inputs exceed " + LedgerCodec.MAX_STACKS);
        }
        if (candidate.reserved().size() > LedgerCodec.MAX_STACKS) {
            return Result.fail("notice.immersive_brewing.job_too_large", "reserved exceed " + LedgerCodec.MAX_STACKS);
        }
        if (candidate.assistants().size() > JobLedger.MAX_ASSISTANTS) {
            return Result.fail("notice.immersive_brewing.job_too_large", "assistants exceed " + JobLedger.MAX_ASSISTANTS);
        }
        for (ItemStack in : candidate.inputs()) {
            if (in == null || in.isEmpty() || in.getCount() <= 0) {
                return Result.fail("recovery.immersive_brewing.state_unreadable", "invalid input stack");
            }
        }
        for (SlotStack res : candidate.reserved()) {
            if (res == null || res.slot() < 0 || res.stack().isEmpty() || res.stack().getCount() <= 0) {
                return Result.fail("recovery.immersive_brewing.state_unreadable", "invalid reserved stack");
            }
        }
        Result processCheck = validateProcessConsistency(candidate);
        if (!processCheck.valid()) return processCheck;

        if (candidate.process() != null) {
            int procBytes = LedgerCodec.encodedSize(candidate.process());
            if (procBytes > LedgerCodec.MAX_PROCESS_BYTES - 512) {
                return Result.fail("notice.immersive_brewing.job_too_large",
                        "process payload " + procBytes + " bytes exceeds safe budget");
            }
        }
        try {
            CompoundTag encoded = LedgerCodec.save(candidate);
            int totalBytes = LedgerCodec.encodedSize(encoded);
            int projectedOutputBytes = 0;
            if (projectedOutputs != null && !projectedOutputs.isEmpty()) {
                ListTag outList = new ListTag();
                for (ItemStack s : projectedOutputs) {
                    if (s != null && !s.isEmpty()) outList.add(LedgerCodec.saveStack(s));
                }
                CompoundTag wrap = new CompoundTag();
                wrap.put("out", outList);
                projectedOutputBytes = LedgerCodec.encodedSize(wrap);
            }
            int worstCase = totalBytes + projectedOutputBytes + TERMINAL_HEADROOM_BYTES;
            if (worstCase > LedgerCodec.MAX_BYTES) {
                return Result.fail("notice.immersive_brewing.job_too_large",
                        "ledger worst-case size " + worstCase + " bytes exceeds " + LedgerCodec.MAX_BYTES);
            }
        } catch (RuntimeException e) {
            return Result.fail("notice.immersive_brewing.job_too_large", e.getMessage());
        }
        return Result.OK;
    }

    /**
     * Validates structural invariants between a physical process payload and its owning ledger:
     * unique slot indices in 0..5, portion count == owned inputs, and step units == reserved entry count until finalized.
     */
    public static Result validateProcessConsistency(JobLedger ledger) {
        CompoundTag proc = ledger.process();
        if (proc == null) return Result.OK;
        String kind = proc.getString("kind");
        if ("kettle".equals(kind)) {
            int[] slots = proc.getIntArray("slots");
            byte[] portions = proc.getByteArray("portions");
            if (slots.length != portions.length || slots.length > KettleProcess.MAX_SERVINGS) {
                return Result.fail("recovery.immersive_brewing.process_unreadable", "kettle portion table mismatch");
            }
            if (!uniqueValidSlots(slots, KettleProcess.MAX_SERVINGS)) {
                return Result.fail("recovery.immersive_brewing.process_unreadable", "duplicate or invalid kettle rack slots");
            }
            if (slots.length != ledger.inputs().size()) {
                return Result.fail("recovery.immersive_brewing.process_unreadable", "portion count differs from ledger inputs");
            }
            boolean finalized = proc.getBoolean("finalized");
            if (!finalized) {
                Result units = checkStepUnitsMatchReserved(ledger);
                if (!units.valid()) return units;
            }
        } else if ("finishing".equals(kind)) {
            int[] slots = proc.getIntArray("slots");
            if (slots.length > KettleProcess.MAX_SERVINGS || !uniqueValidSlots(slots, KettleProcess.MAX_SERVINGS)) {
                return Result.fail("recovery.immersive_brewing.process_unreadable", "duplicate or invalid finishing slots");
            }
            if (slots.length != ledger.inputs().size()) {
                return Result.fail("recovery.immersive_brewing.process_unreadable", "finishing slot count differs from inputs");
            }
            Result units = checkStepUnitsMatchReserved(ledger);
            if (!units.valid()) return units;
        }
        return Result.OK;
    }

    private static Result checkStepUnitsMatchReserved(JobLedger ledger) {
        ListTag steps = ledger.snapshot().getList("steps", Tag.TAG_COMPOUND);
        if (steps.isEmpty()) return Result.OK;
        int sumUnits = 0;
        for (int i = 0; i < steps.size(); i++) {
            int u = steps.getCompound(i).getInt("units");
            if (u <= 0) {
                return Result.fail("recovery.immersive_brewing.reagents_missing", "non-positive step units");
            }
            sumUnits += u;
        }
        if (sumUnits != ledger.reserved().size()) {
            return Result.fail("recovery.immersive_brewing.reagents_missing",
                    "step units " + sumUnits + " != reserved entries " + ledger.reserved().size());
        }
        return Result.OK;
    }

    public static boolean uniqueValidSlots(int[] slots, int maxExclusive) {
        Set<Integer> seen = new HashSet<>(slots.length * 2);
        for (int s : slots) {
            if (s < 0 || s >= maxExclusive || !seen.add(s)) return false;
        }
        return true;
    }

    private LedgerValidation() {}
}
