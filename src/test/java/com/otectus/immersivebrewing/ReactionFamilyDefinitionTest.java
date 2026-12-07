package com.otectus.immersivebrewing;

import com.google.gson.JsonParser;
import com.google.gson.JsonParseException;
import com.otectus.immersivebrewing.workshop.KettleProcess;
import com.otectus.immersivebrewing.workshop.ReactionFamily;
import com.otectus.immersivebrewing.workshop.ReactionFamilyDefinition;
import com.otectus.immersivebrewing.workshop.ToolTrack;
import com.otectus.immersivebrewing.workshop.WorkshopParts;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Deterministic tests for custom server-data {@link ReactionFamilyDefinition}: JSON schema validation, built-in curve
 * parity, distinct simulation behavior under identical paddle input, bounded settling/completion across extremes, and
 * snapshotted NBT persistence across restarts and edits.
 */
class ReactionFamilyDefinitionTest {
    private static ReactionFamilyDefinition parse(ResourceLocation id, String json) {
        return ReactionFamilyDefinition.parse(id, JsonParser.parseString(json).getAsJsonObject(), new ArrayList<>());
    }

    private static double simulateFixedInput(ReactionFamilyDefinition family, double speedPx, boolean deep) {
        KettleProcess.Setup setup = new KettleProcess.Setup(
                family,
                family.idealLow(),
                family.idealHigh(),
                Math.max(0.20, family.idealLow() - 0.12),
                Math.min(0.95, family.idealHigh() + 0.14),
                1.0,
                9.0,
                family.defaultRestSeconds(),
                new double[] {0.06},
                new double[] {family.doseKick()},
                "test:" + family.id().getPath(),
                1);
        KettleProcess p = KettleProcess.begin(setup, new int[] {0, 1}, UUID.randomUUID());
        for (int i = 0; i < p.portions(); i++) p.pour(i);
        ToolTrack track = new ToolTrack(WorkshopParts.KETTLE_HX, WorkshopParts.KETTLE_HZ);
        int burnerTarget = (int) Math.round((setup.idealLow() + setup.idealHigh()) / 2 * KettleProcess.BURNER_STEPS);
        double angle = 0;
        for (int tick = 1; tick <= 2400; tick++) {
            KettleProcess.Stage stage = p.stage();
            p.setBurner(stage == KettleProcess.Stage.RESTING ? 0 : burnerTarget);
            if ((stage == KettleProcess.Stage.HEATING || stage == KettleProcess.Stage.WAITING_DOSE)
                    && p.temperature() >= setup.workLow()) {
                p.dose(p.doses());
            }
            boolean stir = stage == KettleProcess.Stage.REACTING && speedPx > 0.01;
            if (stir) {
                double radiusPx = 3.0;
                angle += speedPx * 0.05 / radiusPx;
                track.sample(Math.cos(angle) * radiusPx / WorkshopParts.KETTLE_HX,
                        Math.sin(angle) * radiusPx / WorkshopParts.KETTLE_HZ, true, deep, tick);
            }
            p.tick(stir ? track.take(tick) : 0.0, track.broadness(), track.depth());
            if (p.readyToFinalize()) return p.computeControl() + p.incorporation() * 1e-3;
        }
        return -1;
    }

