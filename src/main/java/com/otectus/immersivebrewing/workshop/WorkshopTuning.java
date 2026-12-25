package com.otectus.immersivebrewing.workshop;

import com.otectus.immersivebrewing.config.ServerConfig;
import com.otectus.immersivebrewing.data.BrewingDefinitions;
import com.otectus.immersivebrewing.data.ProfileSelector;
import com.otectus.immersivebrewing.data.ReagentProfile;
import com.otectus.immersivebrewing.minigame.Credit;
import com.otectus.immersivebrewing.recipe.BrewPlan;

/**
 * Pure tuning resolver for all three productive workstations (§4.4).
 *
 * <p>Resolution order is strictly:
 * <ol>
 *   <li>workshop profile (or translated fallback),</li>
 *   <li>global server multipliers/budgets,</li>
 *   <li>server-approved assistance bounds last.</li>
 * </ol>
 *
 * <p>Once a job starts, its resolved {@code Setup} is saved into the process NBT; running processes never read live
 * configuration again. Pure parameter-taking overloads allow deterministic unit testing without Forge config specs.
 */
public final class WorkshopTuning {

    /** Server-approved assistance multipliers (1.0/1.0 when disabled or unrequested). */
    public record Assist(double time, double band) {
        public static final Assist NONE = new Assist(1.0, 1.0);
    }

    /** Explicit Kettle global tuning parameters. */
    public record KettleParams(
            boolean applyReactionBudget,
            int maxBrewDurationSeconds,
            double stepTimeMultiplier,
            double restTimeMultiplier,
            double temperatureBandMultiplier,
            double settleCirculationMax,
            double settleTroubleMax,
            double restLossPerSecond) {
        public static final KettleParams DEFAULTS = new KettleParams(
                false, 90, 1.0, 1.0, 1.0,
                KettleProcess.CALM, KettleProcess.SETTLED, KettleProcess.DEFAULT_REST_LOSS_PER_SECOND);

        public static KettleParams fromServerConfig() {
            return new KettleParams(
                    ServerConfig.applyReactionBudget(),
                    ServerConfig.get(ServerConfig.MAX_BREW_DURATION_SECONDS),
                    ServerConfig.stepTimeMultiplier(),
                    ServerConfig.restTimeMultiplier(),
                    ServerConfig.temperatureBandMultiplier(),
                    ServerConfig.settleCirculationMax(),
                    ServerConfig.settleTroubleMax(),
                    ServerConfig.restLossPerSecond());
        }
    }

    /** Explicit Mortar global tuning parameters. */
    public record MortarParams(double workMultiplier, double penaltyMultiplier) {
        public static final MortarParams DEFAULTS = new MortarParams(1.0, 1.0);

        public static MortarParams fromServerConfig() {
            return new MortarParams(
                    ServerConfig.mortarWorkMultiplier(),
                    ServerConfig.mortarPenaltyMultiplier());
        }
    }

    /** Explicit Alembic global tuning parameters. */
    public record AlembicParams(
            double runTimeMultiplier,
            double transitionWidth,
            double impurityPenalty,
            int maxYieldPerGroup,
            double reclaimTimeMultiplier) {
        public static final AlembicParams DEFAULTS = new AlembicParams(
                1.0, AlembicProcess.TRANSITION, AlembicProcess.DEFAULT_IMPURITY_PENALTY, 5, 1.0);

        public static AlembicParams fromServerConfig() {
            return new AlembicParams(
                    ServerConfig.alembicRunTimeMultiplier(),
                    ServerConfig.alembicTransitionWidth(),
                    ServerConfig.alembicImpurityPenalty(),
                    ServerConfig.alembicMaxYieldPerGroup(),
                    ServerConfig.alembicReclaimTimeMultiplier());
        }
    }

