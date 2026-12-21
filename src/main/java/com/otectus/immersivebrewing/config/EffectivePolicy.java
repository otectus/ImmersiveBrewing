package com.otectus.immersivebrewing.config;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.fml.ModList;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Validated, immutable server gameplay & compatibility policy snapshot synchronized with every definitions epoch
 * (1.5.0 §4.1–§4.6). Policy v1 encodes every S/J/D scalar setting in table order, the four resolved common-integration
 * booleans, and the sorted list of denied packaged recipes so clients never re-derive multi-mod or resource-pack
 * origin from a path and integrated clients stay isolated from server globals.
 */
public record EffectivePolicy(
        // S/J/D scalars in §4.1 table order (49 fields)
        BrewingMode brewingMode,
        boolean replaceModifiers,
        boolean quickFinishing,
        int finishingSeconds,
        int maxBatchServings,
        int servingsPerVanillaReagent,
        int fuelChargesPerBlazePowder,
        boolean allowWaterFluidFilling,
        boolean allowAutomationInputs,
        boolean allowAutomationOutputs,
        int maxBrewDurationSeconds,
        double qualityDurationMin,
        double qualityDurationMax,
        boolean qualityAffectsDrinkTime,
        boolean allowPurification,
        int purificationQualityCap,
        int maxPurificationsPerLineage,
        boolean allowReclamation,
        int coolantCapacityMb,
        int coolantPerGroupMb,
        boolean allowAssistedControls,
        double maxAssistTimeMultiplier,
        double maxAssistBandMultiplier,
        int maxDiscoveryPairs,
        int maxPlanSteps,
        int completionExperience,
        double maxStationDistance,
        int countInTicks,
        int inputBufferTicks,
        int maxInputBufferTicks,
        double participantRange,
        boolean enableBuiltInCompat,
        int unattendedGraceTicks,
        int pourIntervalTicks,
        int fillIntervalTicks,
        boolean applyReactionBudget,
        double stepTimeMultiplier,
        double restTimeMultiplier,
        double temperatureBandMultiplier,
        double settleCirculationMax,
        double settleTroubleMax,
        double restLossPerSecond,
        double mortarWorkMultiplier,
        double mortarPenaltyMultiplier,
        double alembicRunTimeMultiplier,
        double alembicTransitionWidth,
        double alembicImpurityPenalty,
        int alembicMaxYieldPerGroup,
        double alembicReclaimTimeMultiplier,
        // Resolved common integration booleans in §4.2 table order (4 fields)
        boolean smithingAvailable,
        boolean tanningAvailable,
        boolean enchantingAvailable,
        boolean curiosAvailable,
        // Sorted denied packaged recipes (recipeTypeId, recipeId)
        List<DeniedRecipe> deniedRecipes) {

    public static final int POLICY_VERSION = 1;
    public static final int MAX_DENIED_RECIPES = 2048;
    public static final int MAX_ID_LENGTH = 256;

    public static final ResourceLocation TYPE_INFUSION = ImmersiveBrewing.id("infusion");
    public static final ResourceLocation TYPE_DISTILLATION = ImmersiveBrewing.id("distillation");
    public static final ResourceLocation TYPE_RECLAMATION = ImmersiveBrewing.id("reclamation");

    public record DeniedRecipe(ResourceLocation recipeType, ResourceLocation recipeId) implements Comparable<DeniedRecipe> {
        public static final Comparator<DeniedRecipe> ORDER = Comparator
                .comparing((DeniedRecipe d) -> d.recipeType().toString())
                .thenComparing(d -> d.recipeId().toString());

        public DeniedRecipe {
            if (recipeType == null || recipeId == null) {
                throw new IllegalArgumentException("denied recipe ids must be non-null");
            }
            if (recipeType.toString().length() > MAX_ID_LENGTH || recipeId.toString().length() > MAX_ID_LENGTH) {
                throw new IllegalArgumentException("denied recipe id exceeds " + MAX_ID_LENGTH + " chars");
            }
        }

        @Override
        public int compareTo(DeniedRecipe other) {
            return ORDER.compare(this, other);
        }
    }

    public static final EffectivePolicy DEFAULT = new EffectivePolicy(
            BrewingMode.COEXIST, false, true, 7,
            6, 3, 20, true, true, true,
            50, 0.80, 1.20, true,
            true, 70, 1, true, 1000, 250,
            true, 1.5, 1.25,
            4096, 8,
            0,
            6.0, 60, 3, 8, 8.0,
            true,
            40, 15, 17, false, 1.0, 1.0, 1.0, 0.12, 0.25, 0.5, 1.0, 1.0,
            1.0, 0.03, 1.5, 5, 1.0,
            false, false, true, false,
            List.of());

    private static volatile EffectivePolicy server = DEFAULT;
    private static volatile long serverEpoch = 0L;
    private static volatile EffectivePolicy client = DEFAULT;
    private static volatile long clientEpoch = 0L;
    private static volatile Set<DeniedRecipe> serverDeniedSet = Set.of();
    private static volatile Set<DeniedRecipe> clientDeniedSet = Set.of();

    public EffectivePolicy {
        if (brewingMode == null) throw new IllegalArgumentException("brewingMode is null");
        checkInt("finishingSeconds", finishingSeconds, 5, 10);
        checkInt("maxBatchServings", maxBatchServings, 1, 6);
        checkInt("servingsPerVanillaReagent", servingsPerVanillaReagent, 1, 3);
        checkInt("fuelChargesPerBlazePowder", fuelChargesPerBlazePowder, 1, 100);
        checkInt("maxBrewDurationSeconds", maxBrewDurationSeconds, 20, 50);
        checkDouble("qualityDurationMin", qualityDurationMin, 0.50, 1.0);
        checkDouble("qualityDurationMax", qualityDurationMax, 1.0, 2.0);
        if (qualityDurationMin > qualityDurationMax) {
            throw new IllegalArgumentException("qualityDurationMin > qualityDurationMax");
        }
        checkInt("purificationQualityCap", purificationQualityCap, 35, 89);
        checkInt("maxPurificationsPerLineage", maxPurificationsPerLineage, 0, 3);
        checkInt("coolantCapacityMb", coolantCapacityMb, 0, 16000);
        checkInt("coolantPerGroupMb", coolantPerGroupMb, 0, 4000);
        checkDouble("maxAssistTimeMultiplier", maxAssistTimeMultiplier, 1.0, 1.5);
        checkDouble("maxAssistBandMultiplier", maxAssistBandMultiplier, 1.0, 1.25);
        checkInt("maxDiscoveryPairs", maxDiscoveryPairs, 0, 65536);
        checkInt("maxPlanSteps", maxPlanSteps, 1, 8);
        checkInt("completionExperience", completionExperience, 0, 10);
        checkDouble("maxStationDistance", maxStationDistance, 2.0, 16.0);
        checkInt("countInTicks", countInTicks, 20, 200);
        checkInt("inputBufferTicks", inputBufferTicks, 1, 10);
        checkInt("maxInputBufferTicks", maxInputBufferTicks, 1, 20);
        if (maxInputBufferTicks < inputBufferTicks) {
            maxInputBufferTicks = inputBufferTicks;
        }
        checkDouble("participantRange", participantRange, 3.0, 32.0);
        checkInt("unattendedGraceTicks", unattendedGraceTicks, 10, 200);
        checkInt("pourIntervalTicks", pourIntervalTicks, 4, 40);
        checkInt("fillIntervalTicks", fillIntervalTicks, 4, 40);
        checkDouble("stepTimeMultiplier", stepTimeMultiplier, 0.5, 2.0);
        checkDouble("restTimeMultiplier", restTimeMultiplier, 0.5, 2.0);
        checkDouble("temperatureBandMultiplier", temperatureBandMultiplier, 0.75, 1.25);
        checkDouble("settleCirculationMax", settleCirculationMax, 0.05, 0.25);
        checkDouble("settleTroubleMax", settleTroubleMax, 0.10, 0.45);
        checkDouble("restLossPerSecond", restLossPerSecond, 0.0, 1.0);
        checkDouble("mortarWorkMultiplier", mortarWorkMultiplier, 0.5, 2.0);
        checkDouble("mortarPenaltyMultiplier", mortarPenaltyMultiplier, 0.0, 2.0);
        checkDouble("alembicRunTimeMultiplier", alembicRunTimeMultiplier, 0.5, 2.0);
        checkDouble("alembicTransitionWidth", alembicTransitionWidth, 0.01, 0.08);
        checkDouble("alembicImpurityPenalty", alembicImpurityPenalty, 0.5, 3.0);
        checkInt("alembicMaxYieldPerGroup", alembicMaxYieldPerGroup, 1, 5);
        checkDouble("alembicReclaimTimeMultiplier", alembicReclaimTimeMultiplier, 0.5, 2.0);
        if (deniedRecipes == null) {
            deniedRecipes = List.of();
        } else {
            if (deniedRecipes.size() > MAX_DENIED_RECIPES) {
                throw new IllegalArgumentException("deniedRecipes exceeds " + MAX_DENIED_RECIPES);
            }
            List<DeniedRecipe> sorted = new ArrayList<>(new LinkedHashSet<>(deniedRecipes));
            sorted.sort(DeniedRecipe.ORDER);
            deniedRecipes = List.copyOf(sorted);
        }
    }

    public static EffectivePolicy server() {
        return server;
    }

    public static long serverEpoch() {
        return serverEpoch;
    }

    public static EffectivePolicy client() {
        return client;
    }

    public static long clientEpoch() {
        return clientEpoch;
    }

    public static boolean clientReady() {
        return clientEpoch > 0L;
    }

    public static EffectivePolicy forSide(boolean clientSide) {
        return clientSide ? client : server;
    }

    public static void activateServer(long epoch, EffectivePolicy policy) {
        server = policy;
        serverEpoch = epoch;
        serverDeniedSet = Set.copyOf(policy.deniedRecipes());
    }

    public static void resetServer() {
        server = DEFAULT;
        serverEpoch = 0L;
        serverDeniedSet = Set.of();
    }

    public static void activateClient(long epoch, EffectivePolicy policy) {
        client = policy;
        clientEpoch = epoch;
        clientDeniedSet = Set.copyOf(policy.deniedRecipes());
    }

    public static void resetClient() {
        client = DEFAULT;
        clientEpoch = 0L;
        clientDeniedSet = Set.of();
    }

    public boolean disabled() {
        return brewingMode == BrewingMode.DISABLED;
    }

    public int coolantFor(int groups) {
        if (coolantCapacityMb <= 0) return 0;
        return Math.min(coolantCapacityMb, Math.max(0, coolantPerGroupMb) * Math.max(0, groups));
    }

    public int effectiveMaxInputBufferTicks() {
        return Math.max(inputBufferTicks, maxInputBufferTicks);
    }

    public boolean isRecipeDenied(ResourceLocation recipeType, ResourceLocation recipeId) {
        if (recipeType == null || recipeId == null || deniedRecipes.isEmpty()) return false;
        DeniedRecipe key = new DeniedRecipe(recipeType, recipeId);
        if (this == server) return serverDeniedSet.contains(key);
        if (this == client) return clientDeniedSet.contains(key);
        return deniedRecipes.contains(key);
    }

    public boolean isInfusionDenied(ResourceLocation recipeId) {
        return isRecipeDenied(TYPE_INFUSION, recipeId);
    }

    public boolean isDistillationDenied(ResourceLocation recipeId) {
        return isRecipeDenied(TYPE_DISTILLATION, recipeId);
    }

    public boolean isReclamationDenied(ResourceLocation recipeId) {
        return isRecipeDenied(TYPE_RECLAMATION, recipeId);
    }

    public static EffectivePolicy fromServerConfig(List<DeniedRecipe> deniedRecipes) {
        boolean modListReady = ModList.get() != null;
        boolean smithing = modListReady && ModList.get().isLoaded("immersive_smithing") && CommonConfig.smithingEnabled();
        boolean tanning = modListReady && ModList.get().isLoaded("immersive_tanning") && CommonConfig.tanningEnabled();
        boolean enchanting = CommonConfig.enchantingEnabled();
        boolean curios = com.otectus.immersivebrewing.integration.curios.CuriosCarrierCompat.available();
        return fromServerConfig(smithing, tanning, enchanting, curios, deniedRecipes);
    }

    public static EffectivePolicy fromServerConfig(
            boolean smithingAvailable,
            boolean tanningAvailable,
            boolean enchantingAvailable,
            boolean curiosAvailable,
            List<DeniedRecipe> deniedRecipes) {
        return new EffectivePolicy(
                ServerConfig.brewingMode(),
                ServerConfig.get(ServerConfig.REPLACE_MODIFIERS),
                ServerConfig.get(ServerConfig.QUICK_FINISHING),
                ServerConfig.clampedInt(ServerConfig.FINISHING_SECONDS, 5, 10),
                ServerConfig.maxBatchServings(),
                ServerConfig.servingsPerVanillaReagent(),
                ServerConfig.fuelChargesPerBlazePowder(),
                ServerConfig.get(ServerConfig.ALLOW_WATER_FLUID_FILLING),
                ServerConfig.get(ServerConfig.ALLOW_AUTOMATION_INPUTS),
                ServerConfig.get(ServerConfig.ALLOW_AUTOMATION_OUTPUTS),
                ServerConfig.clampedInt(ServerConfig.MAX_BREW_DURATION_SECONDS, 20, 50),
                ServerConfig.qualityDurationMin(),
                ServerConfig.qualityDurationMax(),
                ServerConfig.qualityAffectsDrinkTime(),
                ServerConfig.get(ServerConfig.ALLOW_PURIFICATION),
                ServerConfig.clampedInt(ServerConfig.PURIFICATION_QUALITY_CAP, 35, 89),
                ServerConfig.clampedInt(ServerConfig.MAX_PURIFICATIONS_PER_LINEAGE, 0, 3),
                ServerConfig.get(ServerConfig.ALLOW_RECLAMATION),
                ServerConfig.clampedInt(ServerConfig.COOLANT_CAPACITY_MB, 0, 16000),
                ServerConfig.clampedInt(ServerConfig.COOLANT_PER_GROUP_MB, 0, 4000),
                ServerConfig.get(ServerConfig.ALLOW_ASSISTED_CONTROLS),
                ServerConfig.finiteDouble(ServerConfig.MAX_ASSIST_TIME_MULTIPLIER, 1.0, 1.5),
                ServerConfig.finiteDouble(ServerConfig.MAX_ASSIST_BAND_MULTIPLIER, 1.0, 1.25),
                ServerConfig.clampedInt(ServerConfig.MAX_DISCOVERY_PAIRS, 0, 65536),
                ServerConfig.clampedInt(ServerConfig.MAX_PLAN_STEPS, 1, 8),
                ServerConfig.clampedInt(ServerConfig.COMPLETION_EXPERIENCE, 0, 10),
                ServerConfig.finiteDouble(ServerConfig.MAX_STATION_DISTANCE, 2.0, 16.0),
                ServerConfig.clampedInt(ServerConfig.COUNT_IN_TICKS, 20, 200),
                ServerConfig.inputBufferTicks(),
                ServerConfig.maxInputBufferTicks(),
                ServerConfig.finiteDouble(ServerConfig.PARTICIPANT_RANGE, 3.0, 32.0),
                ServerConfig.enableBuiltInCompat(),
                ServerConfig.unattendedGraceTicks(),
                ServerConfig.pourIntervalTicks(),
                ServerConfig.fillIntervalTicks(),
                ServerConfig.applyReactionBudget(),
                ServerConfig.stepTimeMultiplier(),
                ServerConfig.restTimeMultiplier(),
                ServerConfig.temperatureBandMultiplier(),
                ServerConfig.settleCirculationMax(),
                ServerConfig.settleTroubleMax(),
                ServerConfig.restLossPerSecond(),
                ServerConfig.mortarWorkMultiplier(),
                ServerConfig.mortarPenaltyMultiplier(),
                ServerConfig.alembicRunTimeMultiplier(),
                ServerConfig.alembicTransitionWidth(),
                ServerConfig.alembicImpurityPenalty(),
                ServerConfig.alembicMaxYieldPerGroup(),
                ServerConfig.alembicReclaimTimeMultiplier(),
                smithingAvailable,
                tanningAvailable,
                enchantingAvailable,
                curiosAvailable,
                deniedRecipes);
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeUtf(brewingMode.name(), 32);
        buf.writeBoolean(replaceModifiers);
        buf.writeBoolean(quickFinishing);
        buf.writeVarInt(finishingSeconds);
        buf.writeVarInt(maxBatchServings);
        buf.writeVarInt(servingsPerVanillaReagent);
        buf.writeVarInt(fuelChargesPerBlazePowder);
        buf.writeBoolean(allowWaterFluidFilling);
        buf.writeBoolean(allowAutomationInputs);
        buf.writeBoolean(allowAutomationOutputs);
        buf.writeVarInt(maxBrewDurationSeconds);
        buf.writeDouble(qualityDurationMin);
        buf.writeDouble(qualityDurationMax);
        buf.writeBoolean(qualityAffectsDrinkTime);
        buf.writeBoolean(allowPurification);
        buf.writeVarInt(purificationQualityCap);
        buf.writeVarInt(maxPurificationsPerLineage);
        buf.writeBoolean(allowReclamation);
        buf.writeVarInt(coolantCapacityMb);
        buf.writeVarInt(coolantPerGroupMb);
        buf.writeBoolean(allowAssistedControls);
        buf.writeDouble(maxAssistTimeMultiplier);
        buf.writeDouble(maxAssistBandMultiplier);
        buf.writeVarInt(maxDiscoveryPairs);
        buf.writeVarInt(maxPlanSteps);
        buf.writeVarInt(completionExperience);
        buf.writeDouble(maxStationDistance);
        buf.writeVarInt(countInTicks);
        buf.writeVarInt(inputBufferTicks);
        buf.writeVarInt(maxInputBufferTicks);
        buf.writeDouble(participantRange);
        buf.writeBoolean(enableBuiltInCompat);
        buf.writeVarInt(unattendedGraceTicks);
        buf.writeVarInt(pourIntervalTicks);
        buf.writeVarInt(fillIntervalTicks);
        buf.writeBoolean(applyReactionBudget);
        buf.writeDouble(stepTimeMultiplier);
        buf.writeDouble(restTimeMultiplier);
        buf.writeDouble(temperatureBandMultiplier);
        buf.writeDouble(settleCirculationMax);
        buf.writeDouble(settleTroubleMax);
        buf.writeDouble(restLossPerSecond);
        buf.writeDouble(mortarWorkMultiplier);
        buf.writeDouble(mortarPenaltyMultiplier);
        buf.writeDouble(alembicRunTimeMultiplier);
        buf.writeDouble(alembicTransitionWidth);
        buf.writeDouble(alembicImpurityPenalty);
        buf.writeVarInt(alembicMaxYieldPerGroup);
        buf.writeDouble(alembicReclaimTimeMultiplier);
        buf.writeBoolean(smithingAvailable);
        buf.writeBoolean(tanningAvailable);
        buf.writeBoolean(enchantingAvailable);
        buf.writeBoolean(curiosAvailable);
        buf.writeVarInt(deniedRecipes.size());
        for (DeniedRecipe denied : deniedRecipes) {
            buf.writeUtf(denied.recipeType().toString(), MAX_ID_LENGTH);
            buf.writeUtf(denied.recipeId().toString(), MAX_ID_LENGTH);
        }
    }

    public static EffectivePolicy read(FriendlyByteBuf buf) {
        String modeName = buf.readUtf(32);
        BrewingMode mode;
        try {
            mode = BrewingMode.valueOf(modeName);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("unknown BrewingMode: " + modeName);
        }
        boolean replaceModifiers = buf.readBoolean();
        boolean quickFinishing = buf.readBoolean();
        int finishingSeconds = buf.readVarInt();
        int maxBatchServings = buf.readVarInt();
        int servingsPerVanillaReagent = buf.readVarInt();
        int fuelChargesPerBlazePowder = buf.readVarInt();
        boolean allowWaterFluidFilling = buf.readBoolean();
        boolean allowAutomationInputs = buf.readBoolean();
        boolean allowAutomationOutputs = buf.readBoolean();
        int maxBrewDurationSeconds = buf.readVarInt();
        double qualityDurationMin = buf.readDouble();
        double qualityDurationMax = buf.readDouble();
        boolean qualityAffectsDrinkTime = buf.readBoolean();
        boolean allowPurification = buf.readBoolean();
        int purificationQualityCap = buf.readVarInt();
        int maxPurificationsPerLineage = buf.readVarInt();
        boolean allowReclamation = buf.readBoolean();
        int coolantCapacityMb = buf.readVarInt();
        int coolantPerGroupMb = buf.readVarInt();
        boolean allowAssistedControls = buf.readBoolean();
        double maxAssistTimeMultiplier = buf.readDouble();
        double maxAssistBandMultiplier = buf.readDouble();
        int maxDiscoveryPairs = buf.readVarInt();
        int maxPlanSteps = buf.readVarInt();
        int completionExperience = buf.readVarInt();
        double maxStationDistance = buf.readDouble();
        int countInTicks = buf.readVarInt();
        int inputBufferTicks = buf.readVarInt();
        int maxInputBufferTicks = buf.readVarInt();
        double participantRange = buf.readDouble();
        boolean enableBuiltInCompat = buf.readBoolean();
        int unattendedGraceTicks = buf.readVarInt();
        int pourIntervalTicks = buf.readVarInt();
        int fillIntervalTicks = buf.readVarInt();
        boolean applyReactionBudget = buf.readBoolean();
        double stepTimeMultiplier = buf.readDouble();
        double restTimeMultiplier = buf.readDouble();
        double temperatureBandMultiplier = buf.readDouble();
        double settleCirculationMax = buf.readDouble();
        double settleTroubleMax = buf.readDouble();
        double restLossPerSecond = buf.readDouble();
        double mortarWorkMultiplier = buf.readDouble();
        double mortarPenaltyMultiplier = buf.readDouble();
        double alembicRunTimeMultiplier = buf.readDouble();
        double alembicTransitionWidth = buf.readDouble();
        double alembicImpurityPenalty = buf.readDouble();
        int alembicMaxYieldPerGroup = buf.readVarInt();
        double alembicReclaimTimeMultiplier = buf.readDouble();
        boolean smithingAvailable = buf.readBoolean();
        boolean tanningAvailable = buf.readBoolean();
        boolean enchantingAvailable = buf.readBoolean();
        boolean curiosAvailable = buf.readBoolean();
        int deniedCount = buf.readVarInt();
        if (deniedCount < 0 || deniedCount > MAX_DENIED_RECIPES) {
            throw new IllegalArgumentException("denied recipe count out of bounds: " + deniedCount);
        }
        List<DeniedRecipe> denied = new ArrayList<>(deniedCount);
        DeniedRecipe previous = null;
        for (int i = 0; i < deniedCount; i++) {
            ResourceLocation typeId = parseResourceId(buf.readUtf(MAX_ID_LENGTH), "denied recipe type");
            ResourceLocation recipeId = parseResourceId(buf.readUtf(MAX_ID_LENGTH), "denied recipe id");
            DeniedRecipe entry = new DeniedRecipe(typeId, recipeId);
            if (previous != null && previous.compareTo(entry) >= 0) {
                throw new IllegalArgumentException("denied recipes must be strictly sorted and unique");
            }
            denied.add(entry);
            previous = entry;
        }
        return new EffectivePolicy(
                mode, replaceModifiers, quickFinishing, finishingSeconds,
                maxBatchServings, servingsPerVanillaReagent, fuelChargesPerBlazePowder,
                allowWaterFluidFilling, allowAutomationInputs, allowAutomationOutputs,
                maxBrewDurationSeconds, qualityDurationMin, qualityDurationMax, qualityAffectsDrinkTime,
                allowPurification, purificationQualityCap, maxPurificationsPerLineage, allowReclamation,
                coolantCapacityMb, coolantPerGroupMb,
                allowAssistedControls, maxAssistTimeMultiplier, maxAssistBandMultiplier,
                maxDiscoveryPairs, maxPlanSteps, completionExperience,
                maxStationDistance, countInTicks, inputBufferTicks, maxInputBufferTicks, participantRange,
                enableBuiltInCompat,
                unattendedGraceTicks, pourIntervalTicks, fillIntervalTicks, applyReactionBudget,
                stepTimeMultiplier, restTimeMultiplier, temperatureBandMultiplier,
                settleCirculationMax, settleTroubleMax, restLossPerSecond,
                mortarWorkMultiplier, mortarPenaltyMultiplier,
                alembicRunTimeMultiplier, alembicTransitionWidth, alembicImpurityPenalty,
                alembicMaxYieldPerGroup, alembicReclaimTimeMultiplier,
                smithingAvailable, tanningAvailable, enchantingAvailable, curiosAvailable,
                denied);
    }

    private static ResourceLocation parseResourceId(String raw, String field) {
        ResourceLocation id = ResourceLocation.tryParse(raw);
        if (id == null) throw new IllegalArgumentException("invalid " + field + ": " + raw);
        return id;
    }

    private static void checkInt(String name, int v, int min, int max) {
        if (v < min || v > max) {
            throw new IllegalArgumentException(name + " out of range [" + min + ", " + max + "]: " + v);
        }
    }

    private static void checkDouble(String name, double v, double min, double max) {
        if (!Double.isFinite(v) || v < min || v > max) {
            throw new IllegalArgumentException(name + " out of range [" + min + ", " + max + "]: " + v);
        }
    }
}
