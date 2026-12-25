package com.otectus.immersivebrewing.client.workshop;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.batch.LedgerCodec;
import com.otectus.immersivebrewing.blockentity.BrewersKettleBlockEntity;
import com.otectus.immersivebrewing.blockentity.StationBlockEntity;
import com.otectus.immersivebrewing.client.ClientPacketHandler;
import com.otectus.immersivebrewing.client.StationNotices;
import com.otectus.immersivebrewing.client.particle.StationParticles;
import com.otectus.immersivebrewing.client.presentation.KettleSurface;
import com.otectus.immersivebrewing.client.presentation.ToolMotion;
import com.otectus.immersivebrewing.client.render.MortarRenderer;
import com.otectus.immersivebrewing.client.sound.BrewingSounds;
import com.otectus.immersivebrewing.client.sound.StationSoundManager;
import com.otectus.immersivebrewing.config.ClientConfig;
import com.otectus.immersivebrewing.data.BrewingDefinitions;
import com.otectus.immersivebrewing.network.DisplayStacks;
import com.otectus.immersivebrewing.network.packet.OpenPracticeS2C;
import com.otectus.immersivebrewing.potion.Grade;
import com.otectus.immersivebrewing.potion.QualityMath;
import com.otectus.immersivebrewing.registry.ModSounds;
import com.otectus.immersivebrewing.session.SessionKind;
import com.otectus.immersivebrewing.workshop.AlembicProcess;
import com.otectus.immersivebrewing.workshop.Effort;
import com.otectus.immersivebrewing.workshop.KettleProcess;
import com.otectus.immersivebrewing.workshop.MortarProcess;
import com.otectus.immersivebrewing.workshop.ToolTrack;
import com.otectus.immersivebrewing.workshop.WorkshopAction;
import com.otectus.immersivebrewing.workshop.WorkshopKind;
import com.otectus.immersivebrewing.workshop.WorkshopParts;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Client-only practice (§6.3): runs the real workshop processes locally over an idle station's apparatus.
 * Pending requests expire after 600 unpaused ticks, wrong-station requests stay pending with a direction, active
 * practice cancels on disconnect, dimension change, incompatible epoch, removal or another player starting real
 * production, tips respect {@link ClientConfig#PRACTICE_TIPS}, and a retry affordance stays available for
 * {@link ClientConfig#PRACTICE_SUMMARY_SECONDS}.
 */
public final class PracticeBench {
    public static final int PENDING_TIMEOUT_TICKS = 600;
    private static final UUID PRACTICE_JOB = new UUID(0x7072616374696365L, 1);

    /** Validated immutable setup decoded from a server {@link OpenPracticeS2C} payload before simulation begins. */
    public record ValidatedSetup(
            SessionKind sessionKind,
            @Nullable KettleProcess.Setup kettle,
            int kettleServings,
            @Nullable MortarProcess.Setup mortar,
            @Nullable AlembicProcess.Setup alembic) {}

    @Nullable
    private static SessionKind pendingKind;
    @Nullable
    private static CompoundTag pending;
    private static int pendingTicks;
    private static long pendingEpoch;
    private static int pendingRequest;
    @Nullable
    private static ResourceKey<Level> pendingDimension;

    @Nullable
    private static PracticeBench active;

    // Last finished practice kept briefly for retry affordance (practiceSummarySeconds).
    @Nullable
    private static SessionKind lastKind;
    @Nullable
    private static CompoundTag lastPractice;
    @Nullable
    private static BlockPos lastPos;
    private static long lastEpoch;
    @Nullable
    private static ResourceKey<Level> lastDimension;
    private static int retryTicksLeft;

    private final BlockPos pos;
    private final WorkshopKind kind;
    private final SessionKind sessionKind;
    private final CompoundTag practice;
    private final long syncEpoch;
    private final int requestId;
    @Nullable
    private final ResourceKey<Level> dimension;
    private final WeakReference<StationBlockEntity> stationRef;
    @Nullable
    private final UUID stationIncarnation;
    @Nullable
    private KettleProcess kettle;
    @Nullable
    private MortarProcess mortar;
    @Nullable
    private AlembicProcess alembic;
    private final ToolTrack track;
    private int tool = -1;
    private Effort effort = Effort.NORMAL;
    private boolean deep;
    private long effects;
    private long queueAt;
    private int pourQueue;
    private int fillQueue;
    private int cooldown;
    private long ticks;
    private int control = -1;
    private long revision;
    private final UUID self;

    private PracticeBench(BlockPos pos, WorkshopKind kind, SessionKind sessionKind, CompoundTag practice, UUID self,
                          long syncEpoch, int requestId, @Nullable ResourceKey<Level> dimension,
                          StationBlockEntity station) {
        this.pos = pos.immutable();
        this.kind = kind;
        this.sessionKind = sessionKind;
        this.practice = practice.copy();
        this.self = self;
        this.syncEpoch = syncEpoch;
        this.requestId = requestId;
        this.dimension = dimension;
        this.stationRef = new WeakReference<>(station);
        this.stationIncarnation = station.incarnation();
        this.track = kind == WorkshopKind.KETTLE ? new ToolTrack(WorkshopParts.KETTLE_HX, WorkshopParts.KETTLE_HZ)
                : new ToolTrack(WorkshopParts.MORTAR_R, WorkshopParts.MORTAR_R);
    }

    // ---- lifecycle ----

    public static Component stationName(SessionKind kind) {
        return Component.translatable("practice.immersive_brewing.workshop.station." + kind.name().toLowerCase(Locale.ROOT));
    }

    /** A practice setup arrived: start now if the working view is open at an idle station of that kind, else wait for one. */
    public static void request(SessionKind kind, CompoundTag practice) {
        request(kind, practice, ClientPacketHandler.committedSyncEpoch(), 0);
    }

    public static void request(SessionKind kind, CompoundTag practice, long syncEpoch, int requestId) {
        var mc = Minecraft.getInstance();
        try {
            validatePayload(kind, practice);
        } catch (RuntimeException e) {
            logSetupFailure(kind, practice, syncEpoch, requestId, "request", ClientWorkshop.focus(), e);
            StationNotices.show(Component.translatable("notice.immersive_brewing.practice_unavailable"), true);
            return;
        }
        pendingKind = kind;
        pending = practice.copy();
        pendingTicks = 0;
        pendingEpoch = syncEpoch;
        pendingRequest = requestId;
        pendingDimension = mc == null || mc.level == null ? null : mc.level.dimension();
        retryTicksLeft = 0;
        if (!tryStart()) {
            StationNotices.show(Component.translatable("practice.immersive_brewing.workshop.waiting", stationName(kind))
                    .append(Component.literal(" (" + WorkshopKeys.name(WorkshopKeys.PRACTICE) + ")")), false);
        }
    }

    /** Called when a working view opens: a waiting practice starts at a matching idle station; wrong station keeps pending with direction. */
    static boolean tryStart() {
        var mc = Minecraft.getInstance();
        BlockPos at = ClientWorkshop.focus();
        WorkshopKind k = ClientWorkshop.kind();
        if (mc == null || pending == null || pendingKind == null || at == null || k == null || mc.level == null || mc.player == null) return false;
        if (pendingDimension != null && !pendingDimension.equals(mc.level.dimension())) {
            cancelPending(null);
            return false;
        }
        if (!ClientPacketHandler.isPracticeSyncReady(pendingEpoch)) {
            cancelPending(Component.translatable("practice.immersive_brewing.workshop.interrupted"));
            return false;
        }
        if (k != kindOf(pendingKind)) {
            StationNotices.show(at, Component.translatable("practice.immersive_brewing.workshop.waiting", stationName(pendingKind)), false);
            return false;
        }
        if (!(mc.level.getBlockEntity(at) instanceof StationBlockEntity station) || station.isRemoved() || station.workshopView().contains("state")) {
            StationNotices.show(at, Component.translatable("practice.immersive_brewing.workshop.busy"), true);
            return false;
        }
        long liveEpoch = ClientPacketHandler.committedSyncEpoch();
        long boundEpoch = pendingEpoch > 0 ? pendingEpoch : liveEpoch;
        PracticeBench bench = new PracticeBench(at, k, pendingKind, pending, mc.player.getUUID(), boundEpoch, pendingRequest,
                mc.level.dimension(), station);
        if (!bench.build(station)) return false;
        WorkshopScreen.cancelActiveLocalGesture();
        ClientWorkshop.resetHand();
        cleanStationVisuals(at);
        active = bench;
        pending = null;
        pendingKind = null;
        pendingTicks = 0;
        pendingRequest = 0;
        retryTicksLeft = 0;
        StationNotices.show(at, Component.translatable("practice.immersive_brewing.workshop.started"), false);
        return true;
    }

    public static boolean hasPending() {
        return pending != null && pendingKind != null;
    }

    @Nullable
    public static Component pendingNotice() {
        if (pendingKind == null) return null;
        return Component.translatable("practice.immersive_brewing.workshop.waiting", stationName(pendingKind));
    }

    public static void cancelPending(@Nullable Component reason) {
        ClientPacketHandler.cancelPendingPracticeRequest();
        if (pending == null && pendingKind == null) return;
        pending = null;
        pendingKind = null;
        pendingTicks = 0;
        pendingEpoch = 0L;
        pendingRequest = 0;
        pendingDimension = null;
        if (reason != null) StationNotices.show(reason, false);
    }

    public static boolean canRetry(BlockPos pos) {
        if (active != null || retryTicksLeft <= 0 || lastPractice == null || lastKind == null || lastPos == null || !lastPos.equals(pos)) {
            return false;
        }
        var mc = Minecraft.getInstance();
        if (mc != null && mc.level != null && lastDimension != null && !lastDimension.equals(mc.level.dimension())) {
            return false;
        }
        return ClientPacketHandler.isPracticeSyncReady(lastEpoch);
    }

    @Nullable
    public static Component retryPrompt(BlockPos pos) {
        if (!canRetry(pos)) return null;
        return Component.translatable("practice.immersive_brewing.workshop.retry", WorkshopKeys.name(WorkshopKeys.PRACTICE));
    }

    public static boolean retryAt(BlockPos pos) {
        if (!canRetry(pos)) return false;
        SessionKind k = lastKind;
        CompoundTag p = lastPractice;
        long epoch = lastEpoch;
        retryTicksLeft = 0;
        request(k, p, epoch, 0);
        return active(pos);
    }

    /** Immediate client removal hook invoked when a station block entity is removed or replaced at its coordinates. */
    public static void stationRemoved(StationBlockEntity station) {
        PracticeBench current = active;
        if (current == null || station == null) return;
        StationBlockEntity bound = current.stationRef.get();
        if (bound == station || current.pos.equals(station.getBlockPos())) {
            stop(Component.translatable("practice.immersive_brewing.workshop.interrupted"));
        }
    }

    static WorkshopKind kindOf(SessionKind kind) {
        return switch (kind) {
            case BREWING -> WorkshopKind.KETTLE;
            case PREPARATION -> WorkshopKind.MORTAR;
            case DISTILLATION -> WorkshopKind.ALEMBIC;
        };
    }

    public static boolean active(BlockPos pos) {
        return active != null && active.pos.equals(pos);
    }

    public static boolean any() {
        return active != null;
    }

    /** Ends the practice cleanly: clears synthetic hands, active drags, camera inspect, transfers and surfaces; nothing is kept. */
    public static void stop(@Nullable Component reason) {
        stop(reason, false);
    }

    private static void stop(@Nullable Component reason, boolean completed) {
        if (active == null) return;
        PracticeBench finished = active;
        active = null;
        WorkshopScreen.cancelActiveLocalGesture();
        ClientWorkshop.resetHand();
        cleanStationVisuals(finished.pos);
        WorkshopCamera.clearInspect();
        if (completed) {
            lastKind = finished.sessionKind;
            lastPractice = finished.practice.copy();
            lastPos = finished.pos;
            lastEpoch = finished.syncEpoch;
            lastDimension = finished.dimension;
            retryTicksLeft = Math.max(0, ClientConfig.get(ClientConfig.PRACTICE_SUMMARY_SECONDS) * 20);
        }
        if (reason != null) StationNotices.show(finished.pos, reason, false);
    }

    public static void clear() {
        ClientPacketHandler.cancelPendingPracticeRequest();
        if (active != null) {
            PracticeBench prev = active;
            active = null;
            WorkshopScreen.cancelActiveLocalGesture();
            ClientWorkshop.resetHand();
            cleanStationVisuals(prev.pos);
            WorkshopCamera.clearInspect();
        }
        pending = null;
        pendingKind = null;
        pendingTicks = 0;
        pendingEpoch = 0L;
        pendingRequest = 0;
        pendingDimension = null;
        lastKind = null;
        lastPractice = null;
        lastPos = null;
        lastEpoch = 0L;
        lastDimension = null;
        retryTicksLeft = 0;
    }

    private static void cleanStationVisuals(BlockPos pos) {
        WorkshopTransfers.abandonLocal();
        WorkshopTransfers.remove(pos);
        KettleSurface.remove(pos);
        ToolMotion.remove(pos);
        MortarRenderer.remove(pos);
        StationParticles.remove(pos.asLong());
    }

    /** The practice snapshot drawn instead of the station's own state, for this player only. */
    @Nullable
    public static CompoundTag snapshotAt(BlockPos pos) {
        PracticeBench bench = active;
        return bench != null && bench.pos.equals(pos) ? bench.snapshot() : null;
    }

    /**
     * Strictly validates a practice payload's byte budget, schema, counts, step dimensions, and finite physical bounds
     * before constructing any local simulation (§4.3).
     */
    public static ValidatedSetup validatePayload(SessionKind sessionKind, CompoundTag practice) {
        if (sessionKind == null || practice == null) {
            throw new IllegalArgumentException("missing practice payload");
        }
        int bytes = DisplayStacks.measuredNbtSize(practice);
        if (bytes > OpenPracticeS2C.MAX_BYTES) {
            throw new IllegalArgumentException("practice payload exceeds " + OpenPracticeS2C.MAX_BYTES + " bytes: " + bytes);
        }
        if (!practice.contains("setup", Tag.TAG_COMPOUND)) {
            throw new IllegalArgumentException("missing setup compound");
        }
        CompoundTag setupTag = practice.getCompound("setup");
        return switch (sessionKind) {
            case BREWING -> {
                if (!practice.contains("servings", Tag.TAG_ANY_NUMERIC)) {
                    throw new IllegalArgumentException("missing kettle servings");
                }
                int servings = practice.getInt("servings");
                if (servings < 1 || servings > KettleProcess.MAX_SERVINGS) {
                    throw new IllegalArgumentException("invalid kettle servings: " + servings);
                }
                requireFiniteRequired(setupTag, "idealLow", "idealHigh", "workLow", "workHigh", "inertia", "stepSeconds", "restSeconds");
                requireFiniteOptional(setupTag, "settleCirculationMax", "settleTroubleMax", "restLossPerSecond");
                if (!setupTag.contains("cooling", Tag.TAG_LIST) || !setupTag.contains("kick", Tag.TAG_LIST)) {
                    throw new IllegalArgumentException("missing kettle cooling/kick lists");
                }
                ListTag cooling = setupTag.getList("cooling", Tag.TAG_DOUBLE);
                ListTag kick = setupTag.getList("kick", Tag.TAG_DOUBLE);
                if (cooling.isEmpty() || cooling.size() > KettleProcess.MAX_STEPS || cooling.size() != kick.size()) {
                    throw new IllegalArgumentException("invalid kettle step counts: cooling=" + cooling.size() + ", kick=" + kick.size());
                }
                for (int i = 0; i < cooling.size(); i++) {
                    if (!Double.isFinite(cooling.getDouble(i)) || !Double.isFinite(kick.getDouble(i))) {
                        throw new IllegalArgumentException("non-finite kettle step value at " + i);
                    }
                }
                if (practice.contains("doseItems")) {
                    if (!practice.contains("doseItems", Tag.TAG_LIST)) throw new IllegalArgumentException("invalid doseItems tag");
                    ListTag doses = practice.getList("doseItems", Tag.TAG_STRING);
                    if (doses.size() != cooling.size()) {
                        throw new IllegalArgumentException("doseItems count " + doses.size() + " != steps " + cooling.size());
                    }
                }
                if (practice.contains("stageColors")) {
                    if (!practice.contains("stageColors", Tag.TAG_INT_ARRAY)) throw new IllegalArgumentException("invalid stageColors tag");
                    int[] colors = practice.getIntArray("stageColors");
                    if (colors.length != cooling.size() + 1) {
                        throw new IllegalArgumentException("stageColors count " + colors.length + " != steps+1 " + (cooling.size() + 1));
                    }
                }
                KettleProcess.Setup parsed = KettleProcess.Setup.load(setupTag,
                        id -> BrewingDefinitions.client().reactionFamilies().get(id));
                yield new ValidatedSetup(sessionKind, parsed, servings, null, null);
            }
            case PREPARATION -> {
                if (!setupTag.contains("mode", Tag.TAG_STRING) || !setupTag.contains("units", Tag.TAG_ANY_NUMERIC)) {
                    throw new IllegalArgumentException("missing mortar mode/units");
                }
                int units = setupTag.getInt("units");
                if (units < 1 || units > MortarProcess.MAX_UNITS) {
                    throw new IllegalArgumentException("invalid mortar units: " + units);
                }
                requireFiniteRequired(setupTag, "endpointLow", "endpointHigh", "overworkStart", "usefulLow", "usefulHigh", "workScale");
                requireFiniteOptional(setupTag, "maxWorkPerTick", "penaltyMultiplier");
                if (setupTag.contains("operations", Tag.TAG_ANY_NUMERIC)
                        && (setupTag.getInt("operations") & MortarProcess.OP_ALL) == 0) {
                    throw new IllegalArgumentException("empty mortar operations mask");
                }
                MortarProcess.Setup parsed = MortarProcess.Setup.load(setupTag);
                yield new ValidatedSetup(sessionKind, null, 0, parsed, null);
            }
            case DISTILLATION -> {
                if (!setupTag.contains("groups", Tag.TAG_ANY_NUMERIC)
                        || !setupTag.contains("groupSize", Tag.TAG_ANY_NUMERIC)
                        || !setupTag.contains("yield", Tag.TAG_ANY_NUMERIC)
                        || !setupTag.contains("cap", Tag.TAG_ANY_NUMERIC)
                        || !setupTag.contains("qualityIn", Tag.TAG_ANY_NUMERIC)) {
                    throw new IllegalArgumentException("missing alembic setup fields");
                }
                int groups = setupTag.getInt("groups");
                int groupSize = setupTag.getInt("groupSize");
                int recipeYield = setupTag.getInt("yield");
                int cap = setupTag.getInt("cap");
                int qualityIn = setupTag.getInt("qualityIn");
                if (groups < 1 || groups > 2 || groupSize < 1 || groupSize > 6
                        || recipeYield < 1 || recipeYield > groupSize
                        || cap < 0 || cap > 100 || qualityIn < 0 || qualityIn > 100) {
                    throw new IllegalArgumentException("invalid alembic counts: groups=" + groups
                            + ", groupSize=" + groupSize + ", yield=" + recipeYield + ", cap=" + cap + ", qualityIn=" + qualityIn);
                }
                requireFiniteOptional(setupTag, "headsEnd", "tailsStart", "runSeconds", "transitionWidth",
                        "impurityPenalty", "thermalLow", "thermalHigh", "coolantLow", "coolantHigh");
                double heads = setupTag.contains("headsEnd", Tag.TAG_ANY_NUMERIC) ? setupTag.getDouble("headsEnd") : AlembicProcess.HEADS_END;
                double tails = setupTag.contains("tailsStart", Tag.TAG_ANY_NUMERIC) ? setupTag.getDouble("tailsStart") : AlembicProcess.TAILS_START;
                if (heads < 0.0 || tails > 1.0 || heads >= tails) {
                    throw new IllegalArgumentException("invalid alembic fraction bounds: [" + heads + ", " + tails + "]");
                }
                AlembicProcess.Setup parsed = AlembicProcess.Setup.load(setupTag);
                yield new ValidatedSetup(sessionKind, null, 0, null, parsed);
            }
        };
    }

    private static void requireFiniteRequired(CompoundTag tag, String... keys) {
        for (String key : keys) {
            if (!tag.contains(key, Tag.TAG_ANY_NUMERIC) || !Double.isFinite(tag.getDouble(key))) {
                throw new IllegalArgumentException("missing or non-finite numeric field '" + key + "'");
            }
        }
    }

    private static void requireFiniteOptional(CompoundTag tag, String... keys) {
        for (String key : keys) {
            if (tag.contains(key)) {
                if (!tag.contains(key, Tag.TAG_ANY_NUMERIC) || !Double.isFinite(tag.getDouble(key))) {
                    throw new IllegalArgumentException("invalid or non-finite optional field '" + key + "'");
                }
            }
        }
    }

    private boolean build(StationBlockEntity station) {
        try {
            ValidatedSetup validated = validatePayload(sessionKind, practice);
            switch (kind) {
                case KETTLE -> {
                    List<Integer> free = new ArrayList<>();
                    for (int i = 0; i < BrewersKettleBlockEntity.RACK_SIZE; i++) {
                        if (station.inventory().getStackInSlot(BrewersKettleBlockEntity.RACK + i).isEmpty()) free.add(i);
                    }
                    int servings = Math.min(validated.kettleServings(), free.size());
                    if (servings < 1) {
                        StationNotices.show(pos, Component.translatable("practice.immersive_brewing.workshop.rack_full"), true);
                        return false;
                    }
                    int[] slots = new int[servings];
                    for (int i = 0; i < servings; i++) slots[i] = free.get(i);
                    kettle = KettleProcess.begin(validated.kettle(), slots, self);
                }
                case MORTAR -> mortar = MortarProcess.begin(validated.mortar(), self);
                case ALEMBIC -> {
                    alembic = AlembicProcess.begin(validated.alembic(), self);
                    alembic.setClamped(false);
                }
                case RACK -> {
                    return false;
                }
            }
            return true;
        } catch (RuntimeException e) {
            logFailure("build", e);
            StationNotices.show(Component.translatable("notice.immersive_brewing.practice_unavailable"), true);
            return false;
        }
    }

    /** Verifies this active practice remains bound to the exact idle station, dimension, focus, and sync epoch. */
    private boolean ensureLiveValid() {
        var mc = Minecraft.getInstance();
        if (mc == null || mc.level == null) {
            clear();
            return false;
        }
        if (dimension != null && !dimension.equals(mc.level.dimension())) {
            stop(null);
            return false;
        }
        if (!pos.equals(ClientWorkshop.focus())) {
            stop(null);
            return false;
        }
        if (!ClientPacketHandler.isPracticeSyncReady(syncEpoch)) {
            stop(Component.translatable("practice.immersive_brewing.workshop.interrupted"));
            return false;
        }
        if (!(mc.level.getBlockEntity(pos) instanceof StationBlockEntity live) || live.isRemoved()) {
            stop(Component.translatable("practice.immersive_brewing.workshop.interrupted"));
            return false;
        }
        StationBlockEntity bound = stationRef.get();
        if (bound == null || live != bound || (stationIncarnation != null && !stationIncarnation.equals(live.incarnation()))) {
            stop(Component.translatable("practice.immersive_brewing.workshop.interrupted"));
            return false;
        }
        if (live.workshopView().contains("state")) {
            stop(Component.translatable("practice.immersive_brewing.workshop.interrupted"));
            return false;
        }
        return true;
    }

    private void logFailure(String phase, RuntimeException error) {
        logSetupFailure(sessionKind, practice, syncEpoch, requestId, phase, pos, error);
    }

    private static void logSetupFailure(@Nullable SessionKind kind, @Nullable CompoundTag payload, long epoch, int req,
                                        String phase, @Nullable BlockPos pos, RuntimeException error) {
        String source = payload != null && payload.contains("source", Tag.TAG_STRING) ? payload.getString("source") : "<unspecified>";
        ImmersiveBrewing.LOGGER.warn(
                "Immersive Brewing: practice failure (kind={}, source={}, epoch={}, request={}, phase={}, pos={}, error={}: {})",
                kind, source, epoch, req, phase, pos, error.getClass().getSimpleName(), error.getMessage());
    }

    // ---- actions (the same rules the stations apply) ----

    /** A practice action's local answer (what a server acknowledgement would have said). */
    public record Outcome(boolean accepted, @Nullable Component reason) {}

    /**
     * Applies an intent locally. Returns null when it was not a practice action (it is then sent), else the outcome; a
     * practice action is never sent, and its transfers settle on this answer.
     */
    @Nullable
    static Outcome act(int part, WorkshopAction action, int argument, double x, double z, boolean contact, boolean deep, Effort chosen, boolean batch) {
        PracticeBench bench = active;
        if (bench == null || !bench.pos.equals(ClientWorkshop.focus())) return null;
        if (action == WorkshopAction.LEAVE || action == WorkshopAction.SWITCH_STATION || action == WorkshopAction.FOCUS) {
            if (action != WorkshopAction.FOCUS) stop(null);
            return null;
        }
        if (!bench.ensureLiveValid()) {
            Component interrupted = Component.translatable("practice.immersive_brewing.workshop.interrupted");
            return new Outcome(false, interrupted);
        }
        if (action == WorkshopAction.DRAWER || action == WorkshopAction.BOOK || action == WorkshopAction.SETUP_PAGE) {
            Component why = Component.translatable("practice.immersive_brewing.workshop.no_real");
            StationNotices.show(bench.pos, why, true);
            return new Outcome(false, why);
        }
        bench.effort = chosen;
        bench.deep = deep;
        Component refusal;
        try {
            refusal = bench.apply(part, action, argument, x, z, contact, batch);
        } catch (RuntimeException e) {
            bench.logFailure("act:" + action, e);
            Component unavailable = Component.translatable("notice.immersive_brewing.practice_unavailable");
            stop(unavailable);
            return new Outcome(false, unavailable);
        }
        if (refusal != null && action != WorkshopAction.SAMPLE) StationNotices.show(bench.pos, refusal, true);
        if (active == bench) bench.revision++;
        return new Outcome(refusal == null, refusal);
    }

    /** Practice effects drive the same transfer motion a server's accepted actions do (nothing leaves this client). */
    private void effect(com.otectus.immersivebrewing.network.packet.StationEffectEvent.Kind kind, int index) {
        WorkshopTransfers.effect(new com.otectus.immersivebrewing.network.packet.StationEffectEvent(pos, PRACTICE_JOB, PRACTICE_JOB, ++effects,
                ticks, (int) ticks, kind, index, 0));
    }

    @Nullable
    private Component apply(int part, WorkshopAction action, int argument, double x, double z, boolean contact, boolean batch) {
        if (action == WorkshopAction.SEAL || action == WorkshopAction.CANCEL) {
            stop(Component.translatable("practice.immersive_brewing.workshop.ended"));
            return null;
        }
        switch (kind) {
            case KETTLE -> {
                return kettleAct(part, action, argument, x, z, contact, batch);
            }
            case MORTAR -> {
                return mortarAct(part, action, x, z, contact);
            }
            case ALEMBIC -> {
                return alembicAct(part, action, argument);
            }
            default -> {
                return null;
            }
        }
    }

    @Nullable
    private Component kettleAct(int part, WorkshopAction action, int argument, double x, double z, boolean contact, boolean batch) {
        KettleProcess p = kettle;
        switch (action) {
            case POUR -> {
                boolean rack = part >= WorkshopParts.K_RACK && part < WorkshopParts.K_RACK + 6;
                if (batch || !rack && argument < 0) {
                    pourQueue = p.count(KettleProcess.Portion.STAGED);
                    cooldown = BrewersKettleBlockEntity.POUR_LEAD;
                    queueAt = ticks + cooldown + 1;
                    return null;
                }
                int index = rack ? p.portionAtSlot(part - WorkshopParts.K_RACK) : -1;
                if (index < 0 || !p.pour(index)) return Component.translatable("workshop.immersive_brewing.kettle.bottle.nothing");
                sound(ModSounds.KETTLE_POUR.get());
                effect(com.otectus.immersivebrewing.network.packet.StationEffectEvent.Kind.POUR, part - WorkshopParts.K_RACK);
                return null;
            }
            case DOSE -> {
                int step = part >= WorkshopParts.K_CUP && part < WorkshopParts.K_CUP + WorkshopParts.MAX_CUPS ? part - WorkshopParts.K_CUP : argument;
                String problem = p.doseProblem(step);
                if (problem != null) return Component.translatable(problem);
                p.dose(step);
                sound(ModSounds.INGREDIENT_ADD.get());
                effect(com.otectus.immersivebrewing.network.packet.StationEffectEvent.Kind.ADDITION, step);
                return null;
            }
            case SET_CONTROL -> {
                if (part == WorkshopParts.K_BURNER && p.setBurner(argument)) sound(ModSounds.VALVE_TURN.get());
                return null;
            }
            case GRAB -> {
                if (part == WorkshopParts.K_PADDLE) {
                    tool = part;
                    track.reset();
                    return null;
                }
                if (part >= WorkshopParts.K_RACK && part < WorkshopParts.K_RACK + 6) {
                    int index = p.portionAtSlot(part - WorkshopParts.K_RACK);
                    return index >= 0 && p.portion(index) == KettleProcess.Portion.STAGED ? null
                            : Component.translatable("workshop.immersive_brewing.kettle.bottle.nothing");
                }
                if (part >= WorkshopParts.K_CUP && part < WorkshopParts.K_CUP + WorkshopParts.MAX_CUPS) {
                    String problem = p.doseProblem(part - WorkshopParts.K_CUP);
                    return problem == null ? null : Component.translatable(problem);
                }
                return null;
            }
            case RELEASE -> {
                if (part == tool) {
                    tool = -1;
                    track.reset();
                }
                return null;
            }
            case SAMPLE -> {
                if (part == tool) track.sample(x, z, contact, deep, ticks);
                return null;
            }
            case FILL -> {
                if (!p.finalized()) return Component.translatable("workshop.immersive_brewing.kettle.not_ready");
                fillQueue = batch ? p.count(KettleProcess.Portion.READY) : 1;
                cooldown = batch ? BrewersKettleBlockEntity.FILL_LEAD : 0;
                queueAt = ticks + cooldown + 1;
                return null;
            }
            default -> {
                return null;
            }
        }
    }

    @Nullable
    private Component mortarAct(int part, WorkshopAction action, double x, double z, boolean contact) {
        MortarProcess m = mortar;
        switch (action) {
            case GRAB -> {
                if (part == WorkshopParts.M_PESTLE || part == WorkshopParts.M_SCRAPER) {
                    tool = part;
                    track.reset();
                }
                return null;
            }
            case RELEASE -> {
                if (part == tool) {
                    tool = -1;
                    track.reset();
                }
                return null;
            }
            case SAMPLE -> {
                if (part == tool) track.sample(x, z, contact, deep, ticks);
                return null;
            }
            case PRESS -> {
                if (tool != WorkshopParts.M_PESTLE) return Component.translatable("workshop.immersive_brewing.mortar.take_pestle");
                if ((m.setup().operations() & MortarProcess.OP_PRESS) == 0) return Component.translatable("workshop.immersive_brewing.mortar.no_press");
                if (m.press(Math.max(-1, Math.min(1, x)), Math.max(-1, Math.min(1, z)), effort.value, ticks)) {
                    sound(StationSoundManager.mortarMaterialSound(m.setup().mode().ordinal()), BrewingSounds.Layer.CONTACT);
                }
                return null;
            }
            case FINISH -> {
                MortarProcess.Evaluation e = m.evaluate();
                if (!e.usable()) return Component.translatable("workshop.immersive_brewing.mortar.not_usable", Component.translatable(e.textureKey()));
                Component tip = ClientConfig.get(ClientConfig.PRACTICE_TIPS) ? Component.translatable(m.tipKey()) : Component.empty();
                stop(Component.translatable("practice.immersive_brewing.workshop.result.mortar", e.extraction(), tip), true);
                return null;
            }
            default -> {
                return null;
            }
        }
    }

    @Nullable
    private Component alembicAct(int part, WorkshopAction action, int argument) {
        AlembicProcess a = alembic;
        if (action != WorkshopAction.SET_CONTROL) return null;
        boolean changed = false;
        if (part == WorkshopParts.A_CLAMP) {
            a.setClamped(argument != 0);
            changed = true;
        } else if (part == WorkshopParts.A_BURNER) changed = a.setBurner(argument);
        else if (part == WorkshopParts.A_VALVE) changed = a.setValve(argument);
        else if (part == WorkshopParts.A_DIVERTER) changed = a.setDiverter(argument != 0);
        if (changed) sound(part == WorkshopParts.A_DIVERTER ? ModSounds.RECEIVER_SWITCH.get() : ModSounds.VALVE_TURN.get());
        return null;
    }

    // ---- stepping (one step per unpaused client tick, the server's step length) ----

    public static void tick() {
        var mc = Minecraft.getInstance();
        if (mc == null || mc.level == null) {
            clear();
            return;
        }
        if (mc.isPaused()) return;

        // Expire pending request after 600 unpaused client ticks or dimension/epoch invalidation (§6.3).
        if (pending != null && pendingKind != null) {
            if (pendingDimension != null && !pendingDimension.equals(mc.level.dimension())) {
                cancelPending(null);
            } else if (!ClientPacketHandler.isPracticeSyncReady(pendingEpoch)) {
                cancelPending(Component.translatable("practice.immersive_brewing.workshop.interrupted"));
            } else if (++pendingTicks >= PENDING_TIMEOUT_TICKS) {
                cancelPending(Component.translatable("practice.immersive_brewing.workshop.expired"));
            }
        }

        // Tick down retry summary window; invalidate if dimension or sync epoch changed.
        if (retryTicksLeft > 0) {
            if ((lastDimension != null && !lastDimension.equals(mc.level.dimension()))
                    || !ClientPacketHandler.isPracticeSyncReady(lastEpoch)) {
                retryTicksLeft = 0;
            } else {
                retryTicksLeft--;
            }
        }

        PracticeBench bench = active;
        if (bench == null) return;
        if (!bench.ensureLiveValid()) return;
        try {
            bench.step();
        } catch (RuntimeException e) {
            bench.logFailure("step", e);
            stop(Component.translatable("notice.immersive_brewing.practice_unavailable"));
        }
    }

    private void step() {
        ticks++;
        double px = tool >= 0 ? track.take(ticks) : 0;
        switch (kind) {
            case KETTLE -> {
                KettleProcess p = kettle;
                if (cooldown > 0) cooldown--;
                else if (pourQueue > 0) {
                    for (int i = 0; i < p.portions(); i++) if (p.portion(i) == KettleProcess.Portion.STAGED) {
                        p.pour(i);
                        sound(ModSounds.KETTLE_POUR.get());
                        effect(com.otectus.immersivebrewing.network.packet.StationEffectEvent.Kind.POUR, p.slotOf(i));
                        break;
                    }
                    pourQueue--;
                    cooldown = BrewersKettleBlockEntity.POUR_PACE;
                    queueAt = pourQueue > 0 ? ticks + cooldown + 1 : 0;
                } else if (fillQueue > 0 && p.finalized()) {
                    for (int i = 0; i < p.portions(); i++) if (p.portion(i) == KettleProcess.Portion.READY) {
                        int slot = p.slotOf(i);
                        p.removePortion(i);
                        sound(ModSounds.BOTTLE_FILL.get());
                        effect(com.otectus.immersivebrewing.network.packet.StationEffectEvent.Kind.FILL, slot);
                        break;
                    }
                    fillQueue--;
                    cooldown = BrewersKettleBlockEntity.FILL_PACE;
                    queueAt = fillQueue > 0 ? ticks + cooldown + 1 : 0;
                    if (p.portions() == 0) {
                        int quality = QualityMath.quality(QualityMath.RAW_EXTRACTION, control);
                        Component tip = ClientConfig.get(ClientConfig.PRACTICE_TIPS) ? p.tipComponent() : Component.empty();
                        stop(Component.translatable("practice.immersive_brewing.workshop.result.kettle", Component.translatable(Grade.of(quality).key()),
                                quality, control, tip), true);
                        return;
                    }
                }
                p.tick(tool == WorkshopParts.K_PADDLE ? px : 0, track.broadness(), track.depth());
                if (p.readyToFinalize()) {
                    control = p.finalizeControl();
                    p.markFinalized();
                    sound(ModSounds.KETTLE_SETTLE.get(), BrewingSounds.Layer.CONTACT);
                }
            }
            case MORTAR -> {
                MortarProcess m = mortar;
                if (tool == WorkshopParts.M_PESTLE && px > 0) m.grind(px, track.u(), track.v(), effort.value);
                if (tool == WorkshopParts.M_SCRAPER && px > 0) {
                    int prevFolds = m.foldStrokes();
                    m.fold(px);
                    if (m.foldStrokes() > prevFolds) sound(ModSounds.MORTAR_SCRAPE.get(), BrewingSounds.Layer.CONTACT);
                }
                m.tick();
            }
            case ALEMBIC -> {
                AlembicProcess a = alembic;
                a.tick();
                if (a.finished()) {
                    int d = a.distillation();
                    int qOut = QualityMath.purified(a.setup().qualityIn(), d, a.setup().cap());
                    sound(ModSounds.BREW_COMPLETE.get(), BrewingSounds.Layer.COMPLETE);
                    Component tip = ClientConfig.get(ClientConfig.PRACTICE_TIPS) ? Component.translatable(a.tipKey()) : Component.empty();
                    stop(Component.translatable("practice.immersive_brewing.workshop.result.alembic", d, qOut, tip), true);
                }
            }
            default -> { }
        }
        revision++;
    }

    private void sound(SoundEvent sound) {
        sound(sound, BrewingSounds.Layer.CONTACT);
    }

    private void sound(SoundEvent sound, BrewingSounds.Layer layer) {
        var mc = Minecraft.getInstance();
        var level = mc == null ? null : mc.level;
        float vol = BrewingSounds.gain(layer) * 0.55F;
        if (level != null && vol > 0.001F) {
            level.playLocalSound(pos.getX() + 0.5, pos.getY() + 0.7, pos.getZ() + 0.5, sound, SoundSource.BLOCKS,
                    vol, StationSoundManager.pitchFromSequence(++effects), false);
        }
    }

    // ---- presentation ----

    private CompoundTag snapshot() {
        CompoundTag t = new CompoundTag();
        t.putByte("kind", (byte) kind.ordinal());
        t.putByte("state", (byte) com.otectus.immersivebrewing.batch.JobState.RUNNING.ordinal());
        t.putBoolean("physical", true);
        t.putBoolean("practice", true);
        t.putUUID("job", PRACTICE_JOB);
        ListTag held = new ListTag();
        if (tool >= 0) {
            CompoundTag h = new CompoundTag();
            h.putByte("part", (byte) tool);
            h.putString("name", Component.translatable("practice.immersive_brewing.workshop.you").getString());
            h.putUUID("id", self);
            h.putFloat("x", (float) track.u());
            h.putFloat("z", (float) track.v());
            h.putBoolean("contact", track.contact());
            h.putBoolean("deep", track.deep());
            held.add(h);
        }
        t.put("held", held);
        switch (kind) {
            case KETTLE -> {
                t.putByte("op", (byte) com.otectus.immersivebrewing.batch.Operation.BREW.ordinal());
                t.putBoolean("paddle", true);
                CompoundTag k = new CompoundTag();
                kettle.writeSnapshot(k);
                t.put("kettle", k);
                ItemStack practiceOutput = LedgerCodec.loadStack(practice.getCompound("output"));
                if (!practiceOutput.isEmpty()) t.put("jobOutput", LedgerCodec.saveStack(practiceOutput));
                if (pourQueue > 0 || fillQueue > 0) {
                    var level = Minecraft.getInstance().level;
                    long game = level == null ? 0 : level.getGameTime();
                    t.putByte("queue", (byte) (pourQueue > 0 ? 1 : 2));
                    t.putByte("queued", (byte) Math.max(pourQueue, fillQueue));
                    t.putLong("queueAt", game + Math.max(0, queueAt - ticks));
                }
                t.put("doseItems", practice.getList("doseItems", Tag.TAG_STRING).copy());
                t.putIntArray("stageColors", practice.getIntArray("stageColors"));
                ListTag portions = new ListTag();
                ItemStack input = LedgerCodec.loadStack(practice.getCompound("input"));
                ItemStack output = LedgerCodec.loadStack(practice.getCompound("output"));
                if (input.isEmpty()) input = PotionContents.createItemStack(Items.POTION, Potions.WATER);
                for (int i = 0; i < kettle.portions(); i++) {
                    ItemStack shown = kettle.portion(i) == KettleProcess.Portion.READY && !output.isEmpty() ? output : input;
                    CompoundTag item = LedgerCodec.saveStack(shown);
                    portions.add(item);
                }
                t.put("portionItems", portions);
            }
            case MORTAR -> {
                t.putByte("op", (byte) com.otectus.immersivebrewing.batch.Operation.PREPARE.ordinal());
                CompoundTag m = new CompoundTag();
                mortar.writeSnapshot(m);
                t.put("mortar", m);
                t.put("reagent", practice.getCompound("reagent").copy());
                t.putInt("units", Math.max(1, mortar.setup().units()));
                t.putBoolean("preparable", true);
            }
            case ALEMBIC -> {
                t.putByte("op", (byte) com.otectus.immersivebrewing.batch.Operation.PURIFY.ordinal());
                CompoundTag a = new CompoundTag();
                alembic.writeSnapshot(a);
                t.put("alembic", a);
                t.put("charge", practice.getCompound("input").copy());
                t.putInt("chargeCount", Math.max(1, alembic.setup().groups() * alembic.setup().groupSize()));
                t.putInt("coolantMb", 1000);
                t.putInt("coolantCapacity", 1000);
                t.putInt("coolantNeed", 250);
            }
            default -> { }
        }
        return t;
    }
}