    /**
     * Clamps a client assistance request against server limits, rejecting nonfinite inputs and returning
     * {@link Assist#NONE} whenever assisted controls are disabled.
     */
    public static Assist clampAssist(boolean allowAssisted, double requestedTime, double requestedBand,
                                     double maxTime, double maxBand) {
        if (!allowAssisted) return Assist.NONE;
        double safeMaxTime = Double.isFinite(maxTime) ? Credit.clamp(maxTime, 1.0, 1.5) : 1.0;
        double safeMaxBand = Double.isFinite(maxBand) ? Credit.clamp(maxBand, 1.0, 1.25) : 1.0;
        double time = Double.isFinite(requestedTime) ? Credit.clamp(requestedTime, 1.0, safeMaxTime) : 1.0;
        double band = Double.isFinite(requestedBand) ? Credit.clamp(requestedBand, 1.0, safeMaxBand) : 1.0;
        return new Assist(time, band);
    }

    /** Clamps a client assistance request using the current {@link ServerConfig}. */
    public static Assist approveAssist(double requestedTime, double requestedBand) {
        return clampAssist(
                ServerConfig.get(ServerConfig.ALLOW_ASSISTED_CONTROLS),
                requestedTime, requestedBand,
                ServerConfig.get(ServerConfig.MAX_ASSIST_TIME_MULTIPLIER),
                ServerConfig.get(ServerConfig.MAX_ASSIST_BAND_MULTIPLIER));
    }

    // ---- Kettle ----

    /** Resolves a Kettle setup from profile, explicit global params, and approved assist. */
    public static KettleProcess.Setup kettleSetup(
            WorkshopProfiles.BrewingSpec brewing,
            double[] cooling,
            double[] kick,
            String profileId,
            int generation,
            KettleParams params,
            Assist assist) {
        int steps = Math.max(1, Math.min(KettleProcess.MAX_STEPS, cooling.length));
        KettleParams p = params == null ? KettleParams.DEFAULTS : params;
        Assist a = assist == null ? Assist.NONE : assist;

        // 1. Step time: profile -> stepTimeMultiplier (clamp 3..30) -> optional reaction budget (before help) -> approvedTime (clamp 3..30).
        double stepSeconds = Credit.clamp(brewing.stepSeconds() * p.stepTimeMultiplier(), 3.0, 30.0);
        if (p.applyReactionBudget()) {
            double budgetPerStep = Math.max(3.0, (double) Math.max(1, p.maxBrewDurationSeconds()) / steps);
            stepSeconds = Math.min(stepSeconds, budgetPerStep);
        }
        stepSeconds = Credit.clamp(stepSeconds * a.time(), 3.0, 30.0);

        // 2. Rest time: profile -> restTimeMultiplier (clamp 1..10).
        double restSeconds = Credit.clamp(brewing.restSeconds() * p.restTimeMultiplier(), 1.0, 10.0);

        // 3. Temperature bands: scale both ideal and workable deltas around ideal midpoint by temperatureBandMultiplier * approvedBand.
        double center = (brewing.idealLow() + brewing.idealHigh()) * 0.5;
        double bandScale = Credit.clamp(p.temperatureBandMultiplier(), 0.75, 1.5) * Credit.clamp(a.band(), 1.0, 1.25);
        double halfIdeal = Math.max(0.03, ((brewing.idealHigh() - brewing.idealLow()) * 0.5) * bandScale);
        double idealLow = Credit.clamp(center - halfIdeal, 0.20, 0.89);
        double idealHigh = Credit.clamp(center + halfIdeal, 0.26, 0.95);
        if (idealHigh - idealLow < 0.06) {
            idealHigh = Math.min(0.95, idealLow + 0.06);
            idealLow = Math.max(0.20, idealHigh - 0.06);
        }
        double workHalfLow = Math.max(0.0, center - brewing.workLow()) * bandScale;
        double workHalfHigh = Math.max(0.0, brewing.workHigh() - center) * bandScale;
        double workLow = Credit.clamp(center - workHalfLow, 0.15, idealLow);
        double workHigh = Credit.clamp(center + workHalfHigh, idealHigh, 0.98);

        return new KettleProcess.Setup(
                brewing.familyDef(),
                idealLow, idealHigh,
                workLow, workHigh,
                brewing.inertia(),
                stepSeconds, restSeconds,
                cooling, kick,
                profileId, generation,
                p.settleCirculationMax(),
                p.settleTroubleMax(),
                p.restLossPerSecond());
    }

