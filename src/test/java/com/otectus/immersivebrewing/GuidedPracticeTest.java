package com.otectus.immersivebrewing;

import com.otectus.immersivebrewing.client.tutorial.GuidedPractice;
import com.otectus.immersivebrewing.minigame.brewing.KettleInput;
import com.otectus.immersivebrewing.minigame.brewing.KettleParams;
import com.otectus.immersivebrewing.potion.QualityMath;
import com.otectus.immersivebrewing.workshop.AlembicProcess;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** IB-110-02 & 1.5.0 §6.3: replayable practice stages isolate one concept and align with productive scoring. */
class GuidedPracticeTest {
    @Test
    void stagesAreShortAndSingleConcept() {
        for (GuidedPractice.Stage stage : GuidedPractice.Stage.values()) {
            KettleParams params = GuidedPractice.params(stage);
            assertTrue(params.totalSteps() <= 12 * 20, stage + " remains a short lesson");
            assertTrue(params.disturbances().isEmpty(), stage + " has no unrelated random disturbance");
            assertEquals(stage == GuidedPractice.Stage.ADDITION ? 1 : 0, params.additions().size(), stage + " addition count");
        }
    }

    @Test
    void lessonFilterNeutralisesOnlyUnrelatedControls() {
        KettleInput all = new KettleInput(2, KettleInput.VIGOROUS, true);
        assertEquals(new KettleInput(2, 0, false), GuidedPractice.filter(GuidedPractice.Stage.HEAT, all, 1));
        assertEquals(new KettleInput(1, KettleInput.VIGOROUS, false), GuidedPractice.filter(GuidedPractice.Stage.CIRCULATION, all, 1));
        assertEquals(new KettleInput(1, 0, true), GuidedPractice.filter(GuidedPractice.Stage.ADDITION, all, 1));
    }

    @Test
    void recoveryStartsHotButInsidePhysicalBounds() {
        KettleParams params = GuidedPractice.params(GuidedPractice.Stage.RECOVERY);
        assertTrue(params.initialHeat() > params.phases().get(0).heatHigh(), "lesson deliberately starts above the target");
        assertTrue(params.initialHeat() <= 1 && params.initialBurner() <= 1, "mistake remains physically valid and recoverable");
    }

    @Test
    void practiceDistillationMatchesProductiveQualityAndCap() {
        // §9.4: Compare simulated and productive results on identical setups including quality 43 and cap 63.
        AlembicProcess.Setup setup = new AlembicProcess.Setup(1, 3, 2, 63, 43, 0);
        java.util.UUID brewer = java.util.UUID.randomUUID();
        AlembicProcess sim = AlembicProcess.begin(setup, brewer);
        AlembicProcess prod = AlembicProcess.begin(AlembicProcess.Setup.load(setup.save()), brewer);
        sim.setClamped(true);
        sim.setBurner(3);
        sim.setValve(2);
        prod.setClamped(true);
        prod.setBurner(3);
        prod.setValve(2);
        for (int t = 0; t < 2000 && !sim.finished(); t++) {
            boolean collect = sim.condensate() == AlembicProcess.Condensate.CLEAR;
            sim.setDiverter(collect);
            prod.setDiverter(collect);
            sim.tick();
            prod.tick();
        }
        assertTrue(sim.finished() && prod.finished(), "both runs complete deterministically");
        assertEquals(prod.distillation(), sim.distillation(), "simulated and productive distillation scores match");
        int qSim = QualityMath.purified(sim.setup().qualityIn(), sim.distillation(), sim.setup().cap());
        int qProd = QualityMath.purified(prod.setup().qualityIn(), prod.distillation(), prod.setup().cap());
        assertEquals(qProd, qSim, "purified output quality matches");
        assertTrue(qSim >= 43 && qSim <= 63, "respects input quality 43 and cap 63: " + qSim);
    }

