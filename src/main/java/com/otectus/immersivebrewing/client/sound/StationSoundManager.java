package com.otectus.immersivebrewing.client.sound;

import com.otectus.immersivebrewing.batch.Operation;
import com.otectus.immersivebrewing.block.StationBlock;
import com.otectus.immersivebrewing.blockentity.StationBlockEntity;
import com.otectus.immersivebrewing.blockentity.StationVisual;
import com.otectus.immersivebrewing.client.ClientSession;
import com.otectus.immersivebrewing.client.presentation.StationAnchors;
import com.otectus.immersivebrewing.network.packet.StationEffectEvent;
import com.otectus.immersivebrewing.registry.ModSounds;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;

import java.util.*;

/**
 * One owner for productive apparatus audio (§5.2). Entries contain values only, never retained world objects.
 *
 * <p>Keeps the 24-block range, 4 prioritized stations, 2 secondary voices, 6 total loop ceiling, 250 ms reselection,
 * 1,000 ms stale cutoff, kettle simmer/boil hysteresis (>0.70 / <0.65 over 6 ticks), foam hiss trigger (>0.60, rearm
 * <0.40), 4-tick mortar contact throttle, 60-tick unchanged-blocker warning throttle, and shared {@link BrewingSounds#gain}
 * volume routing.
 */
public final class StationSoundManager {
    private static final double RANGE_SQ = 24.0 * 24.0;
    private static final int MAX_LOOPS = 6;
    private static final long MORTAR_CONTACT_THROTTLE_TICKS = 4L;
    private static final long BLOCKER_WARN_THROTTLE_MS = 3000L; // 60 ticks

    private record Key(ResourceLocation dimension, long pos, UUID incarnation, UUID job) {}
    private static final Map<Key, Entry> ENTRIES = new HashMap<>();
    private static final Map<UUID, Long> SEQUENCES = new LinkedHashMap<>();
    private static final Map<UUID, EnumMap<StationEffectEvent.Kind, Long>> ACKS = new HashMap<>();
    private static final Set<UUID> COMPLETED_JOBS = new LinkedHashSet<>();
    private static final Map<UUID, Long> LAST_PRESS_TICK = new HashMap<>();
    private static final Map<UUID, BlockerThrottle> BLOCKER_THROTTLE = new HashMap<>();
    private static ResourceLocation dimension;
    private static Object worldIdentity;
    private static long nextSelection;
    private static final Set<Key> SELECTED = new HashSet<>();

    private record BlockerThrottle(int index, long lastWarnMs) {}

    private static final class Entry {
        StationVisual visual;
        Vec3 anchor;
        long seen, fresh, revision = -1, contactStep = -1, lastContactTick = Long.MIN_VALUE, nextDrip;
        boolean boiling;
        boolean foamArmed = true;
        Loop body, retiringBody, paddle;

        void stop() {
            if (body != null) { body.finish(); body = null; }
            if (retiringBody != null) { retiringBody.finish(); retiringBody = null; }
            if (paddle != null) { paddle.finish(); paddle = null; }
        }
    }

