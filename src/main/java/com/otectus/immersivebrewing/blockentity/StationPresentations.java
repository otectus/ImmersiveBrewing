package com.otectus.immersivebrewing.blockentity;

import com.otectus.immersivebrewing.batch.JobLedger;
import com.otectus.immersivebrewing.batch.LedgerCodec;
import com.otectus.immersivebrewing.batch.Operation;
import com.otectus.immersivebrewing.session.SessionKind;
import com.otectus.immersivebrewing.session.SimHandles;
import com.otectus.immersivebrewing.workshop.KettleProcess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.alchemy.PotionUtils;

/** Read-only adaptation of immutable accepted plans and saved simulations. Never resolves recipes. */
public final class StationPresentations {
    public static final int DEFAULT_WATER_COLOR = 0x385DC6;

    /**
     * Computes the 1..9 stage RGB array (input + each step's {@code after} stack) before {@code finalizeBrew}
     * replaces ledger inputs. Respects {@code CustomPotionColor} via {@link PotionUtils#getColor} and preserves
     * black ({@code 0x000000}) as a valid color.
     */
    public static int[] computeStageColors(ItemStack input, ListTag steps) {
        int count = Math.min(KettleProcess.MAX_STEPS, steps.size());
        int[] colors = new int[count + 1];
        colors[0] = (input == null || input.isEmpty() ? DEFAULT_WATER_COLOR : PotionUtils.getColor(input)) & 0xFFFFFF;
        for (int i = 1; i < colors.length; i++) {
            ItemStack after = LedgerCodec.loadStack(steps.getCompound(i - 1).getCompound("after"));
            colors[i] = after.isEmpty() ? colors[i - 1] : (PotionUtils.getColor(after) & 0xFFFFFF);
        }
        return colors;
    }

    /** Returns the frozen stage RGB array captured at batch start, or computes it for historical saves without one. */
    public static int[] stageColors(JobLedger ledger) {
        if (ledger == null) return new int[] {DEFAULT_WATER_COLOR};
        CompoundTag snap = ledger.snapshot();
        if (snap.contains("stageColors", Tag.TAG_INT_ARRAY)) {
            int[] saved = snap.getIntArray("stageColors");
            if (saved.length >= 1 && saved.length <= KettleProcess.MAX_STEPS + 1) {
                int[] copy = new int[saved.length];
                for (int i = 0; i < saved.length; i++) copy[i] = saved[i] & 0xFFFFFF;
                return copy;
            }
        }
        ListTag steps = snap.getList("steps", Tag.TAG_COMPOUND);
        ItemStack input = ledger.inputs().isEmpty() ? ItemStack.EMPTY : ledger.inputs().get(0);
        return computeStageColors(input, steps);
    }

    /**
     * Single clamped color-pair selector shared by {@link BrewersKettleBlockEntity#physicalVisual},
     * {@link StationBlockEntity#publishVisual}, and {@link #frozen} (§5.1).
     *
     * <p>A dose count {@code d} blends {@code max(0, d - 1) -> d} while {@code REACTING}, and holds {@code d}
     * afterwards (waiting for next dose, resting, ready, finalized).
     */
    public static int[] colorPair(int[] colors, int doses, boolean reacting) {
        int[] palette = (colors == null || colors.length == 0) ? new int[] {DEFAULT_WATER_COLOR} : colors;
        int maxIdx = palette.length - 1;
        int d = Math.max(0, Math.min(maxIdx, doses));
        if (reacting && d > 0) {
            return new int[] {palette[d - 1] & 0xFFFFFF, palette[d] & 0xFFFFFF};
        }
        int held = palette[d] & 0xFFFFFF;
        return new int[] {held, held};
    }

    public static StationVisual frozen(JobLedger ledger) {
        if (ledger == null || ledger.unknownSchema() != null) return StationVisual.IDLE;
        try {
            if (ledger.physical()) {
                if (ledger.operation() == Operation.BREW && ledger.process() != null) {
                    CompoundTag proc = ledger.process();
                    int doses = Math.max(0, proc.getInt("doses"));
                    double progress = proc.getDouble("progress");
                    boolean finalized = proc.getBoolean("finalized");
                    boolean reacting = !finalized && doses > 0 && progress < 1.0 - 1e-9;
                    int[] pair = colorPair(stageColors(ledger), doses, reacting);
                    double temp = proc.getDouble("temp");
                    double circ = proc.getDouble("circ");
                    double trouble = Math.min(1.0, proc.getDouble("mixTrouble") + proc.getDouble("heatTrouble"));
                    return new StationVisual(Math.min(2, doses), 0, (float) temp, (float) circ, (float) trouble, (float) progress, false)
                            .details(StationVisual.Mortar.EMPTY,
                                    new StationVisual.Kettle(0, 0, doses, 0, pair[0], pair[1], (float) progress),
                                    StationVisual.Alembic.EMPTY, (int) proc.getLong("ticks"), Operation.BREW);
                }
                return StationVisual.IDLE;
            }
            if (ledger.operation().interactive()) {
                SessionKind kind = switch (ledger.operation()) {
                    case PREPARE -> SessionKind.PREPARATION;
                    case BREW -> SessionKind.BREWING;
                    default -> SessionKind.DISTILLATION;
                };
                return SimHandles.create(kind, ledger.params(), ledger.simState()).visual();
            }
            long[] state = ledger.simState();
            float progress = state.length == 0 ? 0 : Math.min(1, (float) state[0] / Math.max(1, ledger.snapshot().getInt("duration")));
            return new StationVisual(0, 0, .4F, 0, 0, progress, false);
        } catch (RuntimeException unreadable) {
            // Old/new or absent providers must retain the opaque ledger and use a generic sealed appearance.
            return StationVisual.IDLE;
        }
    }
    private StationPresentations() {}
}
