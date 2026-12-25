package com.otectus.immersivebrewing;

import com.otectus.immersivebrewing.minigame.preparation.PreparationMode;
import com.otectus.immersivebrewing.workshop.AlembicProcess;
import com.otectus.immersivebrewing.workshop.Effort;
import com.otectus.immersivebrewing.workshop.KettleProcess;
import com.otectus.immersivebrewing.workshop.MortarProcess;
import com.otectus.immersivebrewing.workshop.ReactionFamily;
import com.otectus.immersivebrewing.workshop.ReactionFamilyDefinition;
import com.otectus.immersivebrewing.workshop.ToolTrack;
import com.otectus.immersivebrewing.workshop.WorkshopParts;
import com.otectus.immersivebrewing.workshop.WorkshopProfile;
import com.otectus.immersivebrewing.workshop.WorkshopProfiles;
import com.otectus.immersivebrewing.workshop.WorkshopTuning;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Deterministic domain tests for the hands-on workshop (handoff 21): bounded work from tool contact, no farming from
 * stationary, repeated, teleporting or bursty input, packet-rate independence, reachable completion for every reaction
 * family, and save/load preserving every cumulative value.
 */
class WorkshopProcessTest {
    private static KettleProcess.Setup setup(ReactionFamily family, int steps) {
        double[] cooling = new double[steps];
        double[] kick = new double[steps];
        for (int i = 0; i < steps; i++) {
            cooling[i] = 0.06;
            kick[i] = family.kick;
        }
        return new KettleProcess.Setup(family, family.idealLow, family.idealHigh, Math.max(0.2, family.idealLow - 0.12),
                Math.min(0.95, family.idealHigh + 0.14), 1.0, 9, family == ReactionFamily.DENSE_SEDIMENT ? 4 : 3, cooling, kick, "test", 1);
    }

    /** A tender that heats to the centre of the band, doses when allowed, stirs at the family's comfortable speed and rests. */
    private static final class Tender {
        final KettleProcess p;
        final ToolTrack track = new ToolTrack(WorkshopParts.KETTLE_HX, WorkshopParts.KETTLE_HZ);
        final double speedPx;
        final boolean stirs;
        final int samplesEvery;
        long tick;
        double angle;

        Tender(KettleProcess p, double speedPx, boolean stirs, int samplesEvery) {
            this.p = p;
            this.speedPx = speedPx;
            this.stirs = stirs;
            this.samplesEvery = samplesEvery;
        }

        /** Runs until the batch is ready to commit or {@code maxSeconds} pass; returns the simulated seconds. */
        double run(double maxSeconds) {
            for (int i = 0; i < p.portions(); i++) p.pour(i);
            int target = (int) Math.round((p.setup().idealLow() + p.setup().idealHigh()) / 2 * KettleProcess.BURNER_STEPS);
            while (tick < maxSeconds * 20) {
                tick++;
                KettleProcess.Stage stage = p.stage();
                if (stage == KettleProcess.Stage.RESTING) p.setBurner(0);
                else p.setBurner(target);
                if ((stage == KettleProcess.Stage.HEATING || stage == KettleProcess.Stage.WAITING_DOSE)
                        && p.temperature() >= p.setup().workLow()) p.dose(p.doses());
                boolean stir = stirs && stage == KettleProcess.Stage.REACTING && (p.undissolved() > 0.02 || p.mixTrouble() > 0.15);
                if (stir && tick % samplesEvery == 0) {
                    // Circular motion at the requested speed around the vessel centre; one sample per samplesEvery ticks.
                    // A competent hand follows the family's posture cue (version 2 rules read it).
                    double radiusPx = 3.0;
                    angle += speedPx * 0.05 * samplesEvery / radiusPx;
                    track.sample(Math.cos(angle) * radiusPx / WorkshopParts.KETTLE_HX, Math.sin(angle) * radiusPx / WorkshopParts.KETTLE_HZ, true,
                            p.setup().family().posture() > 0, tick);
                }
                double px = stir ? track.take(tick) : 0;
                p.tick(px, track.broadness(), track.depth());
                if (p.readyToFinalize()) return tick / 20.0;
            }
            return -1;
        }
    }

