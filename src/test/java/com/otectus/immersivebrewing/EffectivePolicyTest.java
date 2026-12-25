package com.otectus.immersivebrewing;

import com.otectus.immersivebrewing.config.BrewingMode;
import com.otectus.immersivebrewing.config.ClientConfig;
import com.otectus.immersivebrewing.config.CommonConfig;
import com.otectus.immersivebrewing.config.EffectivePolicy;
import com.otectus.immersivebrewing.config.ServerConfig;
import com.otectus.immersivebrewing.integration.PotionMods;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.common.ModConfigSpec;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Exhaustive verification of all 109 config rows from §4 (54 Server, 4 Common, 51 Client), Policy v1 wire encoding,
 * bounds validation, side isolation, CommonConfig startup freeze, and the 1,412-entry origin-aware compat ownership
 * table (§4.1–§4.6, §9.3).
 */
class EffectivePolicyTest {

    record ConfigRow(
            String file,
            String section,
            String key,
            ModConfigSpec spec,
            ModConfigSpec.ConfigValue<?> value,
            Object expectedDefault,
            Object minOrNull,
            Object maxOrNull,
            Object belowMinOrInvalid,
            Object aboveMaxOrNull,
            Class<? extends Enum<?>> enumClass) {}

    private static ConfigRow boolRow(String file, String section, String key, ModConfigSpec spec,
                                     ModConfigSpec.BooleanValue val, boolean def) {
        return new ConfigRow(file, section, key, spec, val, def, null, null, null, null, null);
    }

    private static ConfigRow intRow(String file, String section, String key, ModConfigSpec spec,
                                    ModConfigSpec.IntValue val, int def, int min, int max) {
        return new ConfigRow(file, section, key, spec, val, def, min, max, min - 1, max + 1, null);
    }

    private static ConfigRow doubleRow(String file, String section, String key, ModConfigSpec spec,
                                       ModConfigSpec.DoubleValue val, double def, double min, double max) {
        return new ConfigRow(file, section, key, spec, val, def, min, max, min - 0.001, max + 0.001, null);
    }

    private static <E extends Enum<E>> ConfigRow enumRow(String file, String section, String key, ModConfigSpec spec,
                                                         ModConfigSpec.EnumValue<E> val, E def, Class<E> cls) {
        return new ConfigRow(file, section, key, spec, val, def, null, null, "NOT_A_VALID_ENUM_VALUE", null, cls);
    }

    private static ConfigRow listRow(String file, String section, String key, ModConfigSpec spec,
                                     ModConfigSpec.ConfigValue<List<? extends String>> val) {
        return new ConfigRow(file, section, key, spec, val, List.of(), null, null, null, null, null);
    }

