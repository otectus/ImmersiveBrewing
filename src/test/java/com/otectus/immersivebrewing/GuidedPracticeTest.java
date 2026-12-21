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
}