    private static double comfortableSpeed(ReactionFamily f) {
        return switch (f) {
            case LIGHT_FOAM, DELICATE_SHIMMER, SUSPENDED_BUBBLES, FLOATING_MOTES -> 10;
            case MAGMA_STREAKS -> 14;
            default -> 16;
        };
    }

    @Test
    void everyFamilyCompletesWithCompetentHandling() {
        for (ReactionFamily f : ReactionFamily.values()) {
            KettleProcess p = KettleProcess.begin(setup(f, 2), new int[] {0, 1, 2}, UUID.randomUUID());
            double seconds = new Tender(p, comfortableSpeed(f), true, 1).run(120);
            assertTrue(seconds > 0, f + " never became ready");
            assertTrue(seconds < 75, f + " took " + seconds + " s");
            int c = p.computeControl();
            assertTrue(c >= 80, f + " competent control was only " + c);
        }
    }

    @Test
    void everyFamilyCompletesWithoutAnyStirring() {
        // Stirring is never mandatory: dissolution also proceeds by convection, and every family settles at rest.
        for (ReactionFamily f : ReactionFamily.values()) {
            KettleProcess p = KettleProcess.begin(setup(f, 2), new int[] {0}, UUID.randomUUID());
            double seconds = new Tender(p, 0, false, 1).run(300);
            assertTrue(seconds > 0, f + " deadlocked without stirring");
        }
    }

    @Test
    void sampleRateDoesNotChangeTheOutcome() {
        for (ReactionFamily f : new ReactionFamily[] {ReactionFamily.GENERIC, ReactionFamily.DENSE_SEDIMENT, ReactionFamily.LIGHT_FOAM}) {
            KettleProcess fast = KettleProcess.begin(setup(f, 2), new int[] {0, 1}, null);
            KettleProcess slow = KettleProcess.begin(setup(f, 2), new int[] {0, 1}, null);
            double a = new Tender(fast, comfortableSpeed(f), true, 1).run(120);
            double b = new Tender(slow, comfortableSpeed(f), true, 2).run(120);
            assertTrue(a > 0 && b > 0);
            assertTrue(Math.abs(fast.computeControl() - slow.computeControl()) <= 4,
                    f + ": 20 Hz " + fast.computeControl() + " vs 10 Hz " + slow.computeControl());
            assertTrue(Math.abs(a - b) < 6, f + ": " + a + " s vs " + b + " s");
        }
    }

    @Test
    void stationaryRepeatedAndTeleportingInputEarnsNothing() {
        ToolTrack t = new ToolTrack(5, 4);
        for (int i = 0; i < 40; i++) t.sample(0.3, 0.2, true, i);
        double total = 0;
        for (int i = 0; i < 40; i++) total += t.take(i);
        assertEquals(0, total, 1e-9, "a stationary tool did work");

        ToolTrack jump = new ToolTrack(5, 4);
        jump.sample(-1, 0, true, 0);
        jump.sample(1, 0, true, 1); // opposite edges in one step: 10 px
        assertEquals(0, jump.take(1), 1e-9, "a teleport was credited");
        assertEquals(1, jump.teleports());

        ToolTrack air = new ToolTrack(5, 4);
        for (int i = 0; i < 20; i++) air.sample(Math.cos(i), Math.sin(i), false, i);
        double airWork = 0;
        for (int i = 0; i < 20; i++) airWork += air.take(i);
        assertEquals(0, airWork, 1e-9, "motion through the air did work");
    }

    @Test
    void burstsCanNotBuyMoreThanTheStepCap() {
        ToolTrack t = new ToolTrack(5, 4);
        t.sample(0, 0, true, 0);
        // Twenty packets inside one server step, each a believable move.
        double x = 0;
        for (int i = 0; i < 20; i++) {
            x = x > 0 ? -0.6 : 0.6;
            t.sample(x, 0, true, 1);
        }
        assertTrue(t.take(1) <= ToolTrack.MAX_STEP_PX + 1e-9);
        double rest = 0;
        for (int i = 2; i < 30; i++) rest += t.take(i);
        assertTrue(rest <= ToolTrack.MAX_BANK_PX + 1e-9, "banked " + rest);
        // After a long gap the next point starts afresh.
        t.sample(1, 0, true, 100);
        assertEquals(0, t.take(100), 1e-9);
    }

