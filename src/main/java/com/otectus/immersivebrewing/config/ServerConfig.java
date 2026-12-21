package com.otectus.immersivebrewing.config;

import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.fml.config.ModConfig;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Gameplay configuration (spec 23.1, 1.5.0 §4.1). SERVER configs are per world and synced to clients via Forge; mod-specific
 * client decisions read the server's committed {@link EffectivePolicy} snapshot so integrated and remote clients share one
 * coherent epoch. Every read goes through the helpers below, falling back to safe defaults while unloaded and repairing
 * inconsistent pairs.
 */
public final class ServerConfig {
    public static final int MAX_REAGENT_MAPPINGS = 2048;
    public static final int MAX_REAGENT_MAPPING_LENGTH = 512;
    public static final int MAX_DISABLED_COMPAT_MODS = 256;
    public static final int MAX_COMPAT_MOD_ID_LENGTH = 64;

    public static final ForgeConfigSpec SPEC;

    // [brewing]
    public static final ForgeConfigSpec.EnumValue<BrewingMode> BREWING_MODE;
    public static final ForgeConfigSpec.BooleanValue REPLACE_MODIFIERS;
    public static final ForgeConfigSpec.BooleanValue QUICK_FINISHING;
    public static final ForgeConfigSpec.IntValue FINISHING_SECONDS;

    // [batches]
    public static final ForgeConfigSpec.IntValue MAX_BATCH_SERVINGS;
    public static final ForgeConfigSpec.IntValue SERVINGS_PER_VANILLA_REAGENT;
    public static final ForgeConfigSpec.IntValue FUEL_CHARGES_PER_BLAZE_POWDER;
    public static final ForgeConfigSpec.BooleanValue ALLOW_WATER_FLUID_FILLING;
    public static final ForgeConfigSpec.BooleanValue ALLOW_AUTOMATION_INPUTS;
    public static final ForgeConfigSpec.BooleanValue ALLOW_AUTOMATION_OUTPUTS;

    // [quality]
    public static final ForgeConfigSpec.IntValue MAX_BREW_DURATION_SECONDS;
    public static final ForgeConfigSpec.DoubleValue QUALITY_DURATION_MIN;
    public static final ForgeConfigSpec.DoubleValue QUALITY_DURATION_MAX;
    public static final ForgeConfigSpec.BooleanValue QUALITY_AFFECTS_DRINK_TIME;

    // [alembic]
    public static final ForgeConfigSpec.BooleanValue ALLOW_PURIFICATION;
    public static final ForgeConfigSpec.IntValue PURIFICATION_QUALITY_CAP;
    public static final ForgeConfigSpec.IntValue MAX_PURIFICATIONS_PER_LINEAGE;
    public static final ForgeConfigSpec.BooleanValue ALLOW_RECLAMATION;
    public static final ForgeConfigSpec.IntValue COOLANT_CAPACITY_MB;
    public static final ForgeConfigSpec.IntValue COOLANT_PER_GROUP_MB;
    public static final ForgeConfigSpec.DoubleValue ALEMBIC_RUN_TIME_MULTIPLIER;
    public static final ForgeConfigSpec.DoubleValue ALEMBIC_TRANSITION_WIDTH;
    public static final ForgeConfigSpec.DoubleValue ALEMBIC_IMPURITY_PENALTY;
    public static final ForgeConfigSpec.IntValue ALEMBIC_MAX_YIELD_PER_GROUP;
    public static final ForgeConfigSpec.DoubleValue ALEMBIC_RECLAIM_TIME_MULTIPLIER;

    // [assistance]
    public static final ForgeConfigSpec.BooleanValue ALLOW_ASSISTED_CONTROLS;
    public static final ForgeConfigSpec.DoubleValue MAX_ASSIST_TIME_MULTIPLIER;
    public static final ForgeConfigSpec.DoubleValue MAX_ASSIST_BAND_MULTIPLIER;