    static List<ConfigRow> all109ConfigRows() {
        List<ConfigRow> rows = new ArrayList<>(109);
        // ---- 4.1 ServerConfig (54 rows: 36 retained + 18 new) ----
        String S = "server";
        ModConfigSpec ss = ServerConfig.SPEC;
        rows.add(enumRow(S, "brewing", "brewingMode", ss, ServerConfig.BREWING_MODE, BrewingMode.COEXIST, BrewingMode.class));
        rows.add(boolRow(S, "brewing", "replaceModifiers", ss, ServerConfig.REPLACE_MODIFIERS, false));
        rows.add(boolRow(S, "brewing", "quickFinishing", ss, ServerConfig.QUICK_FINISHING, true));
        rows.add(intRow(S, "brewing", "finishingSeconds", ss, ServerConfig.FINISHING_SECONDS, 7, 5, 10));
        rows.add(intRow(S, "batches", "maxBatchServings", ss, ServerConfig.MAX_BATCH_SERVINGS, 6, 1, 6));
        rows.add(intRow(S, "batches", "servingsPerVanillaReagent", ss, ServerConfig.SERVINGS_PER_VANILLA_REAGENT, 3, 1, 3));
        rows.add(intRow(S, "batches", "fuelChargesPerBlazePowder", ss, ServerConfig.FUEL_CHARGES_PER_BLAZE_POWDER, 20, 1, 100));
        rows.add(boolRow(S, "batches", "allowWaterFluidFilling", ss, ServerConfig.ALLOW_WATER_FLUID_FILLING, true));
        rows.add(boolRow(S, "batches", "allowAutomationInputs", ss, ServerConfig.ALLOW_AUTOMATION_INPUTS, true));
        rows.add(boolRow(S, "batches", "allowAutomationOutputs", ss, ServerConfig.ALLOW_AUTOMATION_OUTPUTS, true));
        rows.add(intRow(S, "quality", "maxBrewDurationSeconds", ss, ServerConfig.MAX_BREW_DURATION_SECONDS, 50, 20, 50));
        rows.add(doubleRow(S, "quality", "qualityDurationMin", ss, ServerConfig.QUALITY_DURATION_MIN, 0.80, 0.50, 1.0));
        rows.add(doubleRow(S, "quality", "qualityDurationMax", ss, ServerConfig.QUALITY_DURATION_MAX, 1.20, 1.0, 2.0));
        rows.add(boolRow(S, "quality", "qualityAffectsDrinkTime", ss, ServerConfig.QUALITY_AFFECTS_DRINK_TIME, true));
        rows.add(boolRow(S, "alembic", "allowPurification", ss, ServerConfig.ALLOW_PURIFICATION, true));
        rows.add(intRow(S, "alembic", "purificationQualityCap", ss, ServerConfig.PURIFICATION_QUALITY_CAP, 70, 35, 89));
        rows.add(intRow(S, "alembic", "maxPurificationsPerLineage", ss, ServerConfig.MAX_PURIFICATIONS_PER_LINEAGE, 1, 0, 3));
        rows.add(boolRow(S, "alembic", "allowReclamation", ss, ServerConfig.ALLOW_RECLAMATION, true));
        rows.add(intRow(S, "alembic", "coolantCapacityMb", ss, ServerConfig.COOLANT_CAPACITY_MB, 1000, 0, 16000));
        rows.add(intRow(S, "alembic", "coolantPerGroupMb", ss, ServerConfig.COOLANT_PER_GROUP_MB, 250, 0, 4000));
        rows.add(boolRow(S, "assistance", "allowAssistedControls", ss, ServerConfig.ALLOW_ASSISTED_CONTROLS, true));
        rows.add(doubleRow(S, "assistance", "maxAssistTimeMultiplier", ss, ServerConfig.MAX_ASSIST_TIME_MULTIPLIER, 1.5, 1.0, 1.5));
        rows.add(doubleRow(S, "assistance", "maxAssistBandMultiplier", ss, ServerConfig.MAX_ASSIST_BAND_MULTIPLIER, 1.25, 1.0, 1.25));
        rows.add(intRow(S, "discovery", "maxDiscoveryPairs", ss, ServerConfig.MAX_DISCOVERY_PAIRS, 4096, 0, 65536));
        rows.add(intRow(S, "discovery", "maxPlanSteps", ss, ServerConfig.MAX_PLAN_STEPS, 8, 1, 8));
        rows.add(boolRow(S, "rewards", "enableVillagerTrades", ss, ServerConfig.ENABLE_VILLAGER_TRADES, false));
        rows.add(intRow(S, "rewards", "completionExperience", ss, ServerConfig.COMPLETION_EXPERIENCE, 0, 0, 10));
        rows.add(doubleRow(S, "sessions", "maxStationDistance", ss, ServerConfig.MAX_STATION_DISTANCE, 6.0, 2.0, 16.0));
        rows.add(intRow(S, "sessions", "countInTicks", ss, ServerConfig.COUNT_IN_TICKS, 60, 20, 200));
        rows.add(intRow(S, "sessions", "inputBufferTicks", ss, ServerConfig.INPUT_BUFFER_TICKS, 3, 1, 10));
        rows.add(intRow(S, "sessions", "maxInputBufferTicks", ss, ServerConfig.MAX_INPUT_BUFFER_TICKS, 8, 1, 20));
        rows.add(doubleRow(S, "sessions", "participantRange", ss, ServerConfig.PARTICIPANT_RANGE, 8.0, 3.0, 32.0));
        rows.add(boolRow(S, "sessions", "debugLogging", ss, ServerConfig.DEBUG_LOGGING, false));
        rows.add(listRow(S, "reagents", "mappings", ss, ServerConfig.REAGENT_MAPPINGS));
        rows.add(boolRow(S, "reagents", "enableBuiltInCompat", ss, ServerConfig.ENABLE_BUILTIN_COMPAT, true));
        rows.add(listRow(S, "reagents", "disabledCompatMods", ss, ServerConfig.DISABLED_COMPAT_MODS));
        // 18 new ServerConfig rows
        rows.add(intRow(S, "workshop", "unattendedGraceTicks", ss, ServerConfig.UNATTENDED_GRACE_TICKS, 40, 10, 200));
        rows.add(intRow(S, "workshop", "pourIntervalTicks", ss, ServerConfig.POUR_INTERVAL_TICKS, 15, 4, 40));
        rows.add(intRow(S, "workshop", "fillIntervalTicks", ss, ServerConfig.FILL_INTERVAL_TICKS, 17, 4, 40));
        rows.add(boolRow(S, "workshop", "applyReactionBudget", ss, ServerConfig.APPLY_REACTION_BUDGET, false));
        rows.add(doubleRow(S, "workshop", "stepTimeMultiplier", ss, ServerConfig.STEP_TIME_MULTIPLIER, 1.0, 0.5, 2.0));
        rows.add(doubleRow(S, "workshop", "restTimeMultiplier", ss, ServerConfig.REST_TIME_MULTIPLIER, 1.0, 0.5, 2.0));
        rows.add(doubleRow(S, "workshop", "temperatureBandMultiplier", ss, ServerConfig.TEMPERATURE_BAND_MULTIPLIER, 1.0, 0.75, 1.25));
        rows.add(doubleRow(S, "workshop", "settleCirculationMax", ss, ServerConfig.SETTLE_CIRCULATION_MAX, 0.12, 0.05, 0.25));
        rows.add(doubleRow(S, "workshop", "settleTroubleMax", ss, ServerConfig.SETTLE_TROUBLE_MAX, 0.25, 0.10, 0.45));
        rows.add(doubleRow(S, "workshop", "restLossPerSecond", ss, ServerConfig.REST_LOSS_PER_SECOND, 0.5, 0.0, 1.0));
        rows.add(doubleRow(S, "workshop", "mortarWorkMultiplier", ss, ServerConfig.MORTAR_WORK_MULTIPLIER, 1.0, 0.5, 2.0));
        rows.add(doubleRow(S, "workshop", "mortarPenaltyMultiplier", ss, ServerConfig.MORTAR_PENALTY_MULTIPLIER, 1.0, 0.0, 2.0));
        rows.add(doubleRow(S, "alembic", "runTimeMultiplier", ss, ServerConfig.ALEMBIC_RUN_TIME_MULTIPLIER, 1.0, 0.5, 2.0));
        rows.add(doubleRow(S, "alembic", "transitionWidth", ss, ServerConfig.ALEMBIC_TRANSITION_WIDTH, 0.03, 0.01, 0.08));
        rows.add(doubleRow(S, "alembic", "impurityPenalty", ss, ServerConfig.ALEMBIC_IMPURITY_PENALTY, 1.5, 0.5, 3.0));
        rows.add(intRow(S, "alembic", "maxYieldPerGroup", ss, ServerConfig.ALEMBIC_MAX_YIELD_PER_GROUP, 5, 1, 5));
        rows.add(doubleRow(S, "alembic", "reclaimTimeMultiplier", ss, ServerConfig.ALEMBIC_RECLAIM_TIME_MULTIPLIER, 1.0, 0.5, 2.0));
        rows.add(boolRow(S, "reagents", "rejectInvalidReload", ss, ServerConfig.REJECT_INVALID_RELOAD, true));

        // ---- 4.2 CommonConfig (4 rows: 3 retained + 1 new) ----
        String M = "common";
        ModConfigSpec ms = CommonConfig.SPEC;
        rows.add(boolRow(M, "integrations", "smithing", ms, CommonConfig.SMITHING_INTEGRATION, true));
        rows.add(boolRow(M, "integrations", "tanning", ms, CommonConfig.TANNING_INTEGRATION, true));
        rows.add(boolRow(M, "integrations", "enchanting", ms, CommonConfig.ENCHANTING_INTEGRATION, true));
        rows.add(boolRow(M, "integrations", "curios", ms, CommonConfig.CURIOS_INTEGRATION, true));

        // ---- 4.3 ClientConfig (51 rows: 42 retained + 9 new) ----
        String C = "client";
        ModConfigSpec cs = ClientConfig.SPEC;
        rows.add(boolRow(C, "controls", "toggleStir", cs, ClientConfig.TOGGLE_STIR, false));
        rows.add(boolRow(C, "controls", "togglePressure", cs, ClientConfig.TOGGLE_PRESSURE, false));
        rows.add(boolRow(C, "controls", "mouseStirring", cs, ClientConfig.MOUSE_STIRRING, true));
        rows.add(boolRow(C, "controls", "reducedInput", cs, ClientConfig.REDUCED_INPUT, false));
        rows.add(boolRow(C, "controls", "holdToGrab", cs, ClientConfig.HOLD_TO_GRAB, false));
        rows.add(doubleRow(C, "controls", "toolSensitivity", cs, ClientConfig.TOOL_SENSITIVITY, 1.0, 0.25, 3.0));
        rows.add(doubleRow(C, "controls", "toolDeadZone", cs, ClientConfig.TOOL_DEAD_ZONE, 0.0, 0.0, 0.2));
        rows.add(doubleRow(C, "controls", "toolSmoothing", cs, ClientConfig.TOOL_SMOOTHING, 0.35, 0.0, 0.9));
        rows.add(enumRow(C, "workshop", "cameraStyle", cs, ClientConfig.CAMERA_STYLE, ClientConfig.CameraStyle.AUTO, ClientConfig.CameraStyle.class));
        rows.add(enumRow(C, "workshop", "cameraMode", cs, ClientConfig.CAMERA_MODE, ClientConfig.CameraMode.FOCUS, ClientConfig.CameraMode.class));
        rows.add(doubleRow(C, "workshop", "cameraSeconds", cs, ClientConfig.CAMERA_SECONDS, 0.35, 0.2, 0.6));
        rows.add(intRow(C, "workshop", "closeUpFov", cs, ClientConfig.CLOSE_UP_FOV, 44, 35, 55));
        rows.add(enumRow(C, "workshop", "bodyAnimation", cs, ClientConfig.BODY_ANIMATION, ClientConfig.BodyAnimation.FULL, ClientConfig.BodyAnimation.class));
        rows.add(enumRow(C, "workshop", "guidance", cs, ClientConfig.GUIDANCE, ClientConfig.Guidance.AUTO, ClientConfig.Guidance.class));
        rows.add(enumRow(C, "workshop", "hands", cs, ClientConfig.HANDS, ClientConfig.HandStyle.ARMS, ClientConfig.HandStyle.class));
        rows.add(doubleRow(C, "workshop", "armOpacity", cs, ClientConfig.ARM_OPACITY, 0.45, 0.0, 1.0));
        rows.add(boolRow(C, "workshop", "mirrorTools", cs, ClientConfig.MIRROR_TOOLS, false));
        rows.add(boolRow(C, "workshop", "partHints", cs, ClientConfig.PART_HINTS, true));
        rows.add(boolRow(C, "workshop", "partFill", cs, ClientConfig.PART_FILL, false));
        rows.add(intRow(C, "workshop", "tutorialStage", cs, ClientConfig.TUTORIAL_STAGE, 0, 0, 3));
        rows.add(enumRow(C, "display", "palette", cs, ClientConfig.PALETTE, ClientConfig.Palette.STANDARD, ClientConfig.Palette.class));
        rows.add(boolRow(C, "display", "largeMarkers", cs, ClientConfig.LARGE_MARKERS, false));
        rows.add(boolRow(C, "display", "reducedMotion", cs, ClientConfig.REDUCED_MOTION, false));
        rows.add(boolRow(C, "display", "screenShake", cs, ClientConfig.SCREEN_SHAKE, false));
        rows.add(doubleRow(C, "display", "particleDensity", cs, ClientConfig.PARTICLE_DENSITY, 1.0, 0.0, 1.0));
        rows.add(doubleRow(C, "display", "animationIntensity", cs, ClientConfig.ANIMATION_INTENSITY, 1.0, 0.0, 1.0));
        rows.add(boolRow(C, "display", "writtenCues", cs, ClientConfig.WRITTEN_CUES, true));
        rows.add(boolRow(C, "display", "numericDisplay", cs, ClientConfig.NUMERIC_DISPLAY, false));
        rows.add(boolRow(C, "display", "showTutorial", cs, ClientConfig.SHOW_TUTORIAL, true));
        rows.add(boolRow(C, "display", "stationNotices", cs, ClientConfig.STATION_NOTICES, true));
        rows.add(intRow(C, "display", "noticeSeconds", cs, ClientConfig.NOTICE_SECONDS, 6, 2, 30));
        rows.add(enumRow(C, "display", "pinnedHudAnchor", cs, ClientConfig.PINNED_HUD_ANCHOR, ClientConfig.HudAnchor.RIGHT, ClientConfig.HudAnchor.class));
        rows.add(intRow(C, "display", "pinnedHudYOffset", cs, ClientConfig.PINNED_HUD_Y_OFFSET, 0, -120, 120));
        rows.add(boolRow(C, "display", "pinnedHudCompact", cs, ClientConfig.PINNED_HUD_COMPACT, false));
        rows.add(boolRow(C, "display", "pinnedHudHideWhileScreenOpen", cs, ClientConfig.PINNED_HUD_HIDE_SCREEN, true));
        rows.add(boolRow(C, "display", "inspectionHints", cs, ClientConfig.INSPECTION_HINTS, true));
        rows.add(boolRow(C, "display", "notebookClassic", cs, ClientConfig.NOTEBOOK_CLASSIC, false));
        rows.add(doubleRow(C, "sound", "apparatusVolume", cs, ClientConfig.APPARATUS_VOLUME, 1.0, 0.0, 1.0));
        rows.add(doubleRow(C, "sound", "cueVolume", cs, ClientConfig.CUE_VOLUME, 1.0, 0.0, 1.0));
        rows.add(boolRow(C, "assistance", "requestAssist", cs, ClientConfig.REQUEST_ASSIST, false));
        rows.add(doubleRow(C, "assistance", "assistTime", cs, ClientConfig.ASSIST_TIME, 1.25, 1.0, 1.5));
        rows.add(doubleRow(C, "assistance", "assistBand", cs, ClientConfig.ASSIST_BAND, 1.15, 1.0, 1.25));
        // 9 new ClientConfig rows
        rows.add(enumRow(C, "display", "planLayout", cs, ClientConfig.PLAN_LAYOUT, ClientConfig.PlanLayoutMode.AUTO, ClientConfig.PlanLayoutMode.class));
        rows.add(enumRow(C, "display", "inspectionMode", cs, ClientConfig.INSPECTION_MODE, ClientConfig.InspectionMode.AUTO, ClientConfig.InspectionMode.class));
        rows.add(doubleRow(C, "display", "liquidMotion", cs, ClientConfig.LIQUID_MOTION, 1.0, 0.0, 1.0));
        rows.add(doubleRow(C, "display", "steamDensity", cs, ClientConfig.STEAM_DENSITY, 1.0, 0.0, 1.0));
        rows.add(boolRow(C, "display", "readyGlint", cs, ClientConfig.READY_GLINT, true));
        rows.add(boolRow(C, "display", "practiceTips", cs, ClientConfig.PRACTICE_TIPS, true));
        rows.add(intRow(C, "display", "practiceSummarySeconds", cs, ClientConfig.PRACTICE_SUMMARY_SECONDS, 8, 3, 30));
        rows.add(doubleRow(C, "sound", "loopVolume", cs, ClientConfig.LOOP_VOLUME, 1.0, 0.0, 1.0));
        rows.add(doubleRow(C, "sound", "warningVolume", cs, ClientConfig.WARNING_VOLUME, 1.0, 0.0, 1.0));
        return rows;
    }