    @Test
    void practiceReplyRejectedWhenUnrequestedFutureEpochOrHalfSynced() {
        com.otectus.immersivebrewing.client.ClientPacketHandler.resetDefinitions();
        com.otectus.immersivebrewing.client.workshop.PracticeBench.clear();
        try {
            var defs = new com.otectus.immersivebrewing.data.BrewingDefinitions(
                    1, java.util.List.of(), java.util.Map.of(), java.util.List.of(),
                    com.otectus.immersivebrewing.data.Exclusions.NONE);
            var bundle = com.otectus.immersivebrewing.network.SyncCodec.encode(
                    10L, com.otectus.immersivebrewing.config.EffectivePolicy.DEFAULT, defs, 1, java.util.List.of(), false);
            // Half-synced: definitions arrived, paired catalog has not arrived yet.
            com.otectus.immersivebrewing.client.ClientPacketHandler.definitions(bundle.defChunks().get(0));
            var unrequested = new com.otectus.immersivebrewing.network.packet.OpenPracticeS2C(
                    10L, 77, com.otectus.immersivebrewing.session.SessionKind.DISTILLATION, new net.minecraft.nbt.CompoundTag());
            org.junit.jupiter.api.Assertions.assertDoesNotThrow(
                    () -> com.otectus.immersivebrewing.client.ClientPacketHandler.practice(unrequested),
                    "half-synced / unrequested practice reply must be ignored before touching PracticeBench");
            org.junit.jupiter.api.Assertions.assertFalse(
                    com.otectus.immersivebrewing.client.workshop.PracticeBench.hasPending());
        } finally {
            com.otectus.immersivebrewing.client.workshop.PracticeBench.clear();
            com.otectus.immersivebrewing.client.ClientPacketHandler.resetDefinitions();
        }
    }

    @Test
    void practiceCorrelatorEnforcesSingleUseSupersedingCancellationAndOperatorZero() {
        var assembler = new com.otectus.immersivebrewing.client.ClientPacketHandler.SyncAssembler();
        var correlator = new com.otectus.immersivebrewing.client.ClientPacketHandler.PracticeCorrelator();
        var defs = new com.otectus.immersivebrewing.data.BrewingDefinitions(
                1, java.util.List.of(), java.util.Map.of(), java.util.List.of(),
                com.otectus.immersivebrewing.data.Exclusions.NONE);
        var bundle = com.otectus.immersivebrewing.network.SyncCodec.encode(
                5L, com.otectus.immersivebrewing.config.EffectivePolicy.DEFAULT, defs, 1, java.util.List.of(), false);

        int r1 = correlator.issueRequest();
        // Rejects while sync pair is half-assembled.
        assembler.acceptDefinitions(bundle.defChunks().get(0), (ep, pol, d, idx, conf, cat) -> {});
        org.junit.jupiter.api.Assertions.assertFalse(correlator.accept(
                new com.otectus.immersivebrewing.network.packet.OpenPracticeS2C(
                        5L, r1, com.otectus.immersivebrewing.session.SessionKind.BREWING, new net.minecraft.nbt.CompoundTag()),
                assembler));

        // Commit sync pair at epoch 5.
        assembler.acceptCatalog(bundle.catalogPages().get(0), (ep, pol, d, idx, conf, cat) -> {});

        // Stale (< 5) and future (> 5) epochs rejected without consuming r1.
        org.junit.jupiter.api.Assertions.assertFalse(correlator.accept(
                new com.otectus.immersivebrewing.network.packet.OpenPracticeS2C(
                        4L, r1, com.otectus.immersivebrewing.session.SessionKind.BREWING, new net.minecraft.nbt.CompoundTag()),
                assembler));
        org.junit.jupiter.api.Assertions.assertFalse(correlator.accept(
                new com.otectus.immersivebrewing.network.packet.OpenPracticeS2C(
                        6L, r1, com.otectus.immersivebrewing.session.SessionKind.BREWING, new net.minecraft.nbt.CompoundTag()),
                assembler));

        // Matching (5L, r1) accepted once; duplicate replay rejected.
        var ok1 = new com.otectus.immersivebrewing.network.packet.OpenPracticeS2C(
                5L, r1, com.otectus.immersivebrewing.session.SessionKind.BREWING, new net.minecraft.nbt.CompoundTag());
        assertTrue(correlator.accept(ok1, assembler));
        org.junit.jupiter.api.Assertions.assertFalse(correlator.accept(ok1, assembler), "duplicate reply must be ignored");

        // Superseding request invalidates earlier request ID.
        int r2 = correlator.issueRequest();
        int r3 = correlator.issueRequest();
        org.junit.jupiter.api.Assertions.assertFalse(correlator.accept(
                new com.otectus.immersivebrewing.network.packet.OpenPracticeS2C(
                        5L, r2, com.otectus.immersivebrewing.session.SessionKind.PREPARATION,
                        new net.minecraft.nbt.CompoundTag()),
                assembler));
        assertTrue(correlator.accept(
                new com.otectus.immersivebrewing.network.packet.OpenPracticeS2C(
                        5L, r3, com.otectus.immersivebrewing.session.SessionKind.PREPARATION, new net.minecraft.nbt.CompoundTag()),
                assembler));

        // Cancelled pending request rejects late reply; operator command (request == 0) accepted on matching epoch.
        int r4 = correlator.issueRequest();
        correlator.clearExpected();
        org.junit.jupiter.api.Assertions.assertFalse(correlator.accept(
                new com.otectus.immersivebrewing.network.packet.OpenPracticeS2C(
                        5L, r4, com.otectus.immersivebrewing.session.SessionKind.DISTILLATION, new net.minecraft.nbt.CompoundTag()),
                assembler));
        assertTrue(correlator.accept(
                new com.otectus.immersivebrewing.network.packet.OpenPracticeS2C(
                        5L, 0, com.otectus.immersivebrewing.session.SessionKind.DISTILLATION, new net.minecraft.nbt.CompoundTag()),
                assembler));
    }