    @Test
    void stirringAfterTheTreatmentCanNotFarmQuality() {
        KettleProcess p = KettleProcess.begin(setup(ReactionFamily.GENERIC, 1), new int[] {0}, null);
        new Tender(p, 16, true, 1).run(120);
        int before = p.computeControl();
        ToolTrack t = new ToolTrack(5, 4);
        for (int i = 0; i < 400; i++) {
            t.sample(Math.cos(i * 0.3) * 0.6, Math.sin(i * 0.3) * 0.6, true, 10000 + i);
            p.tick(t.take(10000 + i), t.broadness());
        }
        assertEquals(before, p.computeControl(), "stirring a finished treatment changed the score");
    }

    @Test
    void savingPreservesEveryCumulativeValue() {
        KettleProcess p = KettleProcess.begin(setup(ReactionFamily.MAGMA_STREAKS, 3), new int[] {0, 2, 4}, UUID.randomUUID());
        Tender tender = new Tender(p, 14, true, 1);
        for (int i = 0; i < p.portions(); i++) p.pour(i);
        p.setBurner(5);
        for (int i = 0; i < 200; i++) {
            if (p.doseProblem(p.doses()) == null && p.temperature() > p.setup().workLow()) p.dose(p.doses());
            p.tick(i % 2 == 0 ? 0.8 : 0, 0.5);
        }
        CompoundTag saved = p.save();
        KettleProcess copy = KettleProcess.load(saved);
        assertEquals(saved, copy.save(), "a save/load round trip changed the process");
        assertEquals(p.computeControl(), copy.computeControl());
        assertEquals(p.doses(), copy.doses());
        assertTrue(tender.p == p);
    }

    @Test
    void mortarReachesTheEndpointAndOverworkLowersIt() {
        for (PreparationMode mode : PreparationMode.values()) {
            MortarProcess m = MortarProcess.begin(new MortarProcess.Setup(mode, 1, 0.6, 0.78, 0.86, 0.25, 0.7, 1.0, "test", 1), null);
            int seconds = workUntilReady(m, Effort.NORMAL);
            assertTrue(seconds > 0, mode + " never became ready");
            assertTrue(seconds <= 20, mode + " took " + seconds + " s for one unit");
            int best = m.evaluate().extraction();
            assertTrue(best >= 85, mode + " careful extraction only " + best);
            // Indefinite grinding past the endpoint is never rewarded.
            for (int i = 0; i < 400; i++) m.grind(2.0, Math.cos(i * 0.4) * 0.7, Math.sin(i * 0.4) * 0.7, Effort.NORMAL.value);
            assertTrue(m.evaluate().extraction() < best, mode + " overwork did not lower extraction");
        }
    }

    @Test
    void fourUnitsShareTheWorkWithoutFourRepeats() {
        MortarProcess one = MortarProcess.begin(new MortarProcess.Setup(PreparationMode.CRYSTALLINE, 1, 0.6, 0.78, 0.86, 0.25, 0.7, 1.0, "t", 1), null);
        MortarProcess four = MortarProcess.begin(new MortarProcess.Setup(PreparationMode.CRYSTALLINE, 4, 0.6, 0.78, 0.86, 0.25, 0.7, 1.0, "t", 1), null);
        int a = workUntilReady(one, Effort.NORMAL);
        int b = workUntilReady(four, Effort.NORMAL);
        assertTrue(a > 0 && b > 0);
        assertTrue(b < a * 2.2 && b > a, "one unit " + a + " s, four units " + b + " s");
    }

    @Test
    void everyEffortCanReachTheSameCeiling() {
        // Accessibility presets change how input is expressed, never the attainable result.
        int gentle = bestExtraction(Effort.GENTLE), normal = bestExtraction(Effort.NORMAL);
        assertTrue(gentle >= 85 && normal >= 85, "gentle " + gentle + ", normal " + normal);
    }

    private static int bestExtraction(Effort effort) {
        MortarProcess m = MortarProcess.begin(new MortarProcess.Setup(PreparationMode.FIBROUS, 2, 0.55, 0.75, 0.85, 0.2, 0.7, 1.0, "t", 1), null);
        return workUntilReady(m, effort) > 0 ? m.evaluate().extraction() : 0;
    }