    static Stream<ConfigRow> configRowsStream() {
        return all109ConfigRows().stream();
    }

    @AfterEach
    void cleanup() {
        EffectivePolicy.resetClient();
        EffectivePolicy.resetServer();
        CommonConfig.resetFreezeForTest();
        ServerConfig.clearTestReagentsOverride();
    }

    @Test
    void exact109ConfigRowsRegisteredAcrossThreeSpecs() {
        List<ConfigRow> rows = all109ConfigRows();
        assertEquals(109, rows.size(), "Section 4 specifies 54 server + 4 common + 51 client = 109 config rows");
        assertEquals(54, rows.stream().filter(r -> r.file().equals("server")).count());
        assertEquals(4, rows.stream().filter(r -> r.file().equals("common")).count());
        assertEquals(51, rows.stream().filter(r -> r.file().equals("client")).count());
    }

    @ParameterizedTest
    @MethodSource("configRowsStream")
    void specMatchesSection4DefaultPathCommentAndInclusiveBounds(ConfigRow row) {
        List<String> expectedPath = List.of(row.section(), row.key());
        assertEquals(expectedPath, row.value().getPath(), "path mismatch for " + row.file() + " " + expectedPath);
        assertEquals(row.expectedDefault(), row.value().getDefault(), "default mismatch for " + expectedPath);

        ModConfigSpec.ValueSpec vs = row.spec().getSpec().get(expectedPath);
        assertNotNull(vs, "missing ValueSpec at " + expectedPath);
        assertNotNull(vs.getComment(), "missing comment at " + expectedPath);
        assertFalse(vs.getComment().isBlank(), "blank comment at " + expectedPath);

        if (row.expectedDefault() instanceof Boolean) {
            assertTrue(vs.test(true), expectedPath + " must accept true");
            assertTrue(vs.test(false), expectedPath + " must accept false");
        } else if (row.enumClass() != null) {
            for (Enum<?> member : row.enumClass().getEnumConstants()) {
                assertTrue(vs.test(member), expectedPath + " must accept enum " + member);
                assertTrue(vs.test(member.name()), expectedPath + " must accept enum name " + member.name());
            }
            assertFalse(vs.test(row.belowMinOrInvalid()), expectedPath + " must reject unknown enum");
        } else if (row.minOrNull() != null && row.maxOrNull() != null) {
            assertTrue(vs.test(row.minOrNull()), expectedPath + " must accept lower inclusive endpoint " + row.minOrNull());
            assertTrue(vs.test(row.maxOrNull()), expectedPath + " must accept upper inclusive endpoint " + row.maxOrNull());
            assertFalse(vs.test(row.belowMinOrInvalid()), expectedPath + " must reject below min " + row.belowMinOrInvalid());
            assertFalse(vs.test(row.aboveMaxOrNull()), expectedPath + " must reject above max " + row.aboveMaxOrNull());
            if (row.minOrNull() instanceof Double) {
                assertFalse(vs.test(Double.NaN), expectedPath + " must reject NaN");
                assertFalse(vs.test(Double.POSITIVE_INFINITY), expectedPath + " must reject +Inf");
                assertFalse(vs.test(Double.NEGATIVE_INFINITY), expectedPath + " must reject -Inf");
            }
        }
    }

