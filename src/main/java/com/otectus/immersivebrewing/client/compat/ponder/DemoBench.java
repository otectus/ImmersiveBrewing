package com.otectus.immersivebrewing.client.compat.ponder;

import com.otectus.immersivebrewing.batch.JobState;
import com.otectus.immersivebrewing.batch.LedgerCodec;
import com.otectus.immersivebrewing.batch.Operation;
import com.otectus.immersivebrewing.minigame.preparation.PreparationMode;
import com.otectus.immersivebrewing.potion.PotionContentsService;
import com.otectus.immersivebrewing.workshop.AlembicProcess;
import com.otectus.immersivebrewing.workshop.KettleProcess;
import com.otectus.immersivebrewing.workshop.MortarProcess;
import com.otectus.immersivebrewing.workshop.ReactionFamily;
import com.otectus.immersivebrewing.workshop.WorkshopKind;
import com.otectus.immersivebrewing.workshop.WorkshopParts;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.UUID;

/**
 * The demonstrations' presentation fixtures: the real, pure brewing, preparation and distillation processes
 * ({@link KettleProcess}, {@link MortarProcess}, {@link AlembicProcess}) driven by scripted hands, inside the demonstration
 * only. Each driver writes exactly the snapshot a server writes for its station, so the real renderers, rigs and cues draw
 * it; nothing here touches a real station, inventory, ledger, network channel or reward. A driver is made fresh each time its
 * stretch of the scene starts, so replay and seek rebuild the same state from the same script.
 */
final class DemoBench {
    /** The demonstrators' identities (no real player has them; arms and poses are the actor's, not a player's). */
    static final UUID BREWER = new UUID(0x1B5EED, 1), HELPER = new UUID(0x1B5EED, 2), JOB = new UUID(0x1B5EED, 3);

    private DemoBench() {}

    // ------------------------------------------------------------------------------------------------ the kettle

    /** A Kettle batch in progress: the real process, its bottles and doses, and the paddle's scripted path. */
    static final class Kettle {
        final KettleProcess process;
        final ItemStack output;
        final ItemStack input;
        final List<Item> doses;
        final int[] colors;
        double angle;
        boolean stirring;
        boolean deep;
        double speed = 1.4;
        boolean sealed;
        boolean helperOnBurner;

        Kettle(ReactionFamily family, int servings, ItemStack input, ItemStack output, List<Item> doses, int... colors) {
            double[] cooling = new double[doses.size()], kick = new double[doses.size()];
            for (int i = 0; i < doses.size(); i++) {
                cooling[i] = 0.06;
                kick[i] = family.kick;
            }
            KettleProcess.Setup setup = new KettleProcess.Setup(family, family.idealLow, family.idealHigh, family.idealLow - 0.12,
                    family.idealHigh + 0.12, 1.0, 5, 2.5, cooling, kick, "immersive_brewing:demonstration", 0);
            int[] slots = new int[servings];
            for (int i = 0; i < servings; i++) slots[i] = i;
            this.process = KettleProcess.begin(setup, slots, BREWER);
            this.input = input.copyWithCount(1);
            this.output = output.copyWithCount(1);
            this.doses = doses;
            this.colors = colors.length > 0 ? colors : new int[] {PotionContentsService.colorRgb(input), PotionContentsService.colorRgb(output)};
        }

        /** One server step of the process with the current hands (stirring moves the paddle around the vessel). */
        void step() {
            double stir = 0;
            if (stirring) {
                angle += speed / (0.55 * (WorkshopParts.KETTLE_HX + WorkshopParts.KETTLE_HZ) / 2);
                stir = speed;
            }
            process.tick(stir, stirring ? 0.6 : 0, deep ? 1 : 0);
        }

        void steps(int n) {
            for (int i = 0; i < n; i++) step();
        }