    @Test
    void practicePayloadValidatorRejectsMalformedSetupsAndAcceptsAllThreeValidKinds() {
        // 1. Valid Kettle, Mortar, and Alembic payloads round-trip cleanly.
        var kSetup = new com.otectus.immersivebrewing.workshop.KettleProcess.Setup(
                com.otectus.immersivebrewing.workshop.ReactionFamilyDefinition.GENERIC,
                0.45, 0.65, 0.30, 0.80, 1.0, 9.0, 3.0, new double[] {0.04, 0.08}, new double[] {0.20, 0.35},
                "immersive_brewing:light_foam", 1);
        var kTag = new net.minecraft.nbt.CompoundTag();
        kTag.put("setup", kSetup.save());
        kTag.putInt("servings", 3);
        var doses = new net.minecraft.nbt.ListTag();
        doses.add(net.minecraft.nbt.StringTag.valueOf("minecraft:nether_wart"));
        doses.add(net.minecraft.nbt.StringTag.valueOf("minecraft:sugar"));
        kTag.put("doseItems", doses);
        kTag.putIntArray("stageColors", new int[] {0x385DC6, 0x385DC6, 0x7CAFC6});
        var vKettle = com.otectus.immersivebrewing.client.workshop.PracticeBench.validatePayload(
                com.otectus.immersivebrewing.session.SessionKind.BREWING, kTag);
        assertEquals(3, vKettle.kettleServings());
        assertEquals(2, vKettle.kettle().steps());

        var mSetup = new com.otectus.immersivebrewing.workshop.MortarProcess.Setup(
                com.otectus.immersivebrewing.minigame.preparation.PreparationMode.CRYSTALLINE,
                1, 0.60, 0.78, 0.86, 0.25, 0.70, 1.0, "immersive_brewing:sugar", 1);
        var mTag = new net.minecraft.nbt.CompoundTag();
        mTag.put("setup", mSetup.save());
        var vMortar = com.otectus.immersivebrewing.client.workshop.PracticeBench.validatePayload(
                com.otectus.immersivebrewing.session.SessionKind.PREPARATION, mTag);
        assertEquals(1, vMortar.mortar().units());

        var aSetup = new com.otectus.immersivebrewing.workshop.AlembicProcess.Setup(1, 3, 2, 70, 50, 250);
        var aTag = new net.minecraft.nbt.CompoundTag();
        aTag.put("setup", aSetup.save());
        var vAlembic = com.otectus.immersivebrewing.client.workshop.PracticeBench.validatePayload(
                com.otectus.immersivebrewing.session.SessionKind.DISTILLATION, aTag);
        assertEquals(2, vAlembic.alembic().yield());

        // 2. Empty NBT (including Alembic!) must be rejected rather than manufacturing a 0-yield setup.
        for (var kind : com.otectus.immersivebrewing.session.SessionKind.values()) {
            org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                    () -> com.otectus.immersivebrewing.client.workshop.PracticeBench.validatePayload(kind, new net.minecraft.nbt.CompoundTag()),
                    kind + " must reject missing setup compound");
        }