    /** A keyboard-like routine: presses and short arcs over each zone in turn, folds when uneven, stops in the band. */
    private static int workUntilReady(MortarProcess m, Effort effort) {
        double[][] zones = {{0, 0}, {0.7, 0}, {0, 0.7}, {-0.7, 0}, {0, -0.7}};
        for (int tick = 1; tick <= 20 * 60; tick++) {
            MortarProcess.Evaluation e = m.evaluate();
            if (e.processed() >= m.setup().endpointLow() + 0.03 && e.spread() <= 0.1 && e.clump() < 0.1) return tick / 20;
            if (e.spread() > 0.12 && e.processed() > 0.2 && tick % 40 == 0) {
                m.fold(3.0);
            } else {
                int zone = (tick / 30) % zones.length;
                double[] z = zones[zone];
                if (tick % 30 < 3) m.press(z[0], z[1], effort.value, tick);
                else m.grind(1.0, z[0] + Math.cos(tick * 0.5) * 0.15, z[1] + Math.sin(tick * 0.5) * 0.15, effort.value);
            }
            m.tick();
        }
        return -1;
    }

    @Test
    void alembicRewardsRoutingTheClearHeart() {
        AlembicProcess good = AlembicProcess.begin(new AlembicProcess.Setup(1, 3, 2, 70, 50, 250), null);
        AlembicProcess careless = AlembicProcess.begin(new AlembicProcess.Setup(1, 3, 2, 70, 50, 250), null);
        for (AlembicProcess p : new AlembicProcess[] {good, careless}) {
            p.setClamped(true);
            p.setBurner(3);
            p.setValve(2);
        }
        careless.setDiverter(true);
        int ticks = 0;
        while (!good.finished() && ticks < 20 * 90) {
            ticks++;
            AlembicProcess.Condensate c = good.condensate();
            good.setDiverter(c == AlembicProcess.Condensate.CLEAR);
            good.tick();
            careless.tick();
        }
        assertTrue(good.finished(), "the run never finished");
        assertTrue(ticks / 20 <= 40, "a purification took " + ticks / 20 + " s");
        assertTrue(good.distillation() >= 80, "competent routing only " + good.distillation());
        assertTrue(careless.distillation() < good.distillation(), "collecting everything scored as well as routing");
    }

    @Test
    void anIdleStillWaitsWithoutPenalty() {
        AlembicProcess p = AlembicProcess.begin(new AlembicProcess.Setup(1, 3, 2, 70, 50, 250), null);
        for (int i = 0; i < 2000; i++) p.tick();
        assertTrue(p.untouched(), "an unclamped, unlit still made progress");
        assertFalse(p.finished());
        assertEquals(0, p.thermal(), 1e-9);
    }

    // ---- Phase 3: WorkshopTuning differential checks (§4.4, §9.3) ----