        CompoundTag snapshot() {
            CompoundTag t = new CompoundTag();
            t.putByte("kind", (byte) WorkshopKind.KETTLE.ordinal());
            t.putByte("state", (byte) (sealed ? JobState.SEALED : JobState.RUNNING).ordinal());
            t.putByte("op", (byte) Operation.BREW.ordinal());
            t.putBoolean("physical", true);
            t.putUUID("job", JOB);
            t.putString("brewer", "Brewer");
            ListTag held = new ListTag();
            if (stirring && !sealed) {
                CompoundTag h = new CompoundTag();
                h.putByte("part", (byte) WorkshopParts.K_PADDLE);
                h.putString("name", "Brewer");
                h.putUUID("id", BREWER);
                h.putFloat("x", (float) (Math.cos(angle) * 0.55));
                h.putFloat("z", (float) (Math.sin(angle) * 0.55));
                h.putBoolean("contact", true);
                h.putBoolean("deep", deep);
                held.add(h);
            }
            if (helperOnBurner && !sealed) {
                CompoundTag h = new CompoundTag();
                h.putByte("part", (byte) WorkshopParts.K_BURNER);
                h.putString("name", "Helper");
                h.putUUID("id", HELPER);
                held.add(h);
            }
            t.put("held", held);
            t.putBoolean("paddle", true);
            t.putInt("fuel", 20);
            t.put("jobOutput", LedgerCodec.saveStack(output));
            ListTag doseItems = new ListTag();
            for (Item item : doses) doseItems.add(StringTag.valueOf(BuiltInRegistries.ITEM.getKey(item).toString()));
            t.put("doseItems", doseItems);
            int[] stage = new int[doses.size() + 1];
            for (int i = 0; i < stage.length; i++) stage[i] = colors[Math.min(colors.length - 1, i * (colors.length - 1) / Math.max(1, doses.size()))];
            t.put("stageColors", new IntArrayTag(stage));
            ListTag portions = new ListTag();
            for (int i = 0; i < process.portions(); i++) portions.add(LedgerCodec.saveStack(input));
            t.put("portionItems", portions);
            CompoundTag k = new CompoundTag();
            process.writeSnapshot(k);
            t.put("kettle", k);
            return t;
        }
    }

    // ------------------------------------------------------------------------------------------------ the mortar

    /** A Mortar preparation in progress: the real process and the pestle's or scraper's scripted path. */
    static final class Mortar {
        /** What the scripted hands do each tick. */
        enum Hands { REST, GRIND, PRESS, FOLD }

        Hands hands = Hands.REST;
        final MortarProcess process;
        final ItemStack reagent;
        final int units;
        double angle;
        int tool = -1;
        boolean contact;
        double effort = 0.55;
        long tick;

        Mortar(PreparationMode mode, ItemStack reagent, int units, double endpointLow, double endpointHigh) {
            this.reagent = reagent.copyWithCount(1);
            this.units = units;
            this.process = MortarProcess.begin(new MortarProcess.Setup(mode, units, endpointLow, endpointHigh, Math.min(0.97, endpointHigh + 0.08),
                    0.35, 0.75, 1.6, "immersive_brewing:demonstration", 0), BREWER);
        }

        /** Grinds in arcs around the bowl (the pestle in contact). */
        void grind(double px) {
            tool = WorkshopParts.M_PESTLE;
            contact = true;
            angle += px / (0.45 * WorkshopParts.MORTAR_R);
            process.grind(px, u(), v(), effort);
            process.tick();
            tick++;
        }

        /** Presses at the pestle's position (rate-limited exactly as the server limits presses). */
        void press() {
            tool = WorkshopParts.M_PESTLE;
            contact = true;
            process.press(u(), v(), effort, tick);
            process.tick();
            tick++;
        }

        /** Folds with the scraper round the rim. */
        void fold(double px) {
            tool = WorkshopParts.M_SCRAPER;
            contact = true;
            angle += px / (0.8 * WorkshopParts.MORTAR_R);
            process.fold(px);
            process.tick();
            tick++;
        }

        void rest() {
            contact = false;
            process.tick();
            tick++;
        }

        /** One server step with the current hands. */
        void advance() {
            switch (hands) {
                case GRIND -> grind(1.3);
                case PRESS -> press();
                case FOLD -> fold(1.0);
                default -> rest();
            }
        }