    /** Resolves a Kettle setup for a concrete {@link BrewPlan} using the active {@link ServerConfig}. */
    public static KettleProcess.Setup kettleSetup(
            BrewPlan plan,
            WorkshopProfiles.BrewingSpec brewing,
            BrewingDefinitions defs,
            Assist approved) {
        return kettleSetup(plan, brewing, defs, KettleParams.fromServerConfig(), approved);
    }

    /** Pure overload resolving a Kettle setup for a {@link BrewPlan} with explicit params. */
    public static KettleProcess.Setup kettleSetup(
            BrewPlan plan,
            WorkshopProfiles.BrewingSpec brewing,
            BrewingDefinitions defs,
            KettleParams params,
            Assist approved) {
        int n = Math.min(KettleProcess.MAX_STEPS, plan.steps().size());
        double[] cooling = new double[n];
        double[] kick = new double[n];
        for (int i = 0; i < n; i++) {
            BrewPlan.Step s = plan.steps().get(i);
            ProfileSelector.Choice<ReagentProfile> choice = defs.reagentProfile(s.reagent(), s.source(), s.spec().preparationProfile());
            ReagentProfile.Reaction reaction = choice != null ? choice.value().reaction() : ReagentProfile.Reaction.DEFAULT;
            cooling[i] = reaction.additionCooling();
            kick[i] = Math.min(1.0, brewing.familyDef().doseKick() * reaction.sensitivity());
        }
        return kettleSetup(brewing, cooling, kick, plan.brewProfile().toString(), defs.generation(), params, approved);
    }

    /**
     * Nominal active reaction duration in seconds (distinct from heating, waiting for a dose, resting and filling).
     * With {@code applyReactionBudget=true}, an 8-step recipe under a 20 s budget hits the 3 s/step floor and reports
     * 24 nominal seconds.
     */
    public static int nominalKettleSeconds(KettleProcess.Setup setup) {
        return Math.max(1, (int) Math.round(setup.steps() * setup.stepSeconds()));
    }

    /** Convenience estimate for UI and diagnostics from a plan and live server parameters. */
    public static int nominalKettleSeconds(BrewPlan plan, BrewingDefinitions defs, KettleParams params, Assist approved) {
        var brewing = WorkshopProfiles.brewing(plan.brewProfile(), defs).value();
        return nominalKettleSeconds(kettleSetup(plan, brewing, defs, params, approved));
    }

    // ---- Mortar ----

    /** Resolves a Mortar setup from profile, explicit global params, and approved assist. */
    public static MortarProcess.Setup mortarSetup(
            WorkshopProfiles.Resolved<WorkshopProfile.Preparation> prep,
            int units,
            int dataGeneration,
            MortarParams params,
            Assist assist) {
        WorkshopProfile.Preparation p = prep.value();
        MortarParams mp = params == null ? MortarParams.DEFAULTS : params;
        Assist a = assist == null ? Assist.NONE : assist;

        double workScale = Credit.clamp((1.0 / p.requiredWork()) / (Credit.clamp(mp.workMultiplier(), 0.5, 2.0) * Credit.clamp(a.time(), 1.0, 1.5)), 0.25, 4.0);
        double mid = (p.usefulLow() + p.usefulHigh()) * 0.5;
        double half = ((p.usefulHigh() - p.usefulLow()) * 0.5) * Credit.clamp(a.band(), 1.0, 1.25);
        double usefulLow = Credit.clamp(mid - half, 0.05, 0.90);
        double usefulHigh = Credit.clamp(mid + half, usefulLow + 0.05, 1.0);

        return new MortarProcess.Setup(
                p.material(),
                units,
                p.endpointLow(),
                p.endpointHigh(),
                p.overworkStarts(),
                usefulLow,
                usefulHigh,
                workScale,
                p.maxWorkPerTick(),
                MortarProcess.operations(p.operations()),
                prep.source(),
                dataGeneration,
                mp.penaltyMultiplier());
    }