    // [discovery]
    public static final ForgeConfigSpec.IntValue MAX_DISCOVERY_PAIRS;
    public static final ForgeConfigSpec.IntValue MAX_PLAN_STEPS;

    // [rewards]
    public static final ForgeConfigSpec.BooleanValue ENABLE_VILLAGER_TRADES;
    public static final ForgeConfigSpec.IntValue COMPLETION_EXPERIENCE;

    // [sessions]
    public static final ForgeConfigSpec.DoubleValue MAX_STATION_DISTANCE;
    public static final ForgeConfigSpec.IntValue COUNT_IN_TICKS;
    public static final ForgeConfigSpec.IntValue INPUT_BUFFER_TICKS;
    public static final ForgeConfigSpec.IntValue MAX_INPUT_BUFFER_TICKS;
    public static final ForgeConfigSpec.DoubleValue PARTICIPANT_RANGE;
    public static final ForgeConfigSpec.BooleanValue DEBUG_LOGGING;

    // [reagents]
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> REAGENT_MAPPINGS;
    public static final ForgeConfigSpec.BooleanValue ENABLE_BUILTIN_COMPAT;
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> DISABLED_COMPAT_MODS;
    public static final ForgeConfigSpec.BooleanValue REJECT_INVALID_RELOAD;

    // [workshop] (1.5.0)
    public static final ForgeConfigSpec.IntValue UNATTENDED_GRACE_TICKS;
    public static final ForgeConfigSpec.IntValue POUR_INTERVAL_TICKS;
    public static final ForgeConfigSpec.IntValue FILL_INTERVAL_TICKS;
    public static final ForgeConfigSpec.BooleanValue APPLY_REACTION_BUDGET;
    public static final ForgeConfigSpec.DoubleValue STEP_TIME_MULTIPLIER;
    public static final ForgeConfigSpec.DoubleValue REST_TIME_MULTIPLIER;
    public static final ForgeConfigSpec.DoubleValue TEMPERATURE_BAND_MULTIPLIER;
    public static final ForgeConfigSpec.DoubleValue SETTLE_CIRCULATION_MAX;
    public static final ForgeConfigSpec.DoubleValue SETTLE_TROUBLE_MAX;
    public static final ForgeConfigSpec.DoubleValue REST_LOSS_PER_SECOND;
    public static final ForgeConfigSpec.DoubleValue MORTAR_WORK_MULTIPLIER;
    public static final ForgeConfigSpec.DoubleValue MORTAR_PENALTY_MULTIPLIER;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();

        b.comment("Relationship with the ordinary brewing stand").push("brewing");
        BREWING_MODE = b.comment("COEXIST (default): stands keep working and the Kettle offers the hands-on, graded route.",
                        "REPLACE_COVERED: effect-creating transformations the Kettle covers are refused at the stand before it spends fuel.",
                        "DISABLED: no new Kettle, Mortar or Alembic jobs; existing jobs may still resume or be recovered.")
                .defineEnum("brewingMode", BrewingMode.COEXIST);
        REPLACE_MODIFIERS = b.comment("In REPLACE_COVERED, also route covered redstone, glowstone and container conversions through the Kettle.")
                .define("replaceModifiers", false);
        QUICK_FINISHING = b.comment("Allow proven container-only transformations to preserve complete potion data without a minigame.")
                .define("quickFinishing", true);
        FINISHING_SECONDS = b.comment("Closed-lid settle seconds for newly started quick finishes. Existing jobs retain their saved duration.")
                .defineInRange("finishingSeconds", 7, 5, 10);
        b.pop();