    @Test
    void workshopTuningKettleBudgetBandsAndRestLossMatchSpec() {
        // Nonfinite assist inputs are rejected; disabled assisted controls return 1.0/1.0.
        assertEquals(WorkshopTuning.Assist.NONE, WorkshopTuning.clampAssist(false, 1.5, 1.25, 1.5, 1.25));
        assertEquals(WorkshopTuning.Assist.NONE, WorkshopTuning.clampAssist(true, Double.NaN, Double.POSITIVE_INFINITY, 1.5, 1.25));
        var approved = WorkshopTuning.clampAssist(true, 2.0, 2.0, 1.5, 1.25);
        assertEquals(1.5, approved.time(), 1e-9);
        assertEquals(1.25, approved.band(), 1e-9);

        // 8-step recipe under 20s reaction budget hits the 3s floor -> 24 nominal seconds before help.
        var spec = new WorkshopProfiles.BrewingSpec(
                ReactionFamilyDefinition.GENERIC, 0.45, 0.65, 0.30, 0.80, 1.0, 12.0, 4.0);
        double[] cooling = new double[8], kick = new double[8];
        java.util.Arrays.fill(cooling, 0.05);
        java.util.Arrays.fill(kick, 0.15);
        var budgetParams = new WorkshopTuning.KettleParams(true, 20, 1.0, 1.5, 1.2, 0.16, 0.30, 0.5);
        var budgetSetup = WorkshopTuning.kettleSetup(spec, cooling, kick, "test:eight", 1, budgetParams, WorkshopTuning.Assist.NONE);
        assertEquals(3.0, budgetSetup.stepSeconds(), 1e-9, "3s floor wins for 20s / 8 steps");
        assertEquals(24, WorkshopTuning.nominalKettleSeconds(budgetSetup), "UI reports 24 nominal seconds");
        assertEquals(6.0, budgetSetup.restSeconds(), 1e-9, "rest scaled by 1.5x");
        // Band scaled by 1.2 around midpoint 0.55: half 0.10*1.2 = 0.12 -> [0.43, 0.67].
        assertEquals(0.43, budgetSetup.idealLow(), 1e-9);
        assertEquals(0.67, budgetSetup.idealHigh(), 1e-9);
        assertEquals(0.25, budgetSetup.workLow(), 1e-9);
        assertEquals(0.85, budgetSetup.workHigh(), 1e-9);

        // Approved time stretches the capped step after budget: 3.0 * 1.5 = 4.5s.
        var assistedSetup = WorkshopTuning.kettleSetup(spec, cooling, kick, "test:eight", 1, budgetParams, approved);
        assertEquals(4.5, assistedSetup.stepSeconds(), 1e-9);

        // Rest decay differential check (§9.3): starting near 0.80 rest progress, 20 disturbed ticks leave
        // max(0, 0.80 - restLossPerSecond) for 0.0 -> 0.80, 0.5 -> 0.30, 1.0 -> 0.0.
        for (double[] pair : new double[][] {{0.0, 0.80}, {0.5, 0.30}, {1.0, 0.0}}) {
            double loss = pair[0];
            double expectedRest = pair[1];
            var restParams = new WorkshopTuning.KettleParams(false, 90, 1.0, 1.0, 1.0, 0.12, 0.25, loss);
            var s1 = WorkshopTuning.kettleSetup(spec, new double[] {0.05}, new double[] {0.05}, "test:rest", 1,
                    new WorkshopTuning.KettleParams(false, 90, 1.0, 1.0, 1.0, 0.12, 0.25, loss), WorkshopTuning.Assist.NONE);
            // Use 5s restSeconds so 4.0s calm = exact 0.80 rest progress.
            var exactSetup = new KettleProcess.Setup(ReactionFamilyDefinition.GENERIC, 0.45, 0.65, 0.30, 0.80, 1.0,
                    3.0, 5.0, new double[] {0.05}, new double[] {0.05}, "test:rest", 1, 0.12, 0.25, loss);
            KettleProcess kp = KettleProcess.begin(exactSetup, new int[] {0}, null);
            kp.pour(0);
            kp.setBurner(4);
            for (int t = 0; t < 120; t++) kp.tick(0, 0);
            kp.dose(0);
            for (int t = 0; t < 400 && kp.stage() == KettleProcess.Stage.REACTING; t++) kp.tick(0.5, 0.6);
            assertEquals(KettleProcess.Stage.RESTING, kp.stage());
            kp.setBurner(0);
            // Calm down completely first, then accumulate rest to 0.80.
            for (int t = 0; t < 200 && kp.restProgress() < 0.80 - 1e-6; t++) kp.tick(0, 0);
            double beforeDisturb = kp.restProgress();
            assertEquals(0.80, beforeDisturb, 0.015, "reached ~0.80 rest");
            // Disturb for 20 ticks (1 second) via burner = 8.
            kp.setBurner(8);
            for (int t = 0; t < 20; t++) kp.tick(0, 0);
            assertEquals(Math.max(0.0, beforeDisturb - loss), kp.restProgress(), 0.02, "rest decay for loss=" + loss);
        }
    }