    /** Resolves a Mortar setup using the active {@link ServerConfig}. */
    public static MortarProcess.Setup mortarSetup(
            WorkshopProfiles.Resolved<WorkshopProfile.Preparation> prep,
            int units,
            int dataGeneration,
            Assist approved) {
        return mortarSetup(prep, units, dataGeneration, MortarParams.fromServerConfig(), approved);
    }

    // ---- Alembic ----

    /** Effective purification yield per group: min(recipeYield, maxYieldPerGroup, groupSize - 1), at least 1. */
    public static int effectiveYield(int recipeYield, int groupSize, int maxYieldPerGroup) {
        int capBySacrifice = Math.max(1, groupSize - 1);
        return Math.max(1, Math.min(recipeYield, Math.min(Math.max(1, maxYieldPerGroup), capBySacrifice)));
    }

    /** Effective passive reclamation duration in ticks, clamped to 20..1200 (never assisted). */
    public static int reclaimTicks(int recipeTicks, double reclaimTimeMultiplier) {
        double mult = Double.isFinite(reclaimTimeMultiplier) ? Credit.clamp(reclaimTimeMultiplier, 0.5, 2.0) : 1.0;
        return Math.max(20, Math.min(1200, (int) Math.round(recipeTicks * mult)));
    }

    /** Resolves an Alembic setup from profile, explicit global params, and approved assist. */
    public static AlembicProcess.Setup alembicSetup(
            int groups,
            int groupSize,
            int recipeYield,
            int cap,
            int qualityIn,
            int coolantMb,
            WorkshopProfiles.Resolved<WorkshopProfile.Distillation> profile,
            AlembicParams params,
            Assist assist) {
        WorkshopProfile.Distillation d = profile.value();
        AlembicParams ap = params == null ? AlembicParams.DEFAULTS : params;
        Assist a = assist == null ? Assist.NONE : assist;

        int yield = effectiveYield(recipeYield, groupSize, ap.maxYieldPerGroup());
        double runSeconds = Credit.clamp(d.runSeconds() * Credit.clamp(ap.runTimeMultiplier(), 0.5, 2.0) * Credit.clamp(a.time(), 1.0, 1.5), 10.0, 60.0);
        double band = Credit.clamp(a.band(), 1.0, 1.25);

        double tHalf = 0.10 * band;
        double thermalLow = Credit.clamp(0.70 - tHalf, 0.20, 0.78);
        double thermalHigh = Credit.clamp(0.70 + tHalf, thermalLow + 0.05, 0.95);

        double cHalf = 0.20 * band;
        double coolantLow = Credit.clamp(0.15 - cHalf, -0.40, 0.20);
        double coolantHigh = Credit.clamp(0.15 + cHalf, coolantLow + 0.10, 0.80);

        return new AlembicProcess.Setup(
                groups, groupSize, yield, cap, qualityIn, coolantMb,
                d.headsEnd(), d.tailsStart(), runSeconds, profile.source(),
                ap.transitionWidth(), ap.impurityPenalty(),
                thermalLow, thermalHigh, coolantLow, coolantHigh);
    }

    /** Resolves an Alembic setup using the active {@link ServerConfig}. */
    public static AlembicProcess.Setup alembicSetup(
            int groups,
            int groupSize,
            int recipeYield,
            int cap,
            int qualityIn,
            int coolantMb,
            WorkshopProfiles.Resolved<WorkshopProfile.Distillation> profile,
            Assist approved) {
        return alembicSetup(groups, groupSize, recipeYield, cap, qualityIn, coolantMb, profile, AlembicParams.fromServerConfig(), approved);
    }

    private WorkshopTuning() {}
}
