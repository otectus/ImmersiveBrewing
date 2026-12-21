package com.otectus.immersivebrewing.client.particle;

import com.otectus.immersivebrewing.batch.JobState;
import com.otectus.immersivebrewing.batch.Operation;
import com.otectus.immersivebrewing.block.StationBlock;
import com.otectus.immersivebrewing.blockentity.AlembicBlockEntity;
import com.otectus.immersivebrewing.blockentity.ApothecaryMortarBlockEntity;
import com.otectus.immersivebrewing.blockentity.BrewersKettleBlockEntity;
import com.otectus.immersivebrewing.blockentity.StationBlockEntity;
import com.otectus.immersivebrewing.blockentity.StationView;
import com.otectus.immersivebrewing.blockentity.StationVisual;
import com.otectus.immersivebrewing.client.presentation.BrewingPalette;
import com.otectus.immersivebrewing.client.presentation.PresentationPolicy;
import com.otectus.immersivebrewing.client.presentation.StationAnchors;
import com.otectus.immersivebrewing.registry.ModItems;
import com.otectus.immersivebrewing.registry.ModParticles;
import com.otectus.immersivebrewing.workshop.AlembicProcess;
import com.otectus.immersivebrewing.workshop.WorkshopParts;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.particle.Particle;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Ambient and transition world effects that follow the synced station view (§5.2).
 *
 * <p>All paths route through {@link #claim} enforcing at most 1 particle per station per tick,
 * 12 per station per second, 128 globally per second, 12 live per station, and 256 live globally,
 * prioritized by transition, contact, then ambient. State resets by (dimension, position,
 * incarnation, job).
 */
public final class StationParticles {
    private static final double RANGE_SQ = 24 * 24;
    private static final int GLOBAL_PER_SECOND = 128;
    private static final int STATION_PER_SECOND = 12;
    private static final int LIVE_GLOBAL_CAP = 256;
    private static final int LIVE_STATION_CAP = 12;

    private record StationKey(ResourceLocation dimension, long pos) {}

    private static final class StationState {
        UUID incarnation = StationVisual.NONE;
        UUID job = StationVisual.NONE;
        long revision = -1L;
        long receivedMs;
        StationVisual.Activity lastActivity;
        boolean readyGlinted;
        boolean clearGlinted;
        int lastBurner = -1;
        long lastEmittedTick = Long.MIN_VALUE;
    }

    private static final Map<StationKey, StationState> STATES = new HashMap<>();
    private static final Map<StationKey, Integer> STATION_SECOND = new HashMap<>();
    private static final Map<StationKey, ArrayDeque<Particle>> STATION_LIVE = new HashMap<>();
    private static final ArrayDeque<Particle> LIVE = new ArrayDeque<>();
    private static long budgetSecond = Long.MIN_VALUE;
    private static int emittedThisSecond;
    private static final DustParticleOptions HELD = new DustParticleOptions(new Vector3f(0.75F, 0.25F, 0.2F), 0.7F);
    private static final Vec3 ALEMBIC_SIEVE = new Vec3(4.9 / 16D, 14.65 / 16D, 8.3 / 16D);

    public static void tick(StationBlockEntity station) {
        Level level = station.getLevel();
        Minecraft mc = Minecraft.getInstance();
        if (level == null || mc.player == null || mc.isPaused()) return;
        BlockPos pos = station.getBlockPos();
        double distSq = mc.player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
        if (distSq > RANGE_SQ) return;

        StationKey key = new StationKey(level.dimension().location(), pos.asLong());
        StationView view = station.view();
        StationVisual visual = view.visual();
        long nowMs = Util.getMillis();
        long gameTime = level.getGameTime();

        StationState state = STATES.computeIfAbsent(key, ignored -> new StationState());
        boolean identityChanged = !state.incarnation.equals(visual.incarnation()) || !state.job.equals(visual.jobId());
        boolean firstTrack = state.lastActivity == null;
        if (identityChanged) {
            boolean sameStationNewCompletion = !firstTrack && state.incarnation.equals(visual.incarnation())
                    && visual.activity() == StationVisual.Activity.OUTPUT_READY
                    && state.lastActivity != StationVisual.Activity.OUTPUT_READY;
            state.incarnation = visual.incarnation();
            state.job = visual.jobId();
            state.revision = visual.revision();
            state.receivedMs = nowMs;
            state.readyGlinted = false;
            state.clearGlinted = false;
            state.lastBurner = -1;
            if (!sameStationNewCompletion) {
                state.lastActivity = visual.activity();
                firstTrack = true;
            }
        } else if (state.revision != visual.revision()) {
            state.revision = visual.revision();
            state.receivedMs = nowMs;
        }

        StationVisual.Activity prevActivity = state.lastActivity;
        StationVisual.Activity curActivity = visual.activity();
        state.lastActivity = curActivity;

        if (mc.options.particles().get() == ParticleStatus.MINIMAL) return;
        if (mc.options.particles().get() == ParticleStatus.DECREASED && level.random.nextBoolean()) return;

        var policy = PresentationPolicy.current();
        double distance = Math.sqrt(distSq);
        double falloff = Math.max(0.0, Math.min(1.0, (24.0 - distance) / 12.0));
        double rate = policy.particleDensity() * policy.decorativeMotion() * falloff;
        if (rate <= 0.0) return;

        long second = gameTime / 20L;
        if (budgetSecond != second) {
            budgetSecond = second;
            emittedThisSecond = 0;
            STATION_SECOND.clear();
        }
        RandomSource random = level.random;

        // Priority 1 (Transition): Detect OUTPUT_READY edge BEFORE the active guard (§5.2, P1-6).
        // Emit ONE 15-tick glint per job when readyGlint is enabled; never on initial tracking.
        if (!firstTrack && prevActivity != StationVisual.Activity.OUTPUT_READY
                && curActivity == StationVisual.Activity.OUTPUT_READY
                && !state.readyGlinted && policy.readyGlint()) {
            state.readyGlinted = true;
            Vec3 anchor = station instanceof BrewersKettleBlockEntity ? StationAnchors.KETTLE_RIM
                    : station instanceof AlembicBlockEntity ? StationAnchors.ALEMBIC_RECEIVER
                    : StationAnchors.MORTAR_CENTER;
            emitTinted(key, state, gameTime, ModParticles.GLINT.get(), world(station, anchor), 0.24, 0.01, random, BrewingPalette.WHITE);
            return;
        }

        // Recovery held mote (ambient warning when stationary in recovery).
        if (view.state() == JobState.RECOVERY) {
            if (random.nextFloat() < 0.05 * rate) {
                Vec3 pt = new Vec3(pos.getX() + 0.5, pos.getY() + 1.15, pos.getZ() + 0.5);
                emitTinted(key, state, gameTime, HELD, pt, 0.0, 0.01, random, BrewingPalette.WHITE);
            }
            return;
        }

        // Continuous working emissions stop after 1,000 ms without a fresh working sample.
        if (!visual.active() || nowMs - state.receivedMs > 1000L) return;

        if (station instanceof BrewersKettleBlockEntity) {
            int step = visual.kettle().draft();
            int prevStep = state.lastBurner;
            state.lastBurner = step;
            // Transition priority: burner rise emits one 18-tick ember.
            if (prevStep >= 0 && step > prevStep) {
                emitTinted(key, state, gameTime, ModParticles.EMBER.get(), world(station, StationAnchors.KETTLE_VENT),
                        0.12, 0.025, random, BrewingPalette.WHITE);
                return;
            }
            float heat = visual.heat();
            // Ambient priority: steam and bubbles/spatter (at most one admitted per station per tick).
            if (visual.trouble() > 0.60F && random.nextFloat() < 0.25 * rate) {
                emitTinted(key, state, gameTime, ModParticles.DROPLET.get(), world(station, StationAnchors.KETTLE_RIM),
                        0.25, 0.025, random, BrewingPalette.withAlpha(visual.accent(), 255));
                return;
            }
            if (heat > 0.18F && policy.steamDensity() > 0.0
                    && random.nextFloat() < (0.04F + 0.28F * heat) * rate * policy.steamDensity() * steam(pos)) {
                emitTinted(key, state, gameTime, ModParticles.STEAM.get(), world(station, StationAnchors.KETTLE_RIM),
                        0.22, 0.018, random, BrewingPalette.WHITE);
                return;
            }
            if (random.nextFloat() < (0.08 + 0.22 * heat) * rate) {
                ParticleOptions particle = switch (visual.particle()) {
                    case "glint", "shimmer" -> ModParticles.GLINT.get();
                    case "mote" -> ModParticles.DUST.get();
                    default -> ModParticles.BUBBLE.get();
                };
                int tint = "mote".equals(visual.particle()) ? visual.accent() : BrewingPalette.WHITE;
                emitTinted(key, state, gameTime, particle, world(station, StationAnchors.KETTLE_RIM),
                        "foam".equals(visual.particle()) ? 0.35 : 0.25, 0.016, random, tint);
            }
        } else if (station instanceof AlembicBlockEntity) {
            int heatStep = visual.alembic().heatSetting();
            int prevStep = state.lastBurner;
            state.lastBurner = heatStep;
            if (prevStep >= 0 && heatStep > prevStep) {
                emitTinted(key, state, gameTime, ModParticles.EMBER.get(),
                        world(station, new Vec3(5.0 / 16D, 2.8 / 16D, 4.4 / 16D)),
                        0.08, 0.02, random, BrewingPalette.WHITE);
                return;
            }
            if (view.operation() == Operation.PURIFY) {
                var aTag = station.workshopView().getCompound("alembic");
                boolean clamped = aTag.getBoolean("clamped");
                int cond = aTag.getByte("condensate");
                Vec3 out = world(station, visual.alembic().collecting() ? StationAnchors.ALEMBIC_OUTPUT : StationAnchors.ALEMBIC_WASTE);
                // Transition priority: clear-cut glint ONCE on first clear transition per run.
                if (cond == AlembicProcess.Condensate.CLEAR.ordinal() && !state.clearGlinted && visual.alembic().condensedRate() > 0) {
                    state.clearGlinted = true;
                    emitTinted(key, state, gameTime, ModParticles.GLINT.get(), out, 0.04, 0.008, random, BrewingPalette.WHITE);
                    return;
                }
                if (!clamped && visual.heat() > 0.20F && policy.steamDensity() > 0.0
                        && random.nextFloat() < (0.06 + 0.20 * visual.heat()) * rate * policy.steamDensity() * steam(pos)) {
                    emitTinted(key, state, gameTime, ModParticles.STEAM.get(), world(station, StationAnchors.ALEMBIC_VAPOR),
                            0.09, 0.022, random, BrewingPalette.WHITE);
                    return;
                }
                if (visual.alembic().condensedRate() > 0
                        && random.nextFloat() < 0.18 * rate * Math.min(1.0, visual.alembic().condensedRate() * 400.0)) {
                    emitTinted(key, state, gameTime, ModParticles.DROPLET.get(), out,
                            0.03, 0.0, random, BrewingPalette.withAlpha(visual.accent(), 255));
                }
            } else if (view.operation() == Operation.RECLAIM) {
                float progress = visual.progress();
                if (random.nextFloat() < (0.03 + 0.06 * progress) * rate) {
                    boolean settledSalt = random.nextFloat() < 0.25 + progress * 0.55;
                    ParticleOptions particle = settledSalt
                            ? new ItemParticleOption(ParticleTypes.ITEM, new ItemStack(ModItems.SPENT_ALCHEMICAL_SALT.get()))
                            : ModParticles.DUST.get();
                    emitTinted(key, state, gameTime, particle,
                            world(station, settledSalt ? StationAnchors.ALEMBIC_WASTE : ALEMBIC_SIEVE),
                            settledSalt ? 0.05 : 0.07, settledSalt ? 0.005 : 0.012, random, BrewingPalette.PAPER_3);
                }
            }
        } else if (station instanceof ApothecaryMortarBlockEntity) {
            var reagent = view.material();
            int mode = visual.mortar().mode();
            // Contact priority: 20-tick dust for dry powder, 16-tick chip for initial hard fracture, NO dust for liquid (mode 4).
            if (mode == 4) return;
            if (!reagent.isEmpty() && visual.mortar().pressing() && visual.mortar().workRate() > 0
                    && random.nextFloat() < 0.20 * rate * Math.min(1.0, visual.mortar().workRate() * 200.0)) {
                double x = (WorkshopParts.MORTAR_CX + visual.mortar().x() * WorkshopParts.MORTAR_R) / 16D;
                double z = (WorkshopParts.MORTAR_CZ + visual.mortar().z() * WorkshopParts.MORTAR_R) / 16D;
                Vec3 contact = new Vec3(x, (WorkshopParts.MORTAR_FLOOR + 0.65) / 16D, z);
                boolean initialHardFracture = (mode == 0 || mode == 3) && visual.progress() < 0.35F;
                ParticleOptions particle = initialHardFracture ? ModParticles.CHIP.get() : ModParticles.DUST.get();
                int tint = com.otectus.immersivebrewing.client.presentation.PresentationProfiles.reagent(reagent).color();
                emitTinted(key, state, gameTime, particle, world(station, contact), 0.07, 0.025, random, tint);
            }
        }
    }

    /** A batch's presentation profile scales its vapour (steam 0..1, 0.5 by default keeps the usual amount). */
    private static double steam(BlockPos pos) {
        var profile = com.otectus.immersivebrewing.client.presentation.PresentationProfiles.forStation(pos);
        return profile == null ? 1 : 0.5 + profile.steam();
    }

    private static Vec3 world(StationBlockEntity station, Vec3 anchor) {
        return StationAnchors.world(station.getBlockPos(), station.getBlockState().getValue(StationBlock.FACING), anchor);
    }

    private static void emitTinted(StationKey key, StationState state, long gameTime, ParticleOptions type,
                                   Vec3 point, double spread, double rise, RandomSource random, int tintRgb) {
        if (!claim(key, state, gameTime)) return;
        spawn(key, type,
                point.x + (random.nextDouble() - 0.5) * spread,
                point.y,
                point.z + (random.nextDouble() - 0.5) * spread,
                rise, tintRgb);
    }

    /**
     * Single admission gate for every particle path (§5.2):
     * ≤1/station/tick, ≤12/station/s, ≤128/s global, ≤12 live/station, ≤256 live global.
     */
    private static boolean claim(StationKey key, StationState state, long gameTime) {
        var policy = PresentationPolicy.current();
        if (policy.particleDensity() <= 0.0 || policy.decorativeMotion() <= 0.0) return false;
        if (state.lastEmittedTick == gameTime) return false;
        LIVE.removeIf(p -> !p.isAlive());
        if (LIVE.size() >= LIVE_GLOBAL_CAP) return false;
        ArrayDeque<Particle> perStation = STATION_LIVE.computeIfAbsent(key, ignored -> new ArrayDeque<>());
        perStation.removeIf(p -> !p.isAlive());
        if (perStation.size() >= LIVE_STATION_CAP) return false;
        if (emittedThisSecond >= GLOBAL_PER_SECOND || STATION_SECOND.getOrDefault(key, 0) >= STATION_PER_SECOND) {
            return false;
        }
        state.lastEmittedTick = gameTime;
        emittedThisSecond++;
        STATION_SECOND.merge(key, 1, Integer::sum);
        return true;
    }

    private static void spawn(StationKey stationKey, ParticleOptions type, double x, double y, double z, double rise, int tintRgb) {
        Particle particle = Minecraft.getInstance().particleEngine.createParticle(type, x, y, z, 0, rise, 0);
        if (particle != null) {
            if ((tintRgb & 0xFFFFFF) != 0xFFFFFF) {
                particle.setColor((tintRgb >> 16 & 255) / 255F, (tintRgb >> 8 & 255) / 255F, (tintRgb & 255) / 255F);
            }
            LIVE.addLast(particle);
            STATION_LIVE.computeIfAbsent(stationKey, ignored -> new ArrayDeque<>()).addLast(particle);
        }
    }

    public static int liveCount() {
        LIVE.removeIf(p -> !p.isAlive());
        return LIVE.size();
    }

    public static int emittedThisSecond() {
        return emittedThisSecond;
    }

    public static void remove(long pos) {
        STATES.keySet().removeIf(k -> k.pos() == pos);
        STATION_LIVE.keySet().removeIf(k -> k.pos() == pos);
        STATION_SECOND.keySet().removeIf(k -> k.pos() == pos);
    }

    public static void clear() {
        LIVE.forEach(Particle::remove);
        LIVE.clear();
        STATION_LIVE.clear();
        STATES.clear();
        STATION_SECOND.clear();
        emittedThisSecond = 0;
        budgetSecond = Long.MIN_VALUE;
    }

    private StationParticles() {}
}