        b.comment("Batches, reagents and fuel").push("batches");
        MAX_BATCH_SERVINGS = b.comment("Most servings (bottles) one batch may hold.").defineInRange("maxBatchServings", 6, 1, 6);
        SERVINGS_PER_VANILLA_REAGENT = b.comment("Servings one vanilla reagent covers. Fixed by the vanilla adapter contract; may only be lowered.")
                .defineInRange("servingsPerVanillaReagent", 3, 1, 3);
        FUEL_CHARGES_PER_BLAZE_POWDER = b.comment("Kettle and Alembic fuel charges per blaze powder. Each reagent application to up to three servings costs one.",
                        "The brewing stand's own value in this Forge version is read at startup and logged; document any pack override.")
                .defineInRange("fuelChargesPerBlazePowder", 20, 1, 100);
        ALLOW_WATER_FLUID_FILLING = b.comment("Water from pipes or buckets fills real empty glass bottles in an idle Kettle at 250 mB per bottle.")
                .define("allowWaterFluidFilling", true);
        ALLOW_AUTOMATION_INPUTS = b.comment("Hoppers and pipes may insert idle ingredients, bottles and fuel.").define("allowAutomationInputs", true);
        ALLOW_AUTOMATION_OUTPUTS = b.comment("Hoppers and pipes may extract completed, unreserved output and free coolant.").define("allowAutomationOutputs", true);
        b.pop();

        b.comment("Quality and its effect on potions").push("quality");
        MAX_BREW_DURATION_SECONDS = b.comment("Nominal Kettle reaction budget in seconds when [workshop].applyReactionBudget is true.")
                .defineInRange("maxBrewDurationSeconds", 50, 20, 50);
        QUALITY_DURATION_MIN = b.comment("Lowest duration multiplier quality may apply (quality 0 gives 0.80 before this bound).")
                .defineInRange("qualityDurationMin", 0.80, 0.50, 1.0);
        QUALITY_DURATION_MAX = b.comment("Highest duration multiplier quality may apply (quality 100 gives 1.20 before this bound).")
                .defineInRange("qualityDurationMax", 1.20, 1.0, 2.0);
        QUALITY_AFFECTS_DRINK_TIME = b.comment("Quality changes the drinking time of ordinary drinkable potions (36 ticks at 0, 32 at 50, 28 at 100).")
                .define("qualityAffectsDrinkTime", true);
        b.pop();

        b.comment("The Alembic").push("alembic");
        ALLOW_PURIFICATION = b.comment("Allow 3 -> 2 purification of compatible, unrefined potions.").define("allowPurification", true);
        PURIFICATION_QUALITY_CAP = b.comment("Highest quality purification can reach. Never reaches Masterwork.")
                .defineInRange("purificationQualityCap", 70, 35, 89);
        MAX_PURIFICATIONS_PER_LINEAGE = b.comment("How many times one batch lineage may be purified. Carried through every later transformation.")
                .defineInRange("maxPurificationsPerLineage", 1, 0, 3);
        ALLOW_RECLAMATION = b.comment("Allow reclaiming unwanted potions into Spent Alchemical Salt.").define("allowReclamation", true);
        COOLANT_CAPACITY_MB = b.comment("Water the Alembic's coolant jacket holds, in millibuckets (0 disables the jacket and its cost).")
                .defineInRange("coolantCapacityMb", 1000, 0, 16000);
        COOLANT_PER_GROUP_MB = b.comment("Coolant one purification group of potions reserves at start and uses, in millibuckets. 0 for packs that want no coolant cost.")
                .defineInRange("coolantPerGroupMb", 250, 0, 4000);
        ALEMBIC_RUN_TIME_MULTIPLIER = b.comment("Scale nominal Alembic distillation time at 0.5 condensate rate for newly started runs.")
                .defineInRange("runTimeMultiplier", 1.0, 0.5, 2.0);
        ALEMBIC_TRANSITION_WIDTH = b.comment("Half-width of each heads/heart and heart/tails transitional cut in newly started runs.")
                .defineInRange("transitionWidth", 0.03, 0.01, 0.08);
        ALEMBIC_IMPURITY_PENALTY = b.comment("Weight of captured heads/tails impurities in Alembic collection scoring.")
                .defineInRange("impurityPenalty", 1.5, 0.5, 3.0);
        ALEMBIC_MAX_YIELD_PER_GROUP = b.comment("Downward ceiling on Alembic purification yield per group; extra sacrificed bottles return empty containers.")
                .defineInRange("maxYieldPerGroup", 5, 1, 5);
        ALEMBIC_RECLAIM_TIME_MULTIPLIER = b.comment("Scale passive Alembic reclamation duration in ticks for newly started salvage jobs.")
                .defineInRange("reclaimTimeMultiplier", 1.0, 0.5, 2.0);
        b.pop();