    public static void observe(StationBlockEntity station) {
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || station.isRemoved()) return;
        ensureWorld();
        var v = station.visual();
        if (v.incarnation().equals(StationVisual.NONE)) return;
        Key key = new Key(dimension, station.getBlockPos().asLong(), v.incarnation(), v.jobId());
        long now = Util.getMillis();
        Entry e = ENTRIES.computeIfAbsent(key, ignored -> new Entry());
        e.seen = now;
        if (e.revision != v.revision()) {
            e.fresh = now;
            e.revision = v.revision();
        }
        e.visual = v;
        var local = v.operation() == Operation.BREW || v.operation() == Operation.FINISH ? StationAnchors.KETTLE_RIM
                : v.operation() == Operation.PREPARE ? StationAnchors.MORTAR_CENTER
                : v.alembic().collecting() ? StationAnchors.ALEMBIC_RECEIVER : StationAnchors.ALEMBIC_WASTE;
        e.anchor = StationAnchors.world(station.getBlockPos(), station.getBlockState().getValue(StationBlock.FACING), local);
    }

    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            clear();
            return;
        }
        ensureWorld();
        long now = Util.getMillis();
        long gameTick = mc.level.getGameTime();
        ENTRIES.entrySet().removeIf(entry -> {
            if (now - entry.getValue().seen <= 1000 && mc.level.hasChunkAt(BlockPos.of(entry.getKey().pos()))) return false;
            entry.getValue().stop();
            SELECTED.remove(entry.getKey());
            ACKS.remove(entry.getKey().incarnation());
            return true;
        });
        if (now >= nextSelection) {
            nextSelection = now + 250;
            List<Key> candidates = ENTRIES.entrySet().stream()
                    .filter(e -> eligible(e.getValue(), now))
                    .filter(e -> mc.player.distanceToSqr(e.getValue().anchor) <= RANGE_SQ)
                    .sorted(Comparator.comparingDouble(e -> priority(e.getKey(), e.getValue())))
                    .limit(4)
                    .map(Map.Entry::getKey)
                    .toList();
            SELECTED.clear();
            SELECTED.addAll(candidates);
        }

        float loopGain = BrewingSounds.gain(BrewingSounds.Layer.LOOP);
        float contactGain = BrewingSounds.gain(BrewingSounds.Layer.CONTACT);
        int secondaryVoices = 0;

        for (var item : ENTRIES.entrySet()) {
            Entry e = item.getValue();
            var v = e.visual;
            boolean audible = !mc.isPaused() && SELECTED.contains(item.getKey()) && eligible(e, now);
            if (!audible) {
                if (e.body != null) e.body.target(0, 1);
                if (e.retiringBody != null) e.retiringBody.target(0, 1);
                if (e.paddle != null) e.paddle.target(0, 1);
                continue;
            }
            if (e.retiringBody != null && e.retiringBody.isStopped()) e.retiringBody = null;

            if (v.operation() == Operation.BREW || v.operation() == Operation.FINISH) {
                if (loopGain <= 0F) {
                    if (e.body != null) e.body.finish();
                    if (e.retiringBody != null) e.retiringBody.finish();
                    if (e.paddle != null) e.paddle.finish();
                    e.body = e.retiringBody = e.paddle = null;
                } else {
                    // Simmer/boil hysteresis: simmer <0.68, switch to boil >0.70, return to simmer <0.65 (6-tick fade).
                    boolean wantBoil = e.boiling ? v.heat() >= 0.65F : v.heat() > 0.70F;
                    if (wantBoil != e.boiling && e.body != null) {
                        if (e.retiringBody != null) e.retiringBody.finish();
                        e.retiringBody = e.body;
                        e.retiringBody.target(0F, 1F);
                        e.body = null;
                    }
                    e.boiling = wantBoil;
                    SoundEvent bodySound = e.boiling ? ModSounds.KETTLE_BOIL.get() : ModSounds.KETTLE_SIMMER.get();
                    if (v.heat() > 0.30F) {
                        e.body = ensure(e.body, bodySound, e.anchor);
                        if (e.body != null) {
                            float targetVol = e.boiling
                                    ? loopGain * Math.min(1F, (v.heat() - 0.55F) * 2.2F) * 0.65F
                                    : loopGain * Math.max(0F, Math.min(1F, (v.heat() - 0.30F) * 2.5F)) * 0.60F;
                            e.body.target(targetVol, 0.85F + v.heat() * 0.35F);
                        }
                    } else if (e.body != null) {
                        e.body.target(0F, 1F);
                    }
                    if (Math.abs(v.circulation()) > 0.03F && secondaryVoices++ < 2) {
                        e.paddle = ensure(e.paddle, ModSounds.PADDLE_SWIRL.get(), e.anchor);
                        if (e.paddle != null) {
                            e.paddle.target(loopGain * Math.abs(v.circulation()) * 0.35F, 0.8F + Math.abs(v.circulation()) * 0.3F);
                        }
                    } else if (e.paddle != null) {
                        e.paddle.target(0F, 1F);
                    }
                }
                // Foam hiss once on crossing trouble >0.60, rearm below 0.40.
                if (v.trouble() < 0.40F) {
                    e.foamArmed = true;
                } else if (v.trouble() > 0.60F && e.foamArmed && contactGain > 0F) {
                    e.foamArmed = false;
                    play(e.anchor, ModSounds.FOAM_HISS.get(), contactGain * 0.45F, 1.0F);
                }
            } else if (v.operation() == Operation.PREPARE && v.mortar().workRate() > 0.0005F && contactGain > 0F) {
                if (e.contactStep != v.simulationStep() && gameTick - e.lastContactTick >= MORTAR_CONTACT_THROTTLE_TICKS) {
                    e.contactStep = v.simulationStep();
                    e.lastContactTick = gameTick;
                    SoundEvent sound = mortarMaterialSound(v.mortar().mode());
                    play(e.anchor, sound, contactGain * 0.45F, pitchFromSequence(v.simulationStep()));
                }
            } else if (v.operation() == Operation.PURIFY && v.alembic().condensedRate() > 0F && now >= e.nextDrip && contactGain > 0F) {
                e.nextDrip = now + Math.max(250L, Math.min(1000L, (long) (1000.0 - v.alembic().condensedRate() * 200000.0)));
                play(e.anchor, ModSounds.CONDENSATE_DROP.get(), contactGain * 0.38F, pitchFromSequence(v.simulationStep()));
            }
        }
    }

    /** Material-matched mortar contact sound: crush (crystalline/brittle), grind (fibrous), mash (soft/liquid). */
    public static SoundEvent mortarMaterialSound(int mode) {
        return switch (mode) {
            case 2, 4 -> ModSounds.MORTAR_MASH.get();
            case 1 -> ModSounds.MORTAR_GRIND.get();
            default -> ModSounds.MORTAR_CRUSH.get();
        };
    }

    /** Deterministic ±3% pitch jitter from accepted event sequence (§5.2). */
    public static float pitchFromSequence(long sequence) {
        return switch ((int) Math.floorMod(sequence, 3L)) {
            case 0 -> 0.97F;
            case 1 -> 1.00F;
            default -> 1.03F;
        };
    }

    private static boolean eligible(Entry e, long now) {
        return e.visual != null && e.visual.activity() == StationVisual.Activity.WORKING && now - e.fresh <= 1000;
    }

    private static double priority(Key key, Entry e) {
        var mc = Minecraft.getInstance();
        var session = ClientSession.active();
        return mc.player.distanceToSqr(e.anchor) - (SELECTED.contains(key) ? 9 : 0)
                - (session != null && !session.practice && session.pos.asLong() == key.pos() ? 10000 : 0);
    }

    private static void ensureWorld() {
        var level = Minecraft.getInstance().level;
        if (worldIdentity != level) {
            clear();
            worldIdentity = level;
            dimension = level.dimension().location();
        }
    }

    public static void accepted(StationEffectEvent event) {
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || !mc.level.hasChunkAt(event.pos())) return;
        ensureWorld();
        if (!(mc.level.getBlockEntity(event.pos()) instanceof StationBlockEntity station)) return;
        var visual = station.visual();
        if (!visual.incarnation().equals(event.incarnation())
                || event.sequence() <= SEQUENCES.getOrDefault(event.incarnation(), -1L)) return;
        if (Math.abs(mc.level.getGameTime() - event.sampleTime()) > 40) return;
        if (!visual.jobId().equals(event.jobId())
                && event.kind() != StationEffectEvent.Kind.COMPLETE
                && event.kind() != StationEffectEvent.Kind.LOAD
                && event.kind() != StationEffectEvent.Kind.COLLECT
                && event.kind() != StationEffectEvent.Kind.WATER
                && event.kind() != StationEffectEvent.Kind.GRAB
                && event.kind() != StationEffectEvent.Kind.DROP
                && event.kind() != StationEffectEvent.Kind.SETTLED
                && event.kind() != StationEffectEvent.Kind.BLOCKED) return;

        SEQUENCES.put(event.incarnation(), event.sequence());
        while (SEQUENCES.size() > 256) {
            UUID oldest = SEQUENCES.keySet().iterator().next();
            SEQUENCES.remove(oldest);
            ACKS.remove(oldest);
            LAST_PRESS_TICK.remove(oldest);
            BLOCKER_THROTTLE.remove(oldest);
        }
        long nowMs = Util.getMillis();
        ACKS.computeIfAbsent(event.incarnation(), ignored -> new EnumMap<>(StationEffectEvent.Kind.class))
                .put(event.kind(), nowMs);

        // Stop loops immediately on seal or completion so no residual loop leaks past sealing.
        if (event.kind() == StationEffectEvent.Kind.SEAL || event.kind() == StationEffectEvent.Kind.COMPLETE) {
            stopLoopsAt(event.pos());
        }

        var session = ClientSession.active();
        if (event.kind() == StationEffectEvent.Kind.ADDITION && session != null && !session.practice
                && session.pos.equals(event.pos()) && session.display.hasUUID("job")
                && event.jobId().equals(session.display.getUUID("job"))) {
            session.acceptedAddition(event.index());
        }
        if (mc.player.distanceToSqr(event.pos().getCenter()) > RANGE_SQ) return;

        if (event.kind() == StationEffectEvent.Kind.COMPLETE) {
            if (!StationVisual.NONE.equals(event.jobId())) {
                if (!COMPLETED_JOBS.add(event.jobId())) return;
                while (COMPLETED_JOBS.size() > 256) {
                    COMPLETED_JOBS.remove(COMPLETED_JOBS.iterator().next());
                }
            }
        }
        if (event.kind() == StationEffectEvent.Kind.PRESS) {
            long tick = mc.level.getGameTime();
            Long prev = LAST_PRESS_TICK.get(event.incarnation());
            if (prev != null && tick - prev < MORTAR_CONTACT_THROTTLE_TICKS) return;
            LAST_PRESS_TICK.put(event.incarnation(), tick);
        }
        if (event.kind() == StationEffectEvent.Kind.BLOCKED) {
            BlockerThrottle prev = BLOCKER_THROTTLE.get(event.incarnation());
            if (prev != null && prev.index() == event.index() && nowMs - prev.lastWarnMs() < BLOCKER_WARN_THROTTLE_MS) {
                return;
            }
            BLOCKER_THROTTLE.put(event.incarnation(), new BlockerThrottle(event.index(), nowMs));
        }

        SoundEvent sound = switch (event.kind()) {
            case ADDITION -> ModSounds.INGREDIENT_ADD.get();
            case FOLD -> ModSounds.MORTAR_SCRAPE.get();
            case SETTLED -> ModSounds.KETTLE_SETTLE.get();
            case BLOCKED -> ModSounds.CUE_WARNING.get();
            case RECEIVER -> ModSounds.RECEIVER_SWITCH.get();
            case VALVE -> ModSounds.VALVE_TURN.get();
            case COMPLETE -> ModSounds.BREW_COMPLETE.get();
            case SEAL, RESUME, GRAB, DROP -> ModSounds.PESTLE_LIFT.get();
            case PRESS -> mortarMaterialSound(visual.mortar().mode());
            case POUR -> ModSounds.KETTLE_POUR.get();
            case FILL -> ModSounds.BOTTLE_FILL.get();
            default -> ModSounds.BOTTLE_CLINK.get();
        };
        BrewingSounds.Layer layer = switch (event.kind()) {
            case COMPLETE -> BrewingSounds.Layer.COMPLETE;
            case BLOCKED -> BrewingSounds.Layer.WARNING;
            default -> BrewingSounds.Layer.CONTACT;
        };
        float gain = BrewingSounds.gain(layer);
        if (gain <= 0F) return;

        Vec3 anchor = StationAnchors.world(event.pos(), station.getBlockState().getValue(StationBlock.FACING),
                event.kind() == StationEffectEvent.Kind.ADDITION || event.kind() == StationEffectEvent.Kind.WATER
                        || event.kind() == StationEffectEvent.Kind.POUR ? StationAnchors.KETTLE_ENTRY
                        : event.kind() == StationEffectEvent.Kind.RECEIVER ? StationAnchors.ALEMBIC_CONDENSER
                        : new Vec3(0.5, 0.6, 0.5));
        play(anchor, sound, gain * 0.55F, pitchFromSequence(event.sequence()));
    }

    private static void stopLoopsAt(BlockPos pos) {
        long packed = pos.asLong();
        for (var entry : ENTRIES.entrySet()) {
            if (entry.getKey().pos() == packed) {
                entry.getValue().stop();
            }
        }
    }

    public static long acknowledgementAge(StationBlockEntity station, StationEffectEvent.Kind kind) {
        var events = ACKS.get(station.visual().incarnation());
        return events == null || !events.containsKey(kind) ? Long.MAX_VALUE : Util.getMillis() - events.get(kind);
    }

    private static void play(Vec3 anchor, SoundEvent sound, float volume, float pitch) {
        var level = Minecraft.getInstance().level;
        if (level != null && volume > 0.001F) {
            level.playLocalSound(anchor.x, anchor.y, anchor.z, sound, SoundSource.BLOCKS, volume, pitch, false);
        }
    }

    private static Loop ensure(Loop old, SoundEvent sound, Vec3 anchor) {
        if (old != null && !old.isStopped()) return old;
        if (Loop.live >= MAX_LOOPS) return null;
        Loop loop = new Loop(sound, anchor);
        Minecraft.getInstance().getSoundManager().play(loop);
        return loop;
    }

    public static void remove(BlockPos pos) {
        ENTRIES.entrySet().removeIf(entry -> {
            if (entry.getKey().pos() != pos.asLong()) return false;
            entry.getValue().stop();
            SELECTED.remove(entry.getKey());
            ACKS.remove(entry.getKey().incarnation());
            LAST_PRESS_TICK.remove(entry.getKey().incarnation());
            BLOCKER_THROTTLE.remove(entry.getKey().incarnation());
            return true;
        });
    }

    public static int trackedStations() { return ENTRIES.size(); }
    public static int loopVoices() { return Loop.live; }

    public static void clear() {
        ENTRIES.values().forEach(Entry::stop);
        ENTRIES.clear();
        SEQUENCES.clear();
        ACKS.clear();
        COMPLETED_JOBS.clear();
        LAST_PRESS_TICK.clear();
        BLOCKER_THROTTLE.clear();
        SELECTED.clear();
        dimension = null;
        worldIdentity = null;
        nextSelection = 0;
    }

    private static final class Loop extends AbstractTickableSoundInstance {
        static int live;
        private static final float FADE_RATE = 1F / 6F; // 6-tick crossfade/fade-out (§5.2)
        float targetVolume, targetPitch = 1F;
        boolean released;

        Loop(SoundEvent sound, Vec3 anchor) {
            super(sound, SoundSource.BLOCKS, RandomSource.create());
            looping = true;
            delay = 0;
            volume = 0.0001F;
            relative = false;
            attenuation = SoundInstance.Attenuation.LINEAR;
            x = anchor.x;
            y = anchor.y;
            z = anchor.z;
            live++;
        }

        void target(float volume, float pitch) {
            targetVolume = volume;
            targetPitch = pitch;
        }

        void finish() {
            if (!released) {
                released = true;
                live = Math.max(0, live - 1);
            }
            stop();
        }

        @Override
        public void tick() {
            float diff = targetVolume - volume;
            if (Math.abs(diff) <= FADE_RATE * 0.25F) {
                volume = targetVolume;
            } else {
                volume += Math.signum(diff) * Math.max(Math.abs(diff) * 0.35F, FADE_RATE * 0.12F);
            }
            pitch += (targetPitch - pitch) * 0.3F;
            if (targetVolume <= 0F && volume < 0.002F) finish();
        }
    }

    private StationSoundManager() {}
}
