package com.otectus.immersivebrewing.client.workshop;

import com.otectus.immersivebrewing.blockentity.BrewersKettleBlockEntity;
import com.otectus.immersivebrewing.blockentity.StationBlockEntity;
import com.otectus.immersivebrewing.client.ClientPacketHandler;
import com.otectus.immersivebrewing.client.StationNotices;
import com.otectus.immersivebrewing.client.sound.BrewingSounds;
import com.otectus.immersivebrewing.client.sound.StationSoundManager;
import com.otectus.immersivebrewing.config.ClientConfig;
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
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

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

    @Nullable
    private static SessionKind pendingKind;
    @Nullable
    private static CompoundTag pending;
    private static int pendingTicks;
    private static long pendingEpoch;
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
    @Nullable
    private final ResourceKey<Level> dimension;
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
                          long syncEpoch, @Nullable ResourceKey<Level> dimension) {
        this.pos = pos.immutable();
        this.kind = kind;
        this.sessionKind = sessionKind;
        this.practice = practice.copy();
        this.self = self;
        this.syncEpoch = syncEpoch;
        this.dimension = dimension;
        this.track = kind == WorkshopKind.KETTLE ? new ToolTrack(WorkshopParts.KETTLE_HX, WorkshopParts.KETTLE_HZ)
                : new ToolTrack(WorkshopParts.MORTAR_R, WorkshopParts.MORTAR_R);
    }

    // ---- lifecycle ----

    public static Component stationName(SessionKind kind) {
        return Component.translatable("practice.immersive_brewing.workshop.station." + kind.name().toLowerCase(Locale.ROOT));
    }

    /** A practice setup arrived: start now if the working view is open at an idle station of that kind, else wait for one. */
    public static void request(SessionKind kind, CompoundTag practice) {
        var mc = Minecraft.getInstance();
        pendingKind = kind;
        pending = practice.copy();
        pendingTicks = 0;
        pendingEpoch = ClientPacketHandler.committedSyncEpoch();
        pendingDimension = mc.level == null ? null : mc.level.dimension();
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
        if (pending == null || pendingKind == null || at == null || k == null || mc.level == null || mc.player == null) return false;
        if (pendingDimension != null && !pendingDimension.equals(mc.level.dimension())) {
            cancelPending(null);
            return false;
        }
        long liveEpoch = ClientPacketHandler.committedSyncEpoch();
        if (pendingEpoch > 0 && liveEpoch > 0 && liveEpoch != pendingEpoch) {
            cancelPending(Component.translatable("practice.immersive_brewing.workshop.interrupted"));
            return false;
        }
        if (k != kindOf(pendingKind)) {
            StationNotices.show(at, Component.translatable("practice.immersive_brewing.workshop.waiting", stationName(pendingKind)), false);
            return false;
        }
        if (!(mc.level.getBlockEntity(at) instanceof StationBlockEntity station) || station.workshopView().contains("state")) {
            StationNotices.show(at, Component.translatable("practice.immersive_brewing.workshop.busy"), true);
            return false;
        }
        PracticeBench bench = new PracticeBench(at, k, pendingKind, pending, mc.player.getUUID(), liveEpoch, mc.level.dimension());
        if (!bench.build(station)) return false;
        ClientWorkshop.resetHand();
        active = bench;
        pending = null;
        pendingKind = null;
        pendingTicks = 0;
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
        if (pending == null && pendingKind == null) return;
        pending = null;
        pendingKind = null;
        pendingTicks = 0;
        pendingDimension = null;
        if (reason != null) StationNotices.show(reason, false);
    }

    public static boolean canRetry(BlockPos pos) {
        return active == null && retryTicksLeft > 0 && lastPractice != null && lastKind != null && lastPos != null && lastPos.equals(pos);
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
        retryTicksLeft = 0;
        request(k, p);
        return active(pos);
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

    /** Ends the practice cleanly: clears synthetic hands, camera inspect, transfers and sound; nothing is kept. */
    public static void stop(@Nullable Component reason) {
        stop(reason, false);
    }

    private static void stop(@Nullable Component reason, boolean completed) {
        if (active == null) return;
        PracticeBench finished = active;
        active = null;
        ClientWorkshop.resetHand();
        WorkshopTransfers.abandonLocal();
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
        if (active != null) {
            active = null;
            WorkshopTransfers.abandonLocal();
            WorkshopCamera.clearInspect();
        }
        pending = null;
        pendingKind = null;
        pendingTicks = 0;
        pendingDimension = null;
        lastKind = null;
        lastPractice = null;
        lastPos = null;
        lastDimension = null;
        retryTicksLeft = 0;
    }

    /** The practice snapshot drawn instead of the station's own state, for this player only. */
    @Nullable
    public static CompoundTag snapshotAt(BlockPos pos) {
        return active(pos) ? active.snapshot() : null;
    }

    private boolean build(StationBlockEntity station) {
        try {
            CompoundTag setup = practice.getCompound("setup");
            switch (kind) {
                case KETTLE -> {
                    List<Integer> free = new ArrayList<>();
                    for (int i = 0; i < BrewersKettleBlockEntity.RACK_SIZE; i++) {
                        if (station.inventory().getStackInSlot(BrewersKettleBlockEntity.RACK + i).isEmpty()) free.add(i);
                    }
                    int servings = Math.min(practice.getInt("servings"), free.size());
                    if (servings < 1) {
                        StationNotices.show(pos, Component.translatable("practice.immersive_brewing.workshop.rack_full"), true);
                        return false;
                    }
                    int[] slots = new int[servings];
                    for (int i = 0; i < servings; i++) slots[i] = free.get(i);
                    kettle = KettleProcess.begin(KettleProcess.Setup.load(setup), slots, self);
                }
                case MORTAR -> mortar = MortarProcess.begin(MortarProcess.Setup.load(setup), self);
                case ALEMBIC -> {
                    alembic = AlembicProcess.begin(AlembicProcess.Setup.load(setup), self);
                    alembic.setClamped(false);
                }
                case RACK -> {
                    return false;
                }
            }
            return true;
        } catch (RuntimeException e) {
            StationNotices.show(Component.translatable("notice.immersive_brewing.practice_unavailable"), true);
            return false;
        }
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
        if (active == null || !active.pos.equals(ClientWorkshop.focus())) return null;
        if (action == WorkshopAction.LEAVE || action == WorkshopAction.SWITCH_STATION || action == WorkshopAction.FOCUS) {
            if (action != WorkshopAction.FOCUS) stop(null);
            return null;
        }
        if (action == WorkshopAction.DRAWER || action == WorkshopAction.BOOK || action == WorkshopAction.SETUP_PAGE) {
            Component why = Component.translatable("practice.immersive_brewing.workshop.no_real");
            StationNotices.show(active.pos, why, true);
            return new Outcome(false, why);
        }
        active.effort = chosen;
        active.deep = deep;
        Component refusal = active.apply(part, action, argument, x, z, contact, batch);
        if (refusal != null && action != WorkshopAction.SAMPLE) StationNotices.show(active.pos, refusal, true);
        if (active != null) active.revision++;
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
        if (mc.level == null) {
            clear();
            return;
        }
        if (mc.isPaused()) return;
        long liveEpoch = ClientPacketHandler.committedSyncEpoch();

        // Expire pending request after 600 unpaused client ticks or dimension/epoch invalidation (§6.3).
        if (pending != null && pendingKind != null) {
            if (pendingDimension != null && !pendingDimension.equals(mc.level.dimension())) {
                cancelPending(null);
            } else if (pendingEpoch > 0 && liveEpoch > 0 && liveEpoch != pendingEpoch) {
                cancelPending(Component.translatable("practice.immersive_brewing.workshop.interrupted"));
            } else if (++pendingTicks >= PENDING_TIMEOUT_TICKS) {
                cancelPending(Component.translatable("practice.immersive_brewing.workshop.expired"));
            }
        }

        // Tick down retry summary window; invalidate if dimension or sync epoch changed.
        if (retryTicksLeft > 0) {
            if ((lastDimension != null && !lastDimension.equals(mc.level.dimension()))
                    || (lastEpoch > 0 && liveEpoch > 0 && liveEpoch != lastEpoch)) {
                retryTicksLeft = 0;
            } else {
                retryTicksLeft--;
            }
        }

        if (active == null) return;
        if (active.dimension != null && !active.dimension.equals(mc.level.dimension())) {
            stop(null);
            return;
        }
        if (active.syncEpoch > 0 && liveEpoch > 0 && liveEpoch != active.syncEpoch) {
            stop(Component.translatable("practice.immersive_brewing.workshop.interrupted"));
            return;
        }
        if (!active.pos.equals(ClientWorkshop.focus())) {
            stop(null);
            return;
        }
        if (!(mc.level.getBlockEntity(active.pos) instanceof StationBlockEntity station) || station.isRemoved()) {
            stop(Component.translatable("practice.immersive_brewing.workshop.interrupted"));
            return;
        }
        if (station.workshopView().contains("state")) {
            // Another player started a real batch on this station while we were practising (§6.3).
            stop(Component.translatable("practice.immersive_brewing.workshop.interrupted"));
            return;
        }
        active.step();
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
        var level = Minecraft.getInstance().level;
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
                ItemStack practiceOutput = ItemStack.of(practice.getCompound("output"));
                if (!practiceOutput.isEmpty()) t.put("jobOutput", practiceOutput.save(new CompoundTag()));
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
                ItemStack input = ItemStack.of(practice.getCompound("input"));
                ItemStack output = ItemStack.of(practice.getCompound("output"));
                if (input.isEmpty()) input = PotionUtils.setPotion(new ItemStack(Items.POTION), Potions.WATER);
                for (int i = 0; i < kettle.portions(); i++) {
                    ItemStack shown = kettle.portion(i) == KettleProcess.Portion.READY && !output.isEmpty() ? output : input;
                    CompoundTag item = shown.save(new CompoundTag());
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
                t.putInt("units", 1);
                t.putBoolean("preparable", true);
            }
            case ALEMBIC -> {
                t.putByte("op", (byte) com.otectus.immersivebrewing.batch.Operation.PURIFY.ordinal());
                CompoundTag a = new CompoundTag();
                alembic.writeSnapshot(a);
                t.put("alembic", a);
                t.put("charge", practice.getCompound("input").copy());
                t.putInt("chargeCount", 3);
                t.putInt("coolantMb", 1000);
                t.putInt("coolantCapacity", 1000);
                t.putInt("coolantNeed", 250);
            }
            default -> { }
        }
        return t;
    }
}