        b.comment("Accessibility assistance the server will approve when a player requests it").push("assistance");
        ALLOW_ASSISTED_CONTROLS = b.comment("Honour a player's request for slower control motion and cue timing and wider bands.")
                .define("allowAssistedControls", true);
        MAX_ASSIST_TIME_MULTIPLIER = b.comment("Most slowing an assisted session may use.")
                .defineInRange("maxAssistTimeMultiplier", 1.5, 1.0, 1.5);
        MAX_ASSIST_BAND_MULTIPLIER = b.comment("Most widening of physical control bands an assisted session may use.")
                .defineInRange("maxAssistBandMultiplier", 1.25, 1.0, 1.25);
        b.pop();

        b.comment("Recipe discovery").push("discovery");
        MAX_DISCOVERY_PAIRS = b.comment("Bounded (potion x ingredient) queries per discovery rebuild for brewing recipes that can not be enumerated.")
                .defineInRange("maxDiscoveryPairs", 4096, 0, 65536);
        MAX_PLAN_STEPS = b.comment("Most transformation steps one plan may chain.").defineInRange("maxPlanSteps", 8, 1, 8);
        b.pop();

        b.comment("Rewards").push("rewards");
        ENABLE_VILLAGER_TRADES = b.comment("Clerics sell the Notebook, ordinary reagents and ordinary-quality potions. Off until economy testing is complete.")
                .define("enableVillagerTrades", false);
        COMPLETION_EXPERIENCE = b.comment("Experience granted per completed productive brew. 0 avoids an experience loop.")
                .defineInRange("completionExperience", 0, 0, 10);
        b.pop();

        b.comment("Sessions and validation").push("sessions");
        MAX_STATION_DISTANCE = b.comment("Maximum distance in blocks between a player and the station they are working at.")
                .defineInRange("maxStationDistance", 6.0, 2.0, 16.0);
        COUNT_IN_TICKS = b.comment("Legacy session startup and resume countdown, in ticks.").defineInRange("countInTicks", 60, 20, 200);
        INPUT_BUFFER_TICKS = b.comment("Legacy session input playout buffer in ticks.").defineInRange("inputBufferTicks", 3, 1, 10);
        MAX_INPUT_BUFFER_TICKS = b.comment("Upper latency adjustment bound in ticks; effective maximum is at least inputBufferTicks.")
                .defineInRange("maxInputBufferTicks", 8, 1, 20);
        PARTICIPANT_RANGE = b.comment("Hands-on workshop: how near (blocks) the brewer or a helper must stay for an attended batch to keep working.")
                .defineInRange("participantRange", 8.0, 3.0, 32.0);
        DEBUG_LOGGING = b.comment("Rate-limited adapter, plan, validation and reload tracing in the log.").define("debugLogging", false);
        b.pop();