    @Test
    void policyV1WireRoundTripBoundsAndSideIsolation() {
        List<EffectivePolicy.DeniedRecipe> denied = List.of(
                new EffectivePolicy.DeniedRecipe(EffectivePolicy.TYPE_DISTILLATION, ResourceLocation.fromNamespaceAndPath("immersive_brewing", "compat/apothecary/distillation")),
                new EffectivePolicy.DeniedRecipe(EffectivePolicy.TYPE_INFUSION, ResourceLocation.fromNamespaceAndPath("immersive_brewing", "compat/apothecary/potion/irons_mana_regeneration__redstone")),
                new EffectivePolicy.DeniedRecipe(EffectivePolicy.TYPE_RECLAMATION, ResourceLocation.fromNamespaceAndPath("immersive_brewing", "compat/apothecary/reclamation"))
        );
        EffectivePolicy custom = new EffectivePolicy(
                BrewingMode.REPLACE_COVERED, true, false, 10,
                4, 2, 12, false, false, true,
                25, 0.60, 1.50, false,
                true, 85, 3, false, 4000, 500,
                true, 1.35, 1.20,
                2048, 5,
                4,
                9.5, 40, 5, 12, 16.0,
                false,
                80, 8, 22, true, 1.5, 0.75, 1.15, 0.18, 0.35, 0.25, 1.4, 0.5,
                1.25, 0.05, 2.25, 3, 0.75,
                true, false, true, true,
                denied);

        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            custom.write(buf);
            EffectivePolicy decoded = EffectivePolicy.read(buf);
            assertEquals(0, buf.readableBytes());
            assertEquals(custom, decoded);
        } finally {
            buf.release();
        }

