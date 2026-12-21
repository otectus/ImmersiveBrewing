package com.otectus.immersivebrewing.workshop;

import com.otectus.immersivebrewing.data.BrewingDefinitions;
import com.otectus.immersivebrewing.minigame.Credit;
import com.otectus.immersivebrewing.potion.QualityMath;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The hands-on kettle (handoff 7, 8, 11, 14): one deterministic, bounded, condition-driven process per batch, advanced
 * exactly once per server step by its block entity. There are no phase clocks, scheduled disturbances or participation
 * counts: progress comes only from the actual liquid state.
 *
 * <p>Physical state: a burner control (0..{@link #BURNER_STEPS}, 0 = off) drives a flame that follows promptly; the
 * liquid temperature follows the flame with thermal inertia that grows with the charged volume; circulation follows
 * accepted paddle displacement and coasts down when the paddle stops. A dose sets the undissolved fraction, which
 * paddle work under workable heat removes; the reaction step progresses at a rate set by temperature and dissolution.
 * The family's two trouble quantities (agitation and heat) make the material legible.
 *
 * <p>Workmanship {@code C = control(thermal, incorporation, dosing)} with the existing weights. Thermal and
 * incorporation are sampled per unit of reaction progress, never per idle tick, so waiting, reading or holding a
 * finished batch changes nothing, and extra stirring after a step completes can not raise the score. Dosing credits the
 * temperature at each addition.
 *
 * <p>Ownership is not here: portions are positions in the owning ledger's {@code inputs} list (same order), so the
 * process never holds a second copy of a potion.
 *
 * <p>Version 2 (the close-up workshop) adds the paddle's posture to the families whose cue names it
 * ({@link ReactionFamily#mixRate(double, double, double, double, double, boolean, double)}). A batch saved by version 1
 * keeps its version and its original rules until it is bottled; it is never rewritten into version 2.
 */
public final class KettleProcess {
    /** The rules new batches use (v3 adds snapshotted rest thresholds & decay rate). */
    public static final int VERSION = 3;
    /** The oldest saved process this build still reads and finishes under its own rules. */
    public static final int OLDEST = 1;
    public static final int BURNER_STEPS = 8;
    public static final int MAX_SERVINGS = 6;
    public static final int MAX_STEPS = 8;
    public static final int MAX_PARTICIPANTS = 5;
    public static final double DT = 0.05;
    /** Paddle speed, in pixels per second, that brings circulation to 1. */
    public static final double REF_SPEED_PX = 30.0;
    /** Default circulation at or below which the surface counts as calm for resting. */
    public static final double CALM = 0.12;
    /** Default total trouble at or below which the surface counts as settled for resting. */
    public static final double SETTLED = 0.25;
    /** Default fraction of rest progress lost per disturbed second. */
    public static final double DEFAULT_REST_LOSS_PER_SECOND = 0.5;

    public enum Stage { CHARGING, HEATING, REACTING, WAITING_DOSE, RESTING, READY }

    public enum Portion { STAGED, CHARGED, READY }

    /**
     * Parameters resolved when the batch began (handoff 13: a job records the resolved profile identity and the
     * parameters it needs, so a later data reload can not rewrite it into a different process).
     */
    public record Setup(ReactionFamilyDefinition familyDef, double idealLow, double idealHigh, double workLow, double workHigh, double inertia,
                        double stepSeconds, double restSeconds, double[] cooling, double[] kick, String profile, int generation,
                        double settleCirculationMax, double settleTroubleMax, double restLossPerSecond) {
        public Setup {
            if (familyDef == null) familyDef = ReactionFamilyDefinition.GENERIC;
            if (cooling.length != kick.length || cooling.length < 1 || cooling.length > MAX_STEPS) {
                throw new IllegalArgumentException("kettle setup needs 1.." + MAX_STEPS + " steps");
            }
            idealLow = Credit.clamp(idealLow, 0.2, 0.9);
            idealHigh = Credit.clamp(idealHigh, idealLow + 0.04, 0.95);
            workLow = Credit.clamp(workLow, 0.15, idealLow);
            workHigh = Credit.clamp(workHigh, idealHigh, 0.98);
            inertia = Credit.clamp(inertia, 0.5, 2.0);
            stepSeconds = Credit.clamp(stepSeconds, 3, 30);
            restSeconds = Credit.clamp(restSeconds, 1, 10);
            cooling = cooling.clone();
            kick = kick.clone();
            settleCirculationMax = Credit.clamp(settleCirculationMax, 0.05, 0.25);
            settleTroubleMax = Credit.clamp(settleTroubleMax, 0.10, 0.45);
            restLossPerSecond = Credit.clamp(restLossPerSecond, 0.0, 1.0);
        }

        public Setup(ReactionFamilyDefinition familyDef, double idealLow, double idealHigh, double workLow, double workHigh, double inertia,
                     double stepSeconds, double restSeconds, double[] cooling, double[] kick, String profile, int generation) {
            this(familyDef, idealLow, idealHigh, workLow, workHigh, inertia, stepSeconds, restSeconds, cooling, kick, profile, generation,
                    CALM, SETTLED, DEFAULT_REST_LOSS_PER_SECOND);
        }

        public Setup(ReactionFamily family, double idealLow, double idealHigh, double workLow, double workHigh, double inertia,
                     double stepSeconds, double restSeconds, double[] cooling, double[] kick, String profile, int generation) {
            this(ReactionFamilyDefinition.ofPreset(family), idealLow, idealHigh, workLow, workHigh, inertia, stepSeconds, restSeconds, cooling, kick,
                    profile, generation, CALM, SETTLED, DEFAULT_REST_LOSS_PER_SECOND);
        }

        public ReactionFamily family() {
            return familyDef.preset();
        }

        public ResourceLocation familyId() {
            return familyDef.id();
        }

        public int steps() {
            return cooling.length;
        }

        /** Highest temperature at which the brew counts as resting (off the boil). */
        public double restMax() {
            return Math.min(0.9, idealHigh + 0.04);
        }

        public CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putString("family", familyDef.serializedOrId());
            if (!familyDef.isUnmodifiedBuiltIn()) {
                t.put("familySpec", familyDef.saveSpec());
            }
            t.putDouble("idealLow", idealLow);
            t.putDouble("idealHigh", idealHigh);
            t.putDouble("workLow", workLow);
            t.putDouble("workHigh", workHigh);
            t.putDouble("inertia", inertia);
            t.putDouble("stepSeconds", stepSeconds);
            t.putDouble("restSeconds", restSeconds);
            t.putDouble("settleCirculationMax", settleCirculationMax);
            t.putDouble("settleTroubleMax", settleTroubleMax);
            t.putDouble("restLossPerSecond", restLossPerSecond);
            ListTag c = new ListTag();
            ListTag k = new ListTag();
            for (int i = 0; i < cooling.length; i++) {
                c.add(net.minecraft.nbt.DoubleTag.valueOf(cooling[i]));
                k.add(net.minecraft.nbt.DoubleTag.valueOf(kick[i]));
            }
            t.put("cooling", c);
            t.put("kick", k);
            t.putString("profile", profile);
            t.putInt("generation", generation);
            return t;
        }

        public static Setup load(CompoundTag t) {
            return load(t, null);
        }

        public static Setup load(CompoundTag t, @org.jetbrains.annotations.Nullable java.util.function.Function<ResourceLocation, ReactionFamilyDefinition> familyResolver) {
            ReactionFamilyDefinition familyDef;
            if (t.contains("familySpec")) {
                if (!t.contains("familySpec", Tag.TAG_COMPOUND)) {
                    throw new IllegalArgumentException("invalid familySpec tag type");
                }
                familyDef = ReactionFamilyDefinition.loadSpecValidated(t.getCompound("familySpec"));
            } else {
                String raw = t.getString("family");
                ReactionFamily builtIn = ReactionFamily.parse(raw);
                if (builtIn != null) {
                    familyDef = ReactionFamilyDefinition.ofPreset(builtIn);
                } else {
                    ResourceLocation id = ResourceLocation.tryParse(raw);
                    ReactionFamilyDefinition active;
                    if (id == null) {
                        active = null;
                    } else if (familyResolver != null) {
                        active = familyResolver.apply(id);
                    } else {
                        BrewingDefinitions defs = net.minecraftforge.fml.util.thread.EffectiveSide.get().isClient()
                                ? BrewingDefinitions.client() : BrewingDefinitions.server();
                        active = defs.reactionFamilies().get(id);
                    }
                    if (active == null) throw new IllegalArgumentException("unknown reaction family " + raw);
                    familyDef = active;
                }
            }
            ListTag c = t.getList("cooling", Tag.TAG_DOUBLE);
            ListTag k = t.getList("kick", Tag.TAG_DOUBLE);
            int n = Math.min(MAX_STEPS, Math.min(c.size(), k.size()));
            double[] cooling = new double[n];
            double[] kick = new double[n];
            for (int i = 0; i < n; i++) {
                cooling[i] = finite(c.getDouble(i), 0, 0.3);
                kick[i] = finite(k.getDouble(i), 0, 1);
            }
            double settleCirc = t.contains("settleCirculationMax", Tag.TAG_ANY_NUMERIC)
                    ? finite(t.getDouble("settleCirculationMax"), 0.05, 0.25) : CALM;
            double settleTrouble = t.contains("settleTroubleMax", Tag.TAG_ANY_NUMERIC)
                    ? finite(t.getDouble("settleTroubleMax"), 0.10, 0.45) : SETTLED;
            double restLoss = t.contains("restLossPerSecond", Tag.TAG_ANY_NUMERIC)
                    ? finite(t.getDouble("restLossPerSecond"), 0.0, 1.0) : DEFAULT_REST_LOSS_PER_SECOND;
            return new Setup(familyDef, finite(t.getDouble("idealLow"), 0, 1), finite(t.getDouble("idealHigh"), 0, 1),
                    finite(t.getDouble("workLow"), 0, 1), finite(t.getDouble("workHigh"), 0, 1), finite(t.getDouble("inertia"), 0.5, 2),
                    finite(t.getDouble("stepSeconds"), 3, 30), finite(t.getDouble("restSeconds"), 1, 10), cooling, kick,
                    t.getString("profile"), t.getInt("generation"), settleCirc, settleTrouble, restLoss);
        }
    }

    private final Setup setup;
    private final List<Integer> slots;
    private final List<Portion> portions;
    private int doses;
    private final double[] doseCredit = new double[MAX_STEPS];
    private int burner;
    private double flame;
    private double temp;
    private double circ;
    private double undissolved;
    private double mixTrouble;
    private double heatTrouble;
    private double progress;
    private double rest;
    private double thermalSum;
    private double thermalOver;
    private double thermalUnder;
    private double mixSum;
    private double weight;
    private boolean finalized;
    private int control = -1;
    private long ticks;
    private final List<UUID> participants = new ArrayList<>();
    /** The rules this batch runs under (its saved version). */
    private final int rules;

    private KettleProcess(Setup setup, List<Integer> slots, List<Portion> portions, int rules) {
        this.setup = setup;
        this.slots = slots;
        this.portions = portions;
        this.rules = rules;
    }

    /** A new batch: every serving staged in its rack position. */
    public static KettleProcess begin(Setup setup, int[] rackSlots, UUID brewer) {
        if (rackSlots.length < 1 || rackSlots.length > MAX_SERVINGS) throw new IllegalArgumentException("1.." + MAX_SERVINGS + " servings");
        boolean[] seen = new boolean[MAX_SERVINGS];
        List<Integer> slots = new ArrayList<>();
        List<Portion> portions = new ArrayList<>();
        for (int s : rackSlots) {
            if (s < 0 || s >= MAX_SERVINGS || seen[s]) throw new IllegalArgumentException("invalid or duplicate rack slot " + s);
            seen[s] = true;
            slots.add(s);
            portions.add(Portion.STAGED);
        }
        KettleProcess p = new KettleProcess(setup, slots, portions, VERSION);
        p.temp = 0.05;
        if (brewer != null) p.participants.add(brewer);
        return p;
    }

    public Setup setup() {
        return setup;
    }

    /** The rules this batch runs under: {@link #VERSION}, or an older version it was saved with. */
    public int rules() {
        return rules;
    }

    // ---- portions ----

    public int portions() {
        return portions.size();
    }

    public Portion portion(int i) {
        return portions.get(i);
    }

    public int slotOf(int i) {
        return slots.get(i);
    }

    /** The portion index reserved at a rack slot, or -1. */
    public int portionAtSlot(int slot) {
        for (int i = 0; i < slots.size(); i++) if (slots.get(i) == slot) return i;
        return -1;
    }

    public int count(Portion state) {
        int n = 0;
        for (Portion p : portions) if (p == state) n++;
        return n;
    }

    public boolean allCharged() {
        return count(Portion.STAGED) == 0;
    }

    /** Tips a staged serving into the vessel. Its cold liquid mixes into the warm charge. False when not staged. */
    public boolean pour(int i) {
        if (i < 0 || i >= portions.size() || portions.get(i) != Portion.STAGED || finalized) return false;
        int before = count(Portion.CHARGED);
        portions.set(i, Portion.CHARGED);
        temp = before == 0 ? Math.min(temp, 0.05) : (temp * before + 0.05) / (before + 1);
        circ = Math.min(1, circ + 0.25);
        return true;
    }

    /** Removes a bottled serving (the owner removed the same index from its inputs). */
    public void removePortion(int i) {
        if (portions.get(i) != Portion.READY) throw new IllegalStateException("only a ready portion can be bottled");
        portions.remove(i);
        slots.remove(i);
    }

    // ---- doses ----

    public int doses() {
        return doses;
    }

    /** Why the dose for {@code step} can not be tipped now (a translation key), or null when it can. */
    public String doseProblem(int step) {
        if (finalized) return "workshop.immersive_brewing.kettle.dose.done";
        if (step != doses) return step < doses ? "workshop.immersive_brewing.kettle.dose.added" : "workshop.immersive_brewing.kettle.dose.order";
        if (step >= setup.steps()) return "workshop.immersive_brewing.kettle.dose.added";
        if (!allCharged()) return "workshop.immersive_brewing.kettle.dose.charge_first";
        if (doses > 0 && progress < 1) return "workshop.immersive_brewing.kettle.dose.wait";
        return null;
    }

    /** Tips the next dose once (the owner moved nothing: the reserved stack stays owned for its by-product). */
    public boolean dose(int step) {
        if (doseProblem(step) != null) return false;
        doseCredit[step] = 0.55 + 0.45 * Credit.band(temp, setup.workLow(), setup.workHigh(), 0.18);
        temp = Math.max(0.02, temp - setup.cooling()[step]);
        undissolved = 1.0;
        mixTrouble = Math.min(1, mixTrouble + setup.kick()[step]);
        progress = 0;
        rest = 0;
        doses++;
        return true;
    }

    // ---- controls ----

    public int burner() {
        return burner;
    }

    public boolean setBurner(int value) {
        int v = Math.max(0, Math.min(BURNER_STEPS, value));
        if (v == burner) return false;
        burner = v;
        return true;
    }

    // ---- stepping ----

    public Stage stage() {
        if (count(Portion.STAGED) > 0) return Stage.CHARGING;
        if (finalized) return Stage.READY;
        if (doses == 0) return Stage.HEATING;
        if (progress < 1) return Stage.REACTING;
        if (doses < setup.steps()) return Stage.WAITING_DOSE;
        return Stage.RESTING;
    }

    /**
     * One 50 ms server step. {@code stirPx} is the paddle displacement credited this step (already bounded by
     * {@link ToolTrack}); {@code broad} its recent breadth.
     */
    public void tick(double stirPx, double broad) {
        tick(stirPx, broad, 0);
    }

    /** {@link #tick(double, double)} with the recent share of strokes swept along the bottom (version 2 rules only). */
    public void tick(double stirPx, double broad, double depth) {
        ticks++;
        int charged = count(Portion.CHARGED) + count(Portion.READY);
        flame += (burner / (double) BURNER_STEPS - flame) * Math.min(1, 8 * DT);
        if (charged == 0) {
            temp = 0.05;
            circ = 0;
            return;
        }
        double k = 0.42 / (setup.inertia() * (0.75 + 0.07 * charged));
        double equilibrium = Math.max(0.05, flame);
        temp = Credit.clamp01(temp + (equilibrium - temp) * k * DT);

        double speed = stirPx / DT;
        double target = Math.min(1, speed / REF_SPEED_PX);
        circ = stirPx > 0 ? circ + (target - circ) * Math.min(1, 4 * DT) : circ * (1 - Math.min(1, 0.9 * DT));
        if (circ < 1e-4) circ = 0;

        Stage stage = stage();
        boolean reacting = stage == Stage.REACTING;
        double tf = thermalFactor(temp);
        if (undissolved > 0) {
            // Paddle work dissolves fastest; convection alone still finishes the job slowly, even in a cooling brew.
            double dissolve = stirPx * 0.02 * (0.3 + 0.7 * tf) + 0.035 * Math.max(0.25, tf) * DT;
            undissolved = Math.max(0, undissolved - dissolve);
        }
        double calmLimit = rules >= 3 ? setup.settleCirculationMax() : CALM;
        double mixRate = rules >= 3
                ? setup.familyDef().mixRate(circ, temp, undissolved, broad, mixTrouble, reacting, depth, calmLimit)
                : (rules >= 2
                        ? setup.familyDef().mixRate(circ, temp, undissolved, broad, mixTrouble, reacting, depth)
                        : setup.familyDef().mixRate(circ, temp, undissolved, broad, mixTrouble, reacting));
        mixTrouble = Credit.clamp01(mixTrouble + mixRate * DT);
        heatTrouble = Credit.clamp01(heatTrouble + setup.familyDef().heatRate(temp, heatTrouble) * DT);

        if (reacting) {
            double rate = tf * (1 - 0.65 * undissolved) / setup.stepSeconds();
            double dp = Math.min(1 - progress, rate * DT);
            if (dp > 0) {
                double band = Credit.band(temp, setup.idealLow(), setup.idealHigh(), 0.12);
                thermalSum += band * dp;
                if (temp > setup.idealHigh()) thermalOver += (1 - band) * dp;
                else if (temp < setup.idealLow()) thermalUnder += (1 - band) * dp;
                mixSum += Credit.below(mixTrouble, 0.2, 0.7) * dp;
                weight += dp;
                progress += dp;
            }
            if (progress >= 1 - 1e-9) progress = 1;
        } else if (stage == Stage.RESTING) {
            boolean calm = isCalmForRest();
            double loss = rules >= 3 ? setup.restLossPerSecond() : DEFAULT_REST_LOSS_PER_SECOND;
            rest = calm ? Math.min(1, rest + DT / setup.restSeconds()) : Math.max(0, rest - loss * DT);
        }
    }

    /** Single predicate shared by tick, cues and snapshots for calm resting eligibility. */
    public boolean isCalmForRest() {
        double circMax = rules >= 3 ? setup.settleCirculationMax() : CALM;
        double troubleMax = rules >= 3 ? setup.settleTroubleMax() : SETTLED;
        return circ <= circMax && temp <= setup.restMax() && trouble() <= troubleMax && burner <= 2;
    }

    /** First unmet rest condition in strict order: heat -> circulation -> trouble (empty string when calm). */
    public String restBlocker() {
        if (burner > 2 || temp > setup.restMax()) return "heat";
        double circMax = rules >= 3 ? setup.settleCirculationMax() : CALM;
        if (circ > circMax) return "circulation";
        double troubleMax = rules >= 3 ? setup.settleTroubleMax() : SETTLED;
        if (trouble() > troubleMax) return "trouble";
        return "";
    }

    /** How strongly the current temperature drives the reaction: none when cold, full in the workable band. */
    double thermalFactor(double t) {
        if (t < 0.2) return 0;
        if (t < setup.workLow()) return (t - 0.2) / Math.max(1e-6, setup.workLow() - 0.2);
        if (t <= setup.workHigh()) return 1;
        return Math.max(0.6, 1 - (t - setup.workHigh()) * 1.5);
    }

    /** The chemistry is done and the surface has rested: the station may commit the outputs now. */
    public boolean readyToFinalize() {
        return !finalized && stage() == Stage.RESTING && rest >= 1;
    }

    /** Freezes workmanship and marks every charged serving ready (the owner has written the finished stacks). */
    public int finalizeControl() {
        if (control < 0) control = computeControl();
        return control;
    }

    public void markFinalized() {
        finalizeControl();
        finalized = true;
        for (int i = 0; i < portions.size(); i++) if (portions.get(i) == Portion.CHARGED) portions.set(i, Portion.READY);
        burner = 0;
    }

    public boolean finalized() {
        return finalized;
    }

    public int computeControl() {
        return QualityMath.control(thermal(), incorporation(), dosing());
    }

    public double thermal() {
        return weight <= 0 ? 0 : thermalSum / weight;
    }

    public double incorporation() {
        return weight <= 0 ? 0 : mixSum / weight;
    }

    public double dosing() {
        if (setup.steps() == 0) return 0;
        double s = 0;
        for (int i = 0; i < setup.steps(); i++) s += doseCredit[i];
        return s / setup.steps();
    }

    /**
     * The single most useful observation for the batch journal (handoff 10: explain the largest actionable mistake, not
     * a wall of scores). A translation key.
     */
    public String tipKey() {
        double heatLoss = 0.40 * (1 - thermal());
        double mixLoss = 0.35 * (1 - incorporation());
        double doseLoss = 0.25 * (1 - dosing());
        double worst = Math.max(heatLoss, Math.max(mixLoss, doseLoss));
        if (worst < 0.02) {
            return setup.familyDef().isUnmodifiedBuiltIn()
                    ? "tip.immersive_brewing.workshop.kettle.clean." + setup.family().serialized()
                    : "tip.immersive_brewing.workshop.kettle.clean.custom";
        }
        if (worst == heatLoss) return thermalOver >= thermalUnder ? "tip.immersive_brewing.workshop.kettle.too_hot" : "tip.immersive_brewing.workshop.kettle.too_cool";
        if (worst == mixLoss) {
            return setup.familyDef().isUnmodifiedBuiltIn()
                    ? "tip.immersive_brewing.workshop.kettle.trouble." + setup.family().serialized() + legacyWording()
                    : "tip.immersive_brewing.workshop.kettle.trouble.custom";
        }
        return "tip.immersive_brewing.workshop.kettle.dose_cold";
    }

    public List<String> tipArgs() {
        String key = tipKey();
        if ("tip.immersive_brewing.workshop.kettle.clean.custom".equals(key)) {
            return List.of(WorkshopText.encodeFallbackArg(setup.familyDef().titleKey(), setup.familyDef().titleFallback()));
        }
        if ("tip.immersive_brewing.workshop.kettle.trouble.custom".equals(key)) {
            return List.of(
                    WorkshopText.encodeFallbackArg(setup.familyDef().titleKey(), setup.familyDef().titleFallback()),
                    WorkshopText.encodeFallbackArg(setup.familyDef().cueKey(), setup.familyDef().cueFallback()));
        }
        return List.of();
    }

    public Component tipComponent() {
        List<String> args = tipArgs();
        if (args.isEmpty()) return Component.translatable(tipKey());
        Object[] resolved = new Object[args.size()];
        for (int i = 0; i < args.size(); i++) {
            Component decoded = WorkshopText.decodeArg(args.get(i));
            resolved[i] = decoded != null ? decoded : Component.literal(args.get(i));
        }
        return Component.translatable(tipKey(), resolved);
    }

    // ---- readings ----

    public double temperature() {
        return temp;
    }

    public double flame() {
        return flame;
    }

    public double circulation() {
        return circ;
    }

    public double undissolved() {
        return undissolved;
    }

    public double progress() {
        return progress;
    }

    public double restProgress() {
        return rest;
    }

    public double mixTrouble() {
        return mixTrouble;
    }

    public double heatTrouble() {
        return heatTrouble;
    }

    /** What the surface shows: both kinds of trouble together. */
    public double trouble() {
        return Math.min(1, mixTrouble + heatTrouble);
    }

    public long ticks() {
        return ticks;
    }

    /** Temperature band for text and narration: 0 cold, 1 warm, 2 simmer, 3 boil, 4 rolling boil. */
    public static int heatBand(double t) {
        if (t < 0.2) return 0;
        if (t < 0.42) return 1;
        if (t < 0.68) return 2;
        if (t < 0.85) return 3;
        return 4;
    }

    /** The next useful observation for the player, as a translation key (handoff 10: observable guidance). */
    public String cueKey() {
        Stage stage = stage();
        String base = "cue.immersive_brewing.kettle.";
        return switch (stage) {
            case CHARGING -> base + "charge";
            case HEATING -> temp < setup.workLow() ? base + "warm" : base + "dose";
            case REACTING -> {
                if (temp < 0.2) yield base + "too_cold";
                if (temp > setup.workHigh()) yield base + "too_hot";
                if (mixTrouble > 0.35 || heatTrouble > 0.35) yield setup.familyDef().cueKey() + legacyWording();
                if (undissolved > 0.3) yield base + "dissolve";
                if (temp < setup.idealLow()) yield base + "warmer";
                yield base + "reacting";
            }
            case WAITING_DOSE -> temp < setup.workLow() ? base + "warm" : base + "dose";
            case RESTING -> {
                String blocker = restBlocker();
                if ("heat".equals(blocker)) yield base + "ease_heat";
                if ("circulation".equals(blocker)) yield base + "stop_stirring";
                if ("trouble".equals(blocker)) yield setup.familyDef().cueKey() + legacyWording();
                yield base + "resting";
            }
            case READY -> base + "ready";
        };
    }

    /**
     * Version 1 ignores the paddle's posture, so its sediment cue must not ask for the bottom to be swept (handoff 8.3:
     * never advertise a depth the rules do not read).
     */
    private String legacyWording() {
        return rules < 2 && setup.familyDef().isUnmodifiedBuiltIn() && setup.family() == ReactionFamily.DENSE_SEDIMENT ? ".broad" : "";
    }

    // ---- participants (handoff 16: the brewer and helpers who did productive work) ----

    public void participate(UUID player) {
        if (player == null || participants.contains(player) || participants.size() >= MAX_PARTICIPANTS) return;
        participants.add(player);
    }

    public List<UUID> participants() {
        return participants;
    }

    /** Clears every control input on sealing: the flame is out, the paddle rests (state otherwise frozen). */
    public void seal() {
        burner = 0;
        flame = 0;
        circ = 0;
    }

    // ---- persistence ----

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putString("kind", "kettle");
        t.putInt("version", rules);
        t.put("setup", setup.save());
        t.putIntArray("slots", slots.stream().mapToInt(Integer::intValue).toArray());
        byte[] states = new byte[portions.size()];
        for (int i = 0; i < states.length; i++) states[i] = (byte) portions.get(i).ordinal();
        t.putByteArray("portions", states);
        t.putInt("doses", doses);
        ListTag credits = new ListTag();
        for (int i = 0; i < setup.steps(); i++) credits.add(net.minecraft.nbt.DoubleTag.valueOf(doseCredit[i]));
        t.put("doseCredit", credits);
        t.putInt("burner", burner);
        t.putDouble("flame", flame);
        t.putDouble("temp", temp);
        t.putDouble("circ", circ);
        t.putDouble("undissolved", undissolved);
        t.putDouble("mixTrouble", mixTrouble);
        t.putDouble("heatTrouble", heatTrouble);
        t.putDouble("progress", progress);
        t.putDouble("rest", rest);
        t.putDouble("thermalSum", thermalSum);
        t.putDouble("thermalOver", thermalOver);
        t.putDouble("thermalUnder", thermalUnder);
        t.putDouble("mixSum", mixSum);
        t.putDouble("weight", weight);
        t.putBoolean("finalized", finalized);
        t.putInt("control", control);
        t.putLong("ticks", ticks);
        ListTag people = new ListTag();
        for (UUID id : participants) people.add(StringTag.valueOf(id.toString()));
        t.put("participants", people);
        return t;
    }

    /** Decodes a saved process. Throws on an unknown kind, a newer version or inconsistent sizes (the caller holds the job). */
    public static KettleProcess load(CompoundTag t) {
        return load(t, null);
    }

    public static KettleProcess load(CompoundTag t, @org.jetbrains.annotations.Nullable java.util.function.Function<ResourceLocation, ReactionFamilyDefinition> familyResolver) {
        if (!"kettle".equals(t.getString("kind"))) throw new IllegalArgumentException("not a kettle process");
        int version = t.getInt("version");
        if (version < OLDEST || version > VERSION) {
            throw new IllegalArgumentException("kettle process version " + version + " is not " + OLDEST + ".." + VERSION);
        }
        Setup setup = Setup.load(t.getCompound("setup"), familyResolver);
        int[] slotArray = t.getIntArray("slots");
        byte[] states = t.getByteArray("portions");
        if (slotArray.length != states.length || slotArray.length > MAX_SERVINGS) throw new IllegalArgumentException("portion table mismatch");
        boolean[] seenSlots = new boolean[MAX_SERVINGS];
        List<Integer> slots = new ArrayList<>();
        List<Portion> portions = new ArrayList<>();
        for (int i = 0; i < slotArray.length; i++) {
            int s = slotArray[i];
            if (s < 0 || s >= MAX_SERVINGS || seenSlots[s] || states[i] < 0 || states[i] >= Portion.values().length) {
                throw new IllegalArgumentException("bad or duplicate portion slot " + i);
            }
            seenSlots[s] = true;
            slots.add(s);
            portions.add(Portion.values()[states[i]]);
        }
        KettleProcess p = new KettleProcess(setup, slots, portions, version);
        p.doses = Math.max(0, Math.min(setup.steps(), t.getInt("doses")));
        ListTag credits = t.getList("doseCredit", Tag.TAG_DOUBLE);
        for (int i = 0; i < Math.min(setup.steps(), credits.size()); i++) p.doseCredit[i] = finite(credits.getDouble(i), 0, 1);
        p.burner = Math.max(0, Math.min(BURNER_STEPS, t.getInt("burner")));
        p.flame = finite(t.getDouble("flame"), 0, 1);
        p.temp = finite(t.getDouble("temp"), 0, 1);
        p.circ = finite(t.getDouble("circ"), 0, 1);
        p.undissolved = finite(t.getDouble("undissolved"), 0, 1);
        p.mixTrouble = finite(t.getDouble("mixTrouble"), 0, 1);
        p.heatTrouble = finite(t.getDouble("heatTrouble"), 0, 1);
        p.progress = finite(t.getDouble("progress"), 0, 1);
        p.rest = finite(t.getDouble("rest"), 0, 1);
        p.thermalSum = finite(t.getDouble("thermalSum"), 0, MAX_STEPS);
        p.thermalOver = finite(t.getDouble("thermalOver"), 0, MAX_STEPS);
        p.thermalUnder = finite(t.getDouble("thermalUnder"), 0, MAX_STEPS);
        p.mixSum = finite(t.getDouble("mixSum"), 0, MAX_STEPS);
        p.weight = finite(t.getDouble("weight"), 0, MAX_STEPS);
        p.finalized = t.getBoolean("finalized");
        p.control = t.contains("control", Tag.TAG_INT) ? Math.max(-1, Math.min(100, t.getInt("control"))) : -1;
        p.ticks = Math.max(0, t.getLong("ticks"));
        ListTag people = t.getList("participants", Tag.TAG_STRING);
        for (int i = 0; i < Math.min(MAX_PARTICIPANTS, people.size()); i++) {
            try {
                p.participants.add(UUID.fromString(people.getString(i)));
            } catch (IllegalArgumentException ignored) {
                // A malformed participant entry only loses attribution, never the batch.
            }
        }
        if (p.finalized && p.count(Portion.CHARGED) > 0) throw new IllegalArgumentException("finalized batch with unready portions");
        return p;
    }

    static double finite(double v, double min, double max) {
        if (!Double.isFinite(v)) return min;
        return Math.max(min, Math.min(max, v));
    }

    // ---- presentation snapshot (compact; what observers need, nothing private) ----

    public void writeSnapshot(CompoundTag t) {
        t.putByte("stage", (byte) stage().ordinal());
        t.putByte("family", (byte) setup.familyDef().visualPreset().ordinal());
        t.putString("familyId", setup.familyId().toString());
        t.putByte("posture", (byte) setup.familyDef().posture());
        t.putByte("comfort", (byte) Math.round(setup.familyDef().comfortableSpeed()));
        if (setup.familyDef().accentColor() != null) t.putInt("accent", setup.familyDef().accentColor());
        t.putString("familyNameKey", setup.familyDef().titleKey());
        t.putString("familyName", setup.familyDef().titleFallback());
        t.putByte("burner", (byte) burner);
        t.putByte("flame", q(flame));
        t.putByte("temp", q(temp));
        t.putByte("circ", q(circ));
        t.putByte("undissolved", q(undissolved));
        t.putByte("trouble", q(trouble()));
        t.putByte("heatTrouble", q(heatTrouble));
        t.putByte("progress", q(progress));
        t.putByte("rest", q(rest));
        t.putShort("restTicksReq", (short) Math.max(1, Math.round(setup.restSeconds() * 20.0)));
        t.putByte("doses", (byte) doses);
        t.putByte("steps", (byte) setup.steps());
        t.putByte("idealLow", q(setup.idealLow()));
        t.putByte("idealHigh", q(setup.idealHigh()));
        t.putByte("workLow", q(setup.workLow()));
        t.putByte("workHigh", q(setup.workHigh()));
        t.putByte("restMax", q(setup.restMax()));
        t.putByte("settleCircMax", q(rules >= 3 ? setup.settleCirculationMax() : CALM));
        t.putByte("settleTroubleMax", q(rules >= 3 ? setup.settleTroubleMax() : SETTLED));
        if (stage() == Stage.RESTING) {
            String blocker = restBlocker();
            if (!blocker.isEmpty()) t.putString("restBlocker", blocker);
        }
        byte[] states = new byte[portions.size()];
        byte[] at = new byte[portions.size()];
        for (int i = 0; i < states.length; i++) {
            states[i] = (byte) portions.get(i).ordinal();
            at[i] = (byte) (int) slots.get(i);
        }
        t.putByteArray("portions", states);
        t.putByteArray("slots", at);
        String cue = cueKey();
        t.putString("cue", cue);
        if ((cue.equals(setup.familyDef().cueKey()) || cue.equals(setup.familyDef().cueKey() + legacyWording()))
                && !setup.familyDef().isUnmodifiedBuiltIn()) {
            t.putString("cueFallback", setup.familyDef().cueFallback());
        }
        t.putByte("rules", (byte) rules);
        t.putByte("mix", q(mixTrouble));
    }

    static byte q(double v) {
        return (byte) Math.round(Credit.clamp01(v) * 100);
    }
}