        b.comment("Operator reagent mappings and built-in mod compatibility").push("reagents");
        REAGENT_MAPPINGS = b.comment(
                        "Operator-defined reagent mappings synced authoritatively from server/world config to all players.",
                        "Each entry accepts exact item IDs or #tags and assigns a built-in or custom reaction family plus an optional",
                        "preparation preset (crystalline, fibrous, soft, brittle, liquid, none) or existing reagent profile ID.",
                        "Format: \"<item_or_#tag> = <family>[, <material_or_profile>][, cooling=<0..0.3>][, sensitivity=<0..2.0>][, priority=<int>][, override=<true|false>]\"",
                        "Bounds: 0..2048 expressions, up to 512 characters each.")
                .defineListAllowEmpty("mappings", ArrayList::new, o -> o instanceof String s && !s.isBlank());
        ENABLE_BUILTIN_COMPAT = b.comment("Enable Immersive Brewing's built-in mod integrations under compat/. Switching this false keeps user-authored datapacks and reagents.mappings active.")
                .define("enableBuiltInCompat", true);
        DISABLED_COMPAT_MODS = b.comment("Specific mod IDs whose built-in compat/<modid>/ integrations and shared dependencies should be skipped (0..256 mod IDs, up to 64 characters each).")
                .defineListAllowEmpty("disabledCompatMods", ArrayList::new, o -> o instanceof String s && !s.isBlank());
        REJECT_INVALID_RELOAD = b.comment("Keep the prior effective reagent mapping dataset when a live config edit contains invalid mappings.")
                .define("rejectInvalidReload", true);
        b.pop();

        b.comment("Hands-on workshop tuning (applies to newly started jobs and practice; active jobs keep their saved setup)").push("workshop");
        UNATTENDED_GRACE_TICKS = b.comment("Consecutive unattended ticks before a running hands-on batch seals safely.")
                .defineInRange("unattendedGraceTicks", 40, 10, 200);
        POUR_INTERVAL_TICKS = b.comment("Ticks between automatic Kettle bottle pours (includes execution tick; 15 matches 1.4.4 pace).")
                .defineInRange("pourIntervalTicks", 15, 4, 40);
        FILL_INTERVAL_TICKS = b.comment("Ticks between automatic Kettle bottle fills (includes execution tick; 17 matches 1.4.4 pace).")
                .defineInRange("fillIntervalTicks", 17, 4, 40);
        APPLY_REACTION_BUDGET = b.comment("Apply [quality].maxBrewDurationSeconds as a nominal Kettle reaction budget before assist (never forces completion).")
                .define("applyReactionBudget", false);
        STEP_TIME_MULTIPLIER = b.comment("Scale productive Kettle reaction step time for newly started brews.")
                .defineInRange("stepTimeMultiplier", 1.0, 0.5, 2.0);
        REST_TIME_MULTIPLIER = b.comment("Scale Kettle family rest time for newly started brews.")
                .defineInRange("restTimeMultiplier", 1.0, 0.5, 2.0);
        TEMPERATURE_BAND_MULTIPLIER = b.comment("Scale Kettle ideal and workable temperature band widths around the midpoint.")
                .defineInRange("temperatureBandMultiplier", 1.0, 0.75, 1.25);
        SETTLE_CIRCULATION_MAX = b.comment("Maximum Kettle circulation permitted during calm resting.")
                .defineInRange("settleCirculationMax", 0.12, 0.05, 0.25);
        SETTLE_TROUBLE_MAX = b.comment("Maximum combined Kettle trouble permitted during calm resting.")
                .defineInRange("settleTroubleMax", 0.25, 0.10, 0.45);
        REST_LOSS_PER_SECOND = b.comment("Fraction of the full Kettle rest bar lost per disturbed second.")
                .defineInRange("restLossPerSecond", 0.5, 0.0, 1.0);
        MORTAR_WORK_MULTIPLIER = b.comment("Scale required Apothecary Mortar work for newly started preparations.")
                .defineInRange("mortarWorkMultiplier", 1.0, 0.5, 2.0);
        MORTAR_PENALTY_MULTIPLIER = b.comment("Scale Apothecary Mortar fines, overwork and clump restraint penalty.")
                .defineInRange("mortarPenaltyMultiplier", 1.0, 0.0, 2.0);
        b.pop();