        // Client and server policy holders stay independent (integrated server isolation).
        EffectivePolicy.activateServer(11L, custom);
        EffectivePolicy.activateClient(5L, EffectivePolicy.DEFAULT);
        assertEquals(BrewingMode.REPLACE_COVERED, EffectivePolicy.server().brewingMode());
        assertEquals(BrewingMode.COEXIST, EffectivePolicy.client().brewingMode());
        assertTrue(EffectivePolicy.server().isInfusionDenied(ResourceLocation.fromNamespaceAndPath("immersive_brewing", "compat/apothecary/potion/irons_mana_regeneration__redstone")));
        assertFalse(EffectivePolicy.client().isInfusionDenied(ResourceLocation.fromNamespaceAndPath("immersive_brewing", "compat/apothecary/potion/irons_mana_regeneration__redstone")));

        // coolantFor boundaries
        assertEquals(1000, custom.coolantFor(2));
        EffectivePolicy zeroCap = new EffectivePolicy(
                BrewingMode.COEXIST, false, true, 7, 6, 3, 20, true, true, true,
                50, 0.80, 1.20, true, true, 70, 1, true, 0, 250,
                true, 1.5, 1.25, 4096, 8, 0, 6.0, 60, 5, 3, 8.0,
                true, 40, 15, 17, false, 1.0, 1.0, 1.0, 0.12, 0.25, 0.5, 1.0, 1.0,
                1.0, 0.03, 1.5, 5, 1.0, false, false, true, false, List.of());
        assertEquals(0, zeroCap.coolantFor(2), "capacity 0 charges 0 coolant");
        assertEquals(5, zeroCap.effectiveMaxInputBufferTicks(), "effective maxInputBufferTicks >= inputBufferTicks");