        double u() {
            return Math.cos(angle) * (tool == WorkshopParts.M_SCRAPER ? 0.8 : 0.45);
        }

        double v() {
            return Math.sin(angle) * (tool == WorkshopParts.M_SCRAPER ? 0.8 : 0.45);
        }

        CompoundTag snapshot() {
            CompoundTag t = new CompoundTag();
            t.putByte("kind", (byte) WorkshopKind.MORTAR.ordinal());
            t.putByte("state", (byte) JobState.RUNNING.ordinal());
            t.putByte("op", (byte) Operation.PREPARE.ordinal());
            t.putBoolean("physical", true);
            t.putUUID("job", JOB);
            ListTag held = new ListTag();
            if (tool >= 0) {
                CompoundTag h = new CompoundTag();
                h.putByte("part", (byte) tool);
                h.putString("name", "Brewer");
                h.putUUID("id", BREWER);
                h.putFloat("x", (float) u());
                h.putFloat("z", (float) v());
                h.putBoolean("contact", contact);
                held.add(h);
            }
            t.put("held", held);
            t.put("reagent", LedgerCodec.saveStack(reagent));
            t.putInt("units", units);
            t.putBoolean("preparable", true);
            CompoundTag m = new CompoundTag();
            process.writeSnapshot(m);
            t.put("mortar", m);
            return t;
        }
    }

    // ------------------------------------------------------------------------------------------------ the alembic

    /** A purification run: the real process with scripted burner, coolant and diverter. */
    static final class Alembic {
        final AlembicProcess process;
        final ItemStack charge;
        final int servings;

        Alembic(ItemStack charge, int servings, int qualityIn) {
            this.charge = charge.copyWithCount(1);
            this.servings = servings;
            this.process = AlembicProcess.begin(new AlembicProcess.Setup(servings / 3, 3, 2, 70, qualityIn, 500), BREWER);
            process.setClamped(true);
        }

        void steps(int n) {
            for (int i = 0; i < n; i++) process.tick();
        }

        CompoundTag snapshot() {
            CompoundTag t = new CompoundTag();
            t.putByte("kind", (byte) WorkshopKind.ALEMBIC.ordinal());
            t.putByte("state", (byte) JobState.RUNNING.ordinal());
            t.putByte("op", (byte) Operation.PURIFY.ordinal());
            t.putBoolean("physical", true);
            t.putUUID("job", JOB);
            t.put("held", new ListTag());
            t.putInt("coolantMb", 1000);
            t.putInt("coolantCapacity", 2000);
            t.putBoolean("reclaimMode", false);
            t.putBoolean("reclaimAllowed", true);
            t.put("charge", LedgerCodec.saveStack(charge));
            t.putInt("chargeCount", servings);
            CompoundTag a = new CompoundTag();
            process.writeSnapshot(a);
            t.put("alembic", a);
            return t;
        }
    }

    /** An idle Alembic with its fitting on reclaim (and, while it works, its progress). */
    static CompoundTag reclaiming(int progress, boolean working) {
        CompoundTag t = new CompoundTag();
        t.putByte("kind", (byte) WorkshopKind.ALEMBIC.ordinal());
        if (working) {
            t.putByte("state", (byte) JobState.RUNNING.ordinal());
            t.putByte("op", (byte) Operation.RECLAIM.ordinal());
            t.putBoolean("physical", true);
            t.putUUID("job", JOB);
            t.putByte("reclaimProgress", (byte) Math.max(0, Math.min(100, progress)));
        }
        t.put("held", new ListTag());
        t.putInt("coolantMb", 0);
        t.putInt("coolantCapacity", 2000);
        t.putBoolean("reclaimMode", true);
        t.putBoolean("reclaimAllowed", true);
        return t;
    }

    /** An idle station's snapshot (nothing reserved). */
    static CompoundTag idle(WorkshopKind kind) {
        CompoundTag t = new CompoundTag();
        t.putByte("kind", (byte) kind.ordinal());
        t.put("held", new ListTag());
        if (kind == WorkshopKind.KETTLE) t.putBoolean("paddle", true);
        return t;
    }
}