    @Test
    void identicalPaddleInputProducesDifferentBehaviorAcrossTwoCustomFamilies() {
        ReactionFamilyDefinition delicateSurface = parse(
                ResourceLocation.fromNamespaceAndPath("pack", "delicate_surface"),
                """
                {
                  "schema_version": 1,
                  "preset": "delicate_shimmer",
                  "visual_preset": "floating_motes",
                  "accent": "#8FD8E8",
                  "display_name": "Delicate Surface",
                  "cue": "Skim lightly across the top without pressing deep.",
                  "temperature": { "ideal": [0.44, 0.62] },
                  "dose_kick": 0.18,
                  "agitation": {
                    "calm_ceiling": 0.34,
                    "overstir_gain": 1.45,
                    "minimum_circulation": 0.0,
                    "still_gain": 0.0,
                    "incorporation_rate": 0.55,
                    "posture": "surface",
                    "posture_weight": 0.78
                  },
                  "settling": { "rest_decay": 0.25, "rest_seconds": 3.5 }
                }
                """);

        ReactionFamilyDefinition sluggishBottom = parse(
                ResourceLocation.fromNamespaceAndPath("pack", "sluggish_bottom"),
                """
                {
                  "schema_version": 1,
                  "preset": "dense_sediment",
                  "visual_preset": "dense_sediment",
                  "accent": "#9A6F3B",
                  "display_name": "Sluggish Bottom",
                  "cue": "Sweep firmly along the base to suspend grains.",
                  "temperature": { "ideal": [0.44, 0.62] },
                  "dose_kick": 0.36,
                  "agitation": {
                    "calm_ceiling": 0.72,
                    "overstir_gain": 0.55,
                    "minimum_circulation": 0.38,
                    "still_gain": 0.35,
                    "incorporation_rate": 0.45,
                    "posture": "bottom",
                    "posture_weight": 0.80
                  },
                  "settling": { "rest_decay": 0.30, "rest_seconds": 3.5 }
                }
                """);

        // Feed the exact same bottom-sweeping paddle speed & posture to both families.
        double fastSpeed = 16.0;
        double surfaceScore = simulateFixedInput(delicateSurface, fastSpeed, true);
        double bottomScore = simulateFixedInput(sluggishBottom, fastSpeed, true);
        assertTrue(surfaceScore > 0 && bottomScore > 0, "both families must finish under valid inputs");
        assertTrue(bottomScore - surfaceScore >= 12.0,
                "expected clear divergence for identical bottom-sweep paddle input: bottom=" + bottomScore + ", surface=" + surfaceScore);

        // Now reverse posture to surface skimming at a gentle speed: the surface family beats the bottom family.
        double gentleSpeed = 9.0;
        double surfaceGentle = simulateFixedInput(delicateSurface, gentleSpeed, false);
        double bottomGentle = simulateFixedInput(sluggishBottom, gentleSpeed, false);
        assertTrue(surfaceGentle - bottomGentle >= 8.0,
                "expected surface skimming to favour delicate_surface: surfaceGentle=" + surfaceGentle + ", bottomGentle=" + bottomGentle);
    }

    @Test
    void boundaryCustomDefinitionsAlwaysSettleAndComplete() {
        List<ReactionFamilyDefinition> extremes = List.of(
                // Minimal calm_ceiling + high overstir + slow rest decay + longest rest.
                parse(ResourceLocation.fromNamespaceAndPath("pack", "fragile_max"), """
                        {
                          "schema_version": 1,
                          "preset": "light_foam",
                          "temperature": { "ideal": [0.35, 0.50] },
                          "dose_kick": 0.85,
                          "agitation": {
                            "calm_ceiling": 0.15,
                            "overstir_gain": 2.0,
                            "minimum_circulation": 0.0,
                            "still_gain": 0.0,
                            "incorporation_rate": 0.08,
                            "posture": "surface",
                            "posture_weight": 0.85
                          },
                          "heat_response": { "onset": 0.55, "growth": 1.5, "decay": 0.15 },
                          "settling": { "rest_decay": 0.08, "rest_seconds": 10.0 }
                        }
                        """),
                // High minimum_circulation + still_gain + hot ideal band + high bottom posture.
                parse(ResourceLocation.fromNamespaceAndPath("pack", "needy_min_circ"), """
                        {
                          "schema_version": 1,
                          "preset": "magma_streaks",
                          "temperature": { "ideal": [0.74, 0.88] },
                          "dose_kick": 0.60,
                          "agitation": {
                            "calm_ceiling": 0.53,
                            "overstir_gain": 0.40,
                            "minimum_circulation": 0.45,
                            "still_gain": 0.40,
                            "incorporation_rate": 1.50,
                            "posture": "bottom",
                            "posture_weight": 0.85
                          },
                          "heat_response": { "onset": 0.86, "growth": 0.8, "decay": 0.20 },
                          "settling": { "rest_decay": 0.08, "rest_seconds": 8.0 }
                        }
                        """)
        );

        for (ReactionFamilyDefinition def : extremes) {
            KettleProcess.Setup setup = new KettleProcess.Setup(
                    def, def.idealLow(), def.idealHigh(),
                    Math.max(0.20, def.idealLow() - 0.12), Math.min(0.95, def.idealHigh() + 0.07),
                    1.0, 9.0, def.defaultRestSeconds(), new double[] {0.04}, new double[] {def.doseKick()}, "test:extreme", 1);
            KettleProcess p = KettleProcess.begin(setup, new int[] {0, 1}, UUID.randomUUID());
            for (int i = 0; i < p.portions(); i++) p.pour(i);
            ToolTrack track = new ToolTrack(WorkshopParts.KETTLE_HX, WorkshopParts.KETTLE_HZ);
            int targetBurner = (int) Math.round((setup.idealLow() + setup.idealHigh()) / 2 * KettleProcess.BURNER_STEPS);
            double speed = def.comfortableSpeed();
            boolean deep = def.posture() > 0;
            double angle = 0;
            boolean done = false;
            for (int tick = 1; tick <= 4800; tick++) {
                KettleProcess.Stage stage = p.stage();
                p.setBurner(stage == KettleProcess.Stage.RESTING ? 0 : targetBurner);
                if (stage == KettleProcess.Stage.HEATING && p.temperature() >= setup.workLow()) p.dose(0);
                boolean stir = stage == KettleProcess.Stage.REACTING && speed > 0.5;
                if (stir) {
                    angle += speed * 0.05 / 3.0;
                    track.sample(Math.cos(angle) * 3.0 / WorkshopParts.KETTLE_HX,
                            Math.sin(angle) * 3.0 / WorkshopParts.KETTLE_HZ, true, deep, tick);
                }
                p.tick(stir ? track.take(tick) : 0.0, track.broadness(), track.depth());
                if (p.readyToFinalize()) {
                    done = true;
                    break;
                }
            }
            assertTrue(done, "extreme valid family " + def.id() + " failed to settle and finish");
        }
    }