        // 3. Kettle: 0 steps, NaN thermal parameter, bad servings, and mismatched doseItems count rejected.
        var emptySteps = kTag.copy();
        emptySteps.getCompound("setup").put("cooling", new net.minecraft.nbt.ListTag());
        emptySteps.getCompound("setup").put("kick", new net.minecraft.nbt.ListTag());
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> com.otectus.immersivebrewing.client.workshop.PracticeBench.validatePayload(
                        com.otectus.immersivebrewing.session.SessionKind.BREWING, emptySteps));

        var nanHeat = kTag.copy();
        nanHeat.getCompound("setup").putDouble("idealLow", Double.NaN);
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> com.otectus.immersivebrewing.client.workshop.PracticeBench.validatePayload(
                        com.otectus.immersivebrewing.session.SessionKind.BREWING, nanHeat));

        var badDoses = kTag.copy();
        badDoses.getList("doseItems", net.minecraft.nbt.Tag.TAG_STRING).remove(0);
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> com.otectus.immersivebrewing.client.workshop.PracticeBench.validatePayload(
                        com.otectus.immersivebrewing.session.SessionKind.BREWING, badDoses));

        // 4. Mortar: 0 operations mask and out-of-range units rejected.
        var badOps = mTag.copy();
        badOps.getCompound("setup").putInt("operations", 0);
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> com.otectus.immersivebrewing.client.workshop.PracticeBench.validatePayload(
                        com.otectus.immersivebrewing.session.SessionKind.PREPARATION, badOps));

        // 5. Alembic: 0 yield and inverted heads/tails fractions rejected.
        var zeroYield = aTag.copy();
        zeroYield.getCompound("setup").putInt("yield", 0);
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> com.otectus.immersivebrewing.client.workshop.PracticeBench.validatePayload(
                        com.otectus.immersivebrewing.session.SessionKind.DISTILLATION, zeroYield));

        var invertedFractions = aTag.copy();
        invertedFractions.getCompound("setup").putDouble("headsEnd", 0.80);
        invertedFractions.getCompound("setup").putDouble("tailsStart", 0.30);
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> com.otectus.immersivebrewing.client.workshop.PracticeBench.validatePayload(
                        com.otectus.immersivebrewing.session.SessionKind.DISTILLATION, invertedFractions));
    }

    @Test
    void productiveAndPracticeScoringAgreeUnderNonDefaultWorkshopTuning() {
        var assist = new com.otectus.immersivebrewing.workshop.WorkshopTuning.Assist(1.25, 1.15);
        // Kettle under custom budget, band, rest, and assist tuning:
        var spec = new com.otectus.immersivebrewing.workshop.WorkshopProfiles.BrewingSpec(
                com.otectus.immersivebrewing.workshop.ReactionFamilyDefinition.ofPreset(
                        com.otectus.immersivebrewing.workshop.ReactionFamily.DENSE_SEDIMENT),
                0.50, 0.64, 0.38, 0.78, 1.0, 10.0, 4.0);
        var kParams = new com.otectus.immersivebrewing.workshop.WorkshopTuning.KettleParams(true, 18, 1.1, 1.2, 1.15, 0.14, 0.28, 0.45);
        var prodKettleSetup = com.otectus.immersivebrewing.workshop.WorkshopTuning.kettleSetup(
                spec, new double[] {0.05, 0.07}, new double[] {0.30, 0.40}, "test:tuned", 2, kParams, assist);
        var kPayload = new net.minecraft.nbt.CompoundTag();
        kPayload.put("setup", prodKettleSetup.save());
        kPayload.putInt("servings", 3);
        var pracKettleSetup = com.otectus.immersivebrewing.client.workshop.PracticeBench
                .validatePayload(com.otectus.immersivebrewing.session.SessionKind.BREWING, kPayload).kettle();

        var prodK = com.otectus.immersivebrewing.workshop.KettleProcess.begin(prodKettleSetup, new int[] {0, 1, 2}, null);
        var pracK = com.otectus.immersivebrewing.workshop.KettleProcess.begin(pracKettleSetup, new int[] {0, 1, 2}, null);
        for (int i = 0; i < 3; i++) {
            prodK.pour(i);
            pracK.pour(i);
        }
        int targetBurner = (int) Math.round((prodKettleSetup.idealLow() + prodKettleSetup.idealHigh()) * 0.5 * com.otectus.immersivebrewing.workshop.KettleProcess.BURNER_STEPS);
        for (int t = 0; t < 2400 && !prodK.readyToFinalize(); t++) {
            int b = prodK.stage() == com.otectus.immersivebrewing.workshop.KettleProcess.Stage.RESTING ? 0 : targetBurner;
            prodK.setBurner(b);
            pracK.setBurner(b);
            if (prodK.doseProblem(prodK.doses()) == null && prodK.temperature() >= prodKettleSetup.workLow()) {
                prodK.dose(prodK.doses());
                pracK.dose(pracK.doses());
            }
            double stir = prodK.stage() == com.otectus.immersivebrewing.workshop.KettleProcess.Stage.REACTING ? 0.65 : 0.0;
            prodK.tick(stir, 0.55, 1.0);
            pracK.tick(stir, 0.55, 1.0);
            assertEquals(prodK.stage(), pracK.stage());
            assertEquals(prodK.cueKey(), pracK.cueKey());
        }
        assertTrue(prodK.readyToFinalize() && pracK.readyToFinalize());
        assertEquals(prodK.finalizeControl(), pracK.finalizeControl());

        // Mortar under custom work and penalty multipliers + assist:
        var prep = new com.otectus.immersivebrewing.workshop.WorkshopProfiles.Resolved<>(
                new com.otectus.immersivebrewing.workshop.WorkshopProfile.Preparation(
                        com.otectus.immersivebrewing.minigame.preparation.PreparationMode.FIBROUS,
                        java.util.List.of("press", "grind", "fold"), 1.0, 0.05, 0.25, 0.65, 0.55, 0.75, 0.85),
                "test:fibrous", false);
        var prodMortarSetup = com.otectus.immersivebrewing.workshop.WorkshopTuning.mortarSetup(
                prep, 1, 2, new com.otectus.immersivebrewing.workshop.WorkshopTuning.MortarParams(1.3, 1.4), assist);
        var mPayload = new net.minecraft.nbt.CompoundTag();
        mPayload.put("setup", prodMortarSetup.save());
        var pracMortarSetup = com.otectus.immersivebrewing.client.workshop.PracticeBench
                .validatePayload(com.otectus.immersivebrewing.session.SessionKind.PREPARATION, mPayload).mortar();
        var prodM = com.otectus.immersivebrewing.workshop.MortarProcess.begin(prodMortarSetup, null);
        var pracM = com.otectus.immersivebrewing.workshop.MortarProcess.begin(pracMortarSetup, null);
        for (int t = 1; t <= 160; t++) {
            if (t % 25 == 0) {
                prodM.fold(3.0);
                pracM.fold(3.0);
            } else {
                double u = Math.cos(t * 0.4) * 0.5, v = Math.sin(t * 0.4) * 0.5;
                prodM.grind(1.1, u, v, com.otectus.immersivebrewing.workshop.Effort.NORMAL.value);
                pracM.grind(1.1, u, v, com.otectus.immersivebrewing.workshop.Effort.NORMAL.value);
            }
            prodM.tick();
            pracM.tick();
        }
        assertEquals(prodM.evaluate().extraction(), pracM.evaluate().extraction());
        assertEquals(prodM.tipKey(), pracM.tipKey());
    }

    @Test
    void drinkEatRatioScalingComposesWithEventAndSizeModifiers() {
        // Ungraded or unchanged duration returns exact input ratio.
        assertEquals(0.75F, com.otectus.immersivebrewing.client.ClientDrinkTiming.computeAdjustedEatRatio(0.75F, 32, 32), 1e-6F);
        // Graded Q=100 fast drink (28 ticks instead of 32): at start (remaining=28), vanilla ratio 28/32 scales to 1.0.
        assertEquals(1.0F, com.otectus.immersivebrewing.client.ClientDrinkTiming.computeAdjustedEatRatio(28F / 32F, 32, 28), 1e-6F);
        assertEquals(0.5F, com.otectus.immersivebrewing.client.ClientDrinkTiming.computeAdjustedEatRatio(14F / 32F, 32, 28), 1e-6F);
        // Composed with Gulliver Unbound 0.5x tiny player (useItemRemaining scaled 28->14, getUseDuration redirected 32->16):
        float gulliverTinyStart = 14F / 16F;
        assertEquals(1.0F, com.otectus.immersivebrewing.client.ClientDrinkTiming.computeAdjustedEatRatio(gulliverTinyStart, 32, 28), 1e-6F);
        assertEquals(0.5F, com.otectus.immersivebrewing.client.ClientDrinkTiming.computeAdjustedEatRatio(7F / 16F, 32, 28), 1e-6F);
        // Clamped safely in [0, 1] even if upstream integer rounding overshoots slightly.
        assertEquals(1.0F, com.otectus.immersivebrewing.client.ClientDrinkTiming.computeAdjustedEatRatio(0.95F, 32, 28), 1e-6F);
    }
}