    @Test
    void workshopTuningMortarScalingAndPenaltyMultiplierMatchSpec() {
        var prep = new WorkshopProfiles.Resolved<>(
                new WorkshopProfile.Preparation(PreparationMode.CRYSTALLINE, List.of("press", "grind", "fold"),
                        1.0, 0.05, 0.40, 0.80, 0.62, 0.78, 0.82),
                "test:prep", false);
        var halfWork = WorkshopTuning.mortarSetup(prep, 1, 1, new WorkshopTuning.MortarParams(2.0, 1.0), new WorkshopTuning.Assist(1.25, 1.2));
        // workScale = 1.0 / (2.0 * 1.25) = 0.40; useful [0.40, 0.80] around 0.60 * 1.2 -> [0.36, 0.84].
        assertEquals(0.40, halfWork.workScale(), 1e-9);
        assertEquals(0.36, halfWork.usefulLow(), 1e-9);
        assertEquals(0.84, halfWork.usefulHigh(), 1e-9);

        // Penalty multiplier 0 removes the three restraint penalty terms only; 2.0 doubles them clamped [0,1].
        var noPen = WorkshopTuning.mortarSetup(prep, 1, 1, new WorkshopTuning.MortarParams(1.0, 0.0), WorkshopTuning.Assist.NONE);
        var dblPen = WorkshopTuning.mortarSetup(prep, 1, 1, new WorkshopTuning.MortarParams(1.0, 2.0), WorkshopTuning.Assist.NONE);
        MortarProcess m0 = MortarProcess.begin(noPen, null);
        MortarProcess m2 = MortarProcess.begin(dblPen, null);
        for (int t = 0; t < 220; t++) {
            m0.grind(2.0, 0, 0, Effort.FIRM.value);
            m2.grind(2.0, 0, 0, Effort.FIRM.value);
            m0.tick();
            m2.tick();
        }
        assertEquals(1.0, m0.evaluate().restraint(), 1e-9, "zero penalty removes restraint losses");
        assertTrue(m2.evaluate().restraint() < 0.8, "2x penalty reduces restraint: " + m2.evaluate().restraint());
    }

    @Test
    void workshopTuningAlembicTimeTransitionImpurityYieldAndReclaimMatchSpec() {
        var prof = new WorkshopProfiles.Resolved<>(new WorkshopProfile.Distillation(0.20, 0.78, 27.0), "test:still", false);
        var halfTime = WorkshopTuning.alembicSetup(1, 3, 2, 70, 50, 250, prof,
                new WorkshopTuning.AlembicParams(0.5, 0.05, 2.0, 1, 0.5), new WorkshopTuning.Assist(1.0, 1.25));
        assertEquals(13.5, halfTime.runSeconds(), 1e-9);
        assertEquals(1, halfTime.yield(), "maxYieldPerGroup=1 caps 3->2 to 3->1");
        assertEquals(0.05, halfTime.transitionWidth(), 1e-9);
        assertEquals(2.0, halfTime.impurityPenalty(), 1e-9);
        assertEquals(0.575, halfTime.thermalLow(), 1e-9);
        assertEquals(0.825, halfTime.thermalHigh(), 1e-9);
        assertEquals(-0.10, halfTime.coolantLow(), 1e-9);
        assertEquals(0.40, halfTime.coolantHigh(), 1e-9);

        assertEquals(2, WorkshopTuning.effectiveYield(2, 3, 5), "ceiling 5 never increases recipe yield");
        assertEquals(1, WorkshopTuning.effectiveYield(3, 2, 5), "groupSize - 1 ceiling enforced");
        assertEquals(100, WorkshopTuning.reclaimTicks(200, 0.5));
        assertEquals(400, WorkshopTuning.reclaimTicks(200, 2.0));
        assertEquals(20, WorkshopTuning.reclaimTicks(20, 0.5));
        assertEquals(1200, WorkshopTuning.reclaimTicks(1000, 2.0));

        // Transition width applies identically in heartShare and condensate.
        AlembicProcess ap = AlembicProcess.begin(halfTime, null);
        // headsEnd=0.20, tr=0.05 -> [0.15, 0.25] is CLEARING (0.5 share), [0.25, 0.73] is CLEAR (1.0).
        assertEquals(0.0, ap.heartShare(0.10, 0.14), 1e-9);
        assertEquals(0.5, ap.heartShare(0.16, 0.20), 1e-9);
        assertEquals(1.0, ap.heartShare(0.30, 0.40), 1e-9);
        assertEquals(0.5, ap.heartShare(0.74, 0.80), 1e-9);
        assertEquals(0.0, ap.heartShare(0.84, 0.90), 1e-9);
    }
}