    @Test
    void builtInDefinitionsPreserveLegacyCurvesAndValidationRejectsInvalidSpecs() {
        for (ReactionFamily f : ReactionFamily.values()) {
            ReactionFamilyDefinition def = ReactionFamilyDefinition.ofPreset(f);
            assertTrue(def.isUnmodifiedBuiltIn());
            for (double v : new double[] {0.0, 0.25, 0.55, 0.9}) {
                for (double d : new double[] {0.0, 0.5, 1.0}) {
                    assertEquals(f.mixRate(v, 0.6, 0.4, 0.8, 0.25, true, d),
                            def.mixRate(v, 0.6, 0.4, 0.8, 0.25, true, d), 1e-12);
                }
                assertEquals(f.heatRate(0.9, 0.2), def.heatRate(0.9, 0.2), 1e-12);
            }
        }

        // Invalid minimum_circulation >= calm_ceiling - 0.08
        assertThrows(JsonParseException.class, () -> parse(ResourceLocation.fromNamespaceAndPath("pack", "bad_deadlock"), """
                {
                  "schema_version": 1,
                  "agitation": { "calm_ceiling": 0.30, "minimum_circulation": 0.26 }
                }
                """));

        // Invalid settling rest_decay < 0.08
        assertThrows(JsonParseException.class, () -> parse(ResourceLocation.fromNamespaceAndPath("pack", "bad_decay"), """
                {
                  "schema_version": 1,
                  "settling": { "rest_decay": 0.01 }
                }
                """));

        // Unknown schema version
        assertThrows(JsonParseException.class, () -> parse(ResourceLocation.fromNamespaceAndPath("pack", "bad_schema"), """
                { "schema_version": 99 }
                """));
    }

    @Test
    void kettleProcessSnapshotsCustomFamilyRulesIntoNbt() {
        ReactionFamilyDefinition custom = parse(ResourceLocation.fromNamespaceAndPath("pack", "amber_swirl"), """
                {
                  "schema_version": 1,
                  "preset": "magma_streaks",
                  "visual_preset": "aligning_glints",
                  "accent": "#E6A142",
                  "display_name": "Amber Swirl",
                  "cue": "Keep slow deep sweeps along the warm rim.",
                  "temperature": { "ideal": [0.50, 0.68] },
                  "dose_kick": 0.27,
                  "agitation": { "calm_ceiling": 0.46, "posture": "bottom", "posture_weight": 0.65 },
                  "settling": { "rest_decay": 0.28, "rest_seconds": 4.2 }
                }
                """);
        KettleProcess.Setup setup = new KettleProcess.Setup(custom, 0.50, 0.68, 0.38, 0.82, 1.1, 10.0, 4.2,
                new double[] {0.05}, new double[] {0.27}, "pack:amber", 3);
        KettleProcess p = KettleProcess.begin(setup, new int[] {0, 1}, UUID.randomUUID());
        CompoundTag saved = p.save();
        // Reload with empty BrewingDefinitions.server() — must not need pack JSON present to recover snapshot!
        KettleProcess restored = KettleProcess.load(saved);
        assertEquals(custom, restored.setup().familyDef());
        assertEquals(custom.id(), restored.setup().familyId());
        assertEquals("Amber Swirl", restored.setup().familyDef().titleFallback());
        assertEquals("Keep slow deep sweeps along the warm rim.", restored.setup().familyDef().cueFallback());
        assertEquals(0xE6A142, restored.setup().familyDef().accentColor());
    }
}