        SPEC = b.build();
    }

    private static boolean loaded() {
        return SPEC.isLoaded();
    }

    public static <T> T get(ForgeConfigSpec.ConfigValue<T> value) {
        if (!loaded()) return value.getDefault();
        T current = value.get();
        return current != null ? current : value.getDefault();
    }

    public static double finiteDouble(ForgeConfigSpec.DoubleValue value, double min, double max) {
        double raw = get(value);
        if (!Double.isFinite(raw) || raw < min || raw > max) return value.getDefault();
        return raw;
    }

    public static int clampedInt(ForgeConfigSpec.IntValue value, int min, int max) {
        int raw = get(value);
        return Math.max(min, Math.min(max, raw));
    }

    public static BrewingMode brewingMode() {
        return get(BREWING_MODE);
    }

    public static boolean disabled() {
        return brewingMode() == BrewingMode.DISABLED;
    }

    public static double qualityDurationMin() {
        double min = finiteDouble(QUALITY_DURATION_MIN, 0.50, 1.0);
        double max = finiteDouble(QUALITY_DURATION_MAX, 1.0, 2.0);
        return min <= 1.0 && max >= 1.0 && min <= max ? min : 0.80;
    }

    public static double qualityDurationMax() {
        double min = finiteDouble(QUALITY_DURATION_MIN, 0.50, 1.0);
        double max = finiteDouble(QUALITY_DURATION_MAX, 1.0, 2.0);
        return min <= 1.0 && max >= 1.0 && min <= max ? max : 1.20;
    }

    public static boolean qualityAffectsDrinkTime() {
        return get(QUALITY_AFFECTS_DRINK_TIME);
    }

    public static int fuelChargesPerBlazePowder() {
        return clampedInt(FUEL_CHARGES_PER_BLAZE_POWDER, 1, 100);
    }

    public static int servingsPerVanillaReagent() {
        return clampedInt(SERVINGS_PER_VANILLA_REAGENT, 1, 3);
    }

    /** The coolant a purification of {@code groups} needs; never more than the jacket can hold. */
    public static int coolantFor(int groups) {
        int capacity = clampedInt(COOLANT_CAPACITY_MB, 0, 16000);
        if (capacity <= 0) return 0;
        return Math.min(capacity, clampedInt(COOLANT_PER_GROUP_MB, 0, 4000) * Math.max(0, groups));
    }

    public static int maxBatchServings() {
        return clampedInt(MAX_BATCH_SERVINGS, 1, 6);
    }

    public static int inputBufferTicks() {
        return clampedInt(INPUT_BUFFER_TICKS, 1, 10);
    }

    public static int maxInputBufferTicks() {
        return Math.max(inputBufferTicks(), clampedInt(MAX_INPUT_BUFFER_TICKS, 1, 20));
    }

    public static int unattendedGraceTicks() {
        return clampedInt(UNATTENDED_GRACE_TICKS, 10, 200);
    }

    public static int pourIntervalTicks() {
        return clampedInt(POUR_INTERVAL_TICKS, 4, 40);
    }

    public static int fillIntervalTicks() {
        return clampedInt(FILL_INTERVAL_TICKS, 4, 40);
    }

    public static boolean applyReactionBudget() {
        return get(APPLY_REACTION_BUDGET);
    }

    public static double stepTimeMultiplier() {
        return finiteDouble(STEP_TIME_MULTIPLIER, 0.5, 2.0);
    }

    public static double restTimeMultiplier() {
        return finiteDouble(REST_TIME_MULTIPLIER, 0.5, 2.0);
    }

    public static double temperatureBandMultiplier() {
        return finiteDouble(TEMPERATURE_BAND_MULTIPLIER, 0.75, 1.25);
    }

    public static double settleCirculationMax() {
        return finiteDouble(SETTLE_CIRCULATION_MAX, 0.05, 0.25);
    }

    public static double settleTroubleMax() {
        return finiteDouble(SETTLE_TROUBLE_MAX, 0.10, 0.45);
    }

    public static double restLossPerSecond() {
        return finiteDouble(REST_LOSS_PER_SECOND, 0.0, 1.0);
    }

    public static double mortarWorkMultiplier() {
        return finiteDouble(MORTAR_WORK_MULTIPLIER, 0.5, 2.0);
    }

    public static double mortarPenaltyMultiplier() {
        return finiteDouble(MORTAR_PENALTY_MULTIPLIER, 0.0, 2.0);
    }

    public static double alembicRunTimeMultiplier() {
        return finiteDouble(ALEMBIC_RUN_TIME_MULTIPLIER, 0.5, 2.0);
    }

    public static double alembicTransitionWidth() {
        return finiteDouble(ALEMBIC_TRANSITION_WIDTH, 0.01, 0.08);
    }

    public static double alembicImpurityPenalty() {
        return finiteDouble(ALEMBIC_IMPURITY_PENALTY, 0.5, 3.0);
    }

    public static int alembicMaxYieldPerGroup() {
        return clampedInt(ALEMBIC_MAX_YIELD_PER_GROUP, 1, 5);
    }

    public static double alembicReclaimTimeMultiplier() {
        return finiteDouble(ALEMBIC_RECLAIM_TIME_MULTIPLIER, 0.5, 2.0);
    }

    public static boolean rejectInvalidReload() {
        Boolean forced = testRejectInvalidReloadOverride;
        return forced != null ? forced : get(REJECT_INVALID_RELOAD);
    }

    public static boolean debug() {
        return get(DEBUG_LOGGING);
    }

    @Nullable
    private static volatile List<String> testMappingsOverride;
    @Nullable
    private static volatile Boolean testCompatEnabledOverride;
    @Nullable
    private static volatile List<String> testRawDisabledCompatOverride;
    @Nullable
    private static volatile Set<String> testDisabledCompatOverride;
    @Nullable
    private static volatile Boolean testRejectInvalidReloadOverride;

    public static void setTestReagentsOverride(
            @Nullable List<String> mappings,
            @Nullable Boolean enableCompat,
            @Nullable List<String> disabledCompatMods) {
        setTestReagentsOverride(mappings, enableCompat, disabledCompatMods, null);
    }

    public static void setTestReagentsOverride(
            @Nullable List<String> mappings,
            @Nullable Boolean enableCompat,
            @Nullable List<String> disabledCompatMods,
            @Nullable Boolean rejectInvalidReload) {
        testMappingsOverride = mappings == null ? null : List.copyOf(mappings);
        testCompatEnabledOverride = enableCompat;
        testRawDisabledCompatOverride = disabledCompatMods == null ? null : List.copyOf(disabledCompatMods);
        testRejectInvalidReloadOverride = rejectInvalidReload;
        if (disabledCompatMods == null) {
            testDisabledCompatOverride = null;
        } else {
            Set<String> set = new LinkedHashSet<>();
            for (String s : disabledCompatMods) {
                if (s != null && !s.isBlank()) set.add(s.trim().toLowerCase(Locale.ROOT));
            }
            testDisabledCompatOverride = Set.copyOf(set);
        }
    }

    public static void clearTestReagentsOverride() {
        testMappingsOverride = null;
        testCompatEnabledOverride = null;
        testRawDisabledCompatOverride = null;
        testDisabledCompatOverride = null;
        testRejectInvalidReloadOverride = null;
    }

    public static List<String> reagentMappings() {
        List<String> forced = testMappingsOverride;
        if (forced != null) return forced;
        List<? extends String> raw = get(REAGENT_MAPPINGS);
        if (raw == null || raw.isEmpty()) return List.of();
        List<String> out = new ArrayList<>(raw.size());
        for (String entry : raw) {
            if (entry != null) out.add(entry);
        }
        return List.copyOf(out);
    }

    public static boolean enableBuiltInCompat() {
        Boolean forced = testCompatEnabledOverride;
        return forced != null ? forced : get(ENABLE_BUILTIN_COMPAT);
    }

    /** Raw entries before deduplication/normalization, for admission bounds checks. */
    public static List<String> rawDisabledCompatMods() {
        List<String> forced = testRawDisabledCompatOverride;
        if (forced != null) return forced;
        List<? extends String> raw = get(DISABLED_COMPAT_MODS);
        if (raw == null || raw.isEmpty()) return List.of();
        List<String> out = new ArrayList<>(raw.size());
        for (String s : raw) {
            if (s != null) out.add(s);
        }
        return List.copyOf(out);
    }

    public static Set<String> disabledCompatMods() {
        Set<String> forced = testDisabledCompatOverride;
        if (forced != null) return forced;
        List<? extends String> raw = get(DISABLED_COMPAT_MODS);
        if (raw == null || raw.isEmpty()) return Set.of();
        Set<String> out = new LinkedHashSet<>();
        for (String s : raw) {
            if (s != null && !s.isBlank()) out.add(s.trim().toLowerCase(Locale.ROOT));
        }
        return Set.copyOf(out);
    }

    public static boolean isCompatEnabled(String modId) {
        if (!enableBuiltInCompat()) return false;
        if (modId == null || modId.isEmpty()) return true;
        return !disabledCompatMods().contains(modId.trim().toLowerCase(Locale.ROOT));
    }

    public static int reagentsConfigKey() {
        return Objects.hash(enableBuiltInCompat(), disabledCompatMods(), reagentMappings(), rejectInvalidReload());
    }

    /** Hash of all server config values affecting policy/index publication, for no-op reload skipping. */
    public static int fullConfigSignature() {
        return Objects.hash(
                brewingMode(), get(REPLACE_MODIFIERS), get(QUICK_FINISHING), clampedInt(FINISHING_SECONDS, 5, 10),
                maxBatchServings(), servingsPerVanillaReagent(), fuelChargesPerBlazePowder(),
                get(ALLOW_WATER_FLUID_FILLING), get(ALLOW_AUTOMATION_INPUTS), get(ALLOW_AUTOMATION_OUTPUTS),
                clampedInt(MAX_BREW_DURATION_SECONDS, 20, 50), qualityDurationMin(), qualityDurationMax(),
                qualityAffectsDrinkTime(), get(ALLOW_PURIFICATION), clampedInt(PURIFICATION_QUALITY_CAP, 35, 89),
                clampedInt(MAX_PURIFICATIONS_PER_LINEAGE, 0, 3), get(ALLOW_RECLAMATION),
                clampedInt(COOLANT_CAPACITY_MB, 0, 16000), clampedInt(COOLANT_PER_GROUP_MB, 0, 4000),
                alembicRunTimeMultiplier(), alembicTransitionWidth(), alembicImpurityPenalty(),
                alembicMaxYieldPerGroup(), alembicReclaimTimeMultiplier(),
                get(ALLOW_ASSISTED_CONTROLS), finiteDouble(MAX_ASSIST_TIME_MULTIPLIER, 1.0, 1.5),
                finiteDouble(MAX_ASSIST_BAND_MULTIPLIER, 1.0, 1.25),
                clampedInt(MAX_DISCOVERY_PAIRS, 0, 65536), clampedInt(MAX_PLAN_STEPS, 1, 8),
                clampedInt(COMPLETION_EXPERIENCE, 0, 10), finiteDouble(MAX_STATION_DISTANCE, 2.0, 16.0),
                clampedInt(COUNT_IN_TICKS, 20, 200), inputBufferTicks(), maxInputBufferTicks(),
                finiteDouble(PARTICIPANT_RANGE, 3.0, 32.0),
                unattendedGraceTicks(), pourIntervalTicks(), fillIntervalTicks(), applyReactionBudget(),
                stepTimeMultiplier(), restTimeMultiplier(), temperatureBandMultiplier(),
                settleCirculationMax(), settleTroubleMax(), restLossPerSecond(),
                mortarWorkMultiplier(), mortarPenaltyMultiplier(),
                reagentsConfigKey()
        );
    }

    /** Whether a config event concerns this spec (used to invalidate caches and seal sessions on change). */
    public static boolean is(ModConfig config) {
        return config.getSpec() == SPEC;
    }

    public static <T> Supplier<T> supplier(ForgeConfigSpec.ConfigValue<T> value) {
        return () -> get(value);
    }

    private ServerConfig() {}
}