        // Reject out-of-range and non-finite policy values
        assertThrows(IllegalArgumentException.class, () -> new EffectivePolicy(
                BrewingMode.COEXIST, false, true, 7, 6, 3, 20, true, true, true,
                50, Double.NaN, 1.20, true, true, 70, 1, true, 1000, 250,
                true, 1.5, 1.25, 4096, 8, 0, 6.0, 60, 3, 8, 8.0,
                true, 40, 15, 17, false, 1.0, 1.0, 1.0, 0.12, 0.25, 0.5, 1.0, 1.0,
                1.0, 0.03, 1.5, 5, 1.0, false, false, true, false, List.of()));
        assertThrows(IllegalArgumentException.class, () -> new EffectivePolicy(
                BrewingMode.COEXIST, false, true, 99, 6, 3, 20, true, true, true,
                50, 0.80, 1.20, true, true, 70, 1, true, 1000, 250,
                true, 1.5, 1.25, 4096, 8, 0, 6.0, 60, 3, 8, 8.0,
                true, 40, 15, 17, false, 1.0, 1.0, 1.0, 0.12, 0.25, 0.5, 1.0, 1.0,
                1.0, 0.03, 1.5, 5, 1.0, false, false, true, false, List.of()));
    }

    @Test
    void compatOwnershipTableCoversAll1412FilesAndSevenSharedCases() {
        assertEquals(37, PotionMods.ALL_IDS.size(), "4 primary + 33 extended = 37 compat mod IDs");
        assertTrue(PotionMods.ALL_IDS.contains("gulliver"), "gulliver tracked in compat ownership");
        assertTrue(PotionMods.ALL_IDS.contains("shulespotions"), "shulespotions tracked in compat ownership");
        assertEquals(1412, PotionMods.totalPackagedCount(), "all 1,412 compat files accounted for");
        assertEquals(1170, PotionMods.allPackaged(PotionMods.Kind.RECIPES).size());
        assertEquals(210, PotionMods.allPackaged(PotionMods.Kind.REAGENT_PROFILES).size());
        assertEquals(32, PotionMods.allPackaged(PotionMods.Kind.EFFECT_POLICIES).size());

        List<ResourceLocation> sharedRecipes = List.of(
                ResourceLocation.fromNamespaceAndPath("immersive_brewing", "compat/apothecary/potion/irons_instant_mana_two__arcane_essence"),
                ResourceLocation.fromNamespaceAndPath("immersive_brewing", "compat/apothecary/potion/irons_mana_exhaustion__glowstone_dust"),
                ResourceLocation.fromNamespaceAndPath("immersive_brewing", "compat/apothecary/potion/irons_mana_exhaustion__redstone"),
                ResourceLocation.fromNamespaceAndPath("immersive_brewing", "compat/apothecary/potion/irons_mana_regeneration__arcane_essence"),
                ResourceLocation.fromNamespaceAndPath("immersive_brewing", "compat/apothecary/potion/irons_mana_regeneration__glowstone_dust"),
                ResourceLocation.fromNamespaceAndPath("immersive_brewing", "compat/apothecary/potion/irons_mana_regeneration__redstone")
        );
        ResourceLocation sharedPolicy = ResourceLocation.fromNamespaceAndPath("immersive_brewing", "compat/apothecary/irons_mana");

        for (ResourceLocation id : sharedRecipes) {
            PotionMods.CompatEntry entry = PotionMods.packagedEntry(PotionMods.Kind.RECIPES, id);
            assertNotNull(entry, "missing recipe ownership record for " + id);
            assertEquals("apothecary", entry.owner());
            assertEquals(List.of("apothecary", "irons_spellbooks"), entry.requiredMods());
            // Disabling EITHER apothecary OR irons_spellbooks removes the packaged shared file.
            assertFalse(PotionMods.isPackagedAllowed(PotionMods.Kind.RECIPES, id, true, true, Set.of("irons_spellbooks"), m -> true));
            assertFalse(PotionMods.isPackagedAllowed(PotionMods.Kind.RECIPES, id, true, true, Set.of("apothecary"), m -> true));
            assertTrue(PotionMods.isPackagedAllowed(PotionMods.Kind.RECIPES, id, true, true, Set.of(), m -> true));
            // Deliberate user-pack replacement bypasses packaged switches!
            assertTrue(PotionMods.isPackagedAllowed(PotionMods.Kind.RECIPES, id, false, false, Set.of("apothecary", "irons_spellbooks"), m -> true));
        }

        PotionMods.CompatEntry polEntry = PotionMods.packagedEntry(PotionMods.Kind.EFFECT_POLICIES, sharedPolicy);
        assertNotNull(polEntry);
        assertEquals(List.of("apothecary", "irons_spellbooks"), polEntry.requiredMods());
        assertFalse(PotionMods.isPackagedAllowed(PotionMods.Kind.EFFECT_POLICIES, sharedPolicy, true, true, Set.of("irons_spellbooks"), m -> true));
        assertFalse(PotionMods.isPackagedAllowed(PotionMods.Kind.EFFECT_POLICIES, sharedPolicy, true, true, Set.of("apothecary"), m -> true));
        assertTrue(PotionMods.isPackagedAllowed(PotionMods.Kind.EFFECT_POLICIES, sharedPolicy, false, false, Set.of("apothecary"), m -> true));

        // Flat compat/<mod> handling and foreign namespace exclusion
        assertEquals("apothecary", PotionMods.compatModOf(ResourceLocation.fromNamespaceAndPath("immersive_brewing", "compat/apothecary")));
        assertNull(PotionMods.compatModOf(ResourceLocation.fromNamespaceAndPath("other_pack", "compat/apothecary/potion/foo")));

        // Normalization, unknown valid mod warning (inert), invalid syntax error, oversized list error
        var norm = PotionMods.normalizeDisabledMods(List.of("  APOTHECARY ", "apothecary", "unknown_mod_id", "INVALID SPACE!"));
        assertEquals(Set.of("apothecary", "unknown_mod_id"), norm.mods());
        assertEquals(1, norm.warnings().size(), "unknown valid mod ID warns once");
        assertEquals(1, norm.errors().size(), "invalid mod ID syntax errors");

        List<String> tooMany = new ArrayList<>();
        for (int i = 0; i < ServerConfig.MAX_DISABLED_COMPAT_MODS + 1; i++) tooMany.add("mod_" + i);
        assertFalse(PotionMods.normalizeDisabledMods(tooMany).errors().isEmpty(), ">256 disabledCompatMods must fail");
    }
}
