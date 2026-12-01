package com.otectus.immersivebrewing.client.particle;

import com.otectus.immersivebrewing.batch.JobState;
import com.otectus.immersivebrewing.batch.Operation;
import com.otectus.immersivebrewing.blockentity.AlembicBlockEntity;
import com.otectus.immersivebrewing.blockentity.ApothecaryMortarBlockEntity;
import com.otectus.immersivebrewing.blockentity.BrewersKettleBlockEntity;
import com.otectus.immersivebrewing.blockentity.StationBlockEntity;
import com.otectus.immersivebrewing.blockentity.StationView;
import com.otectus.immersivebrewing.blockentity.StationVisual;
import com.otectus.immersivebrewing.client.presentation.PresentationPolicy;
import com.otectus.immersivebrewing.client.presentation.StationAnchors;
import com.otectus.immersivebrewing.block.StationBlock;
import com.otectus.immersivebrewing.client.presentation.BrewingPalette;
import com.otectus.immersivebrewing.registry.ModItems;
import com.otectus.immersivebrewing.registry.ModParticles;
import com.otectus.immersivebrewing.workshop.WorkshopParts;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.particle.Particle;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import java.util.HashMap;
import java.util.Map;
import java.util.ArrayDeque;

/**
 * Ambient world effects that follow the synced station view (spec 4, 24): steam and bubbles over a working Kettle,
 * spatter when its reaction is troubled, condensate at a working Alembic, fragments at a working Mortar, and a faint
 * warning mote over a batch held for recovery. Bounded to at most one particle per station per tick, only within 24
 * blocks of the player, scaled by {@code particleDensity} (and cut back under reduced motion); vanilla's particle option
 * applies on top.
 */
public final class StationParticles {
    private static final double RANGE_SQ = 24 * 24;
    private static final int NORMAL_GLOBAL_PER_SECOND = 128, NORMAL_STATION_PER_SECOND = 12;
    private static final int REDUCED_GLOBAL_PER_SECOND = 32, REDUCED_STATION_PER_SECOND = 3;
    private static final Map<Long, Integer> stationSecond = new HashMap<>();
    private static long budgetSecond = Long.MIN_VALUE;
    private static int emittedThisSecond;
    private record Freshness(java.util.UUID incarnation, long revision, long received) {}
    private static final Map<Long, Freshness> FRESH = new HashMap<>();
    private static final Map<Long, Integer> LAST_BURNER = new HashMap<>();
    private static final Map<Long, ArrayDeque<Particle>> STATION_LIVE = new HashMap<>();
    private static final ArrayDeque<Particle> LIVE = new ArrayDeque<>();
    private static final int LIVE_NORMAL = 256, LIVE_REDUCED = 64;
    private static final DustParticleOptions HELD = new DustParticleOptions(new Vector3f(0.75F, 0.25F, 0.2F), 0.7F);
    private static final Vec3 ALEMBIC_SIEVE = new Vec3(4.9 / 16D, 14.65 / 16D, 8.3 / 16D);

    public static void tick(StationBlockEntity station) {
        Level level = station.getLevel();
        Minecraft mc = Minecraft.getInstance();
        if (level == null || mc.player == null || mc.isPaused()) return;
        BlockPos pos = station.getBlockPos();
        if (mc.player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > RANGE_SQ) return;
        double distance = Math.sqrt(mc.player.distanceToSqr(pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5));
        if (mc.options.particles().get() == ParticleStatus.MINIMAL) return;
        if (mc.options.particles().get() == ParticleStatus.DECREASED && level.random.nextBoolean()) return;
        var policy = PresentationPolicy.current();
        double rate = policy.particleDensity() * policy.decorativeMotion() * (distance > 12 ? Math.max(0, (24 - distance) / 12) : 1);
        if (rate <= 0) return;
        RandomSource random = level.random;
        long second = level.getGameTime() / 20;
        if (budgetSecond != second) { budgetSecond = second; emittedThisSecond = 0; stationSecond.clear(); }
        LIVE.removeIf(p -> !p.isAlive());
        if (LIVE.size() >= (policy.reducedMotion() ? LIVE_REDUCED : LIVE_NORMAL)) return;
        int globalLimit = policy.reducedMotion() ? REDUCED_GLOBAL_PER_SECOND : NORMAL_GLOBAL_PER_SECOND;
        int stationLimit = policy.reducedMotion() ? REDUCED_STATION_PER_SECOND : NORMAL_STATION_PER_SECOND;
        if (emittedThisSecond >= globalLimit || stationSecond.getOrDefault(pos.asLong(), 0) >= stationLimit) return;
        StationView view = station.view();
        StationVisual visual = view.visual();
        if (view.state() == JobState.RECOVERY) {
            if (random.nextFloat() < 0.05 * rate) emit(level, HELD, pos, 0.5, 1.15, 0.5, 0.0, 0.01, random);
            return;
        }
        Freshness old = FRESH.get(pos.asLong());
        long now = net.minecraft.Util.getMillis();
        if (old == null || !old.incarnation().equals(visual.incarnation()) || old.revision() != visual.revision()) {
            old = new Freshness(visual.incarnation(), visual.revision(), now);
            FRESH.put(pos.asLong(), old);
        }
        if (!visual.active() || now - old.received() > 1000) return;
        if (station instanceof BrewersKettleBlockEntity) {
            int step = visual.kettle().draft();
            Integer prevStep = LAST_BURNER.put(pos.asLong(), step);
            if (prevStep != null && step > prevStep) {
                for (int i = 0; i < 2; i++) {
                    emitTinted(level, ModParticles.EMBER.get(), pos, world(station, StationAnchors.KETTLE_VENT), 0.12, 0.025, random, BrewingPalette.WHITE);
                }
            }
            if (visual.trouble() > 0.6F && random.nextFloat() < 0.25 * rate) {
                emitTinted(level, ModParticles.DROPLET.get(), pos, world(station, StationAnchors.KETTLE_RIM), 0.25, 0.025, random, BrewingPalette.withAlpha(visual.accent(), 255));
            } else {
                // Steam rate tied to temperature: none when cold, gentle wisp when warm, plume at boil.
                float heat = visual.heat();
                if (heat > 0.18F && random.nextFloat() < (0.04F + 0.28F * heat) * rate * steam(pos)) {
                    emitTinted(level, ModParticles.STEAM.get(), pos, world(station, StationAnchors.KETTLE_RIM), 0.22, 0.018, random, BrewingPalette.WHITE);
                }
                if (random.nextFloat() < (0.08 + 0.22 * heat) * rate) {
                    ParticleOptions particle = switch (visual.particle()) {
                        case "glint", "shimmer" -> ModParticles.GLINT.get();
                        case "mote" -> ModParticles.DUST.get();
                        default -> ModParticles.BUBBLE.get();
                    };
                    int tint = "mote".equals(visual.particle()) ? visual.accent() : BrewingPalette.WHITE;
                    emitTinted(level, particle, pos, world(station, StationAnchors.KETTLE_RIM), "foam".equals(visual.particle()) ? .35 : .25, .016, random, tint);
                }
            }
            if (view.state() == null && visual.activity() == StationVisual.Activity.OUTPUT_READY && random.nextFloat() < 0.06 * rate) {
                emitTinted(level, ModParticles.GLINT.get(), pos, world(station, StationAnchors.KETTLE_RIM), 0.28, 0.01, random, BrewingPalette.WHITE);
            }
        } else if (station instanceof AlembicBlockEntity) {
            int heatStep = visual.alembic().heatSetting();
            Integer prevStep = LAST_BURNER.put(pos.asLong(), heatStep);
            if (prevStep != null && heatStep > prevStep) {
                for (int i = 0; i < 2; i++) {
                    emitTinted(level, ModParticles.EMBER.get(), pos, world(station, new Vec3(5.0 / 16D, 2.8 / 16D, 4.4 / 16D)), 0.08, 0.02, random, BrewingPalette.WHITE);
                }
            }
            if (view.operation() == Operation.PURIFY) {
                var aTag = station.workshopView().getCompound("alembic");
                boolean clamped = aTag.getBoolean("clamped");
                if (!clamped && visual.heat() > 0.2F && random.nextFloat() < (0.06 + 0.20 * visual.heat()) * rate * steam(pos)) {
                    emitTinted(level, ModParticles.STEAM.get(), pos, world(station, StationAnchors.ALEMBIC_VAPOR), 0.09, 0.022, random, BrewingPalette.WHITE);
                }
                if (visual.alembic().condensedRate() > 0 && random.nextFloat() < 0.18 * rate * Math.min(1, visual.alembic().condensedRate() * 400)) {
                    Vec3 out = world(station, visual.alembic().collecting() ? StationAnchors.ALEMBIC_OUTPUT : StationAnchors.ALEMBIC_WASTE);
                    emitTinted(level, ModParticles.DROPLET.get(), pos, out, 0.03, 0.0, random, BrewingPalette.withAlpha(visual.accent(), 255));
                    int cond = aTag.getByte("condensate");
                    if (cond == com.otectus.immersivebrewing.workshop.AlembicProcess.Condensate.CLEAR.ordinal() && random.nextFloat() < 0.45F) {
                        emitTinted(level, ModParticles.GLINT.get(), pos, out, 0.04, 0.008, random, BrewingPalette.WHITE);
                    }
                }
            } else if (view.operation() == Operation.RECLAIM) {
                float progress = visual.progress();
                if (random.nextFloat() < (0.03 + 0.06 * progress) * rate) {
                    boolean settledSalt = random.nextFloat() < 0.25 + progress * 0.55;
                    ParticleOptions particle = settledSalt
                            ? new ItemParticleOption(ParticleTypes.ITEM, new ItemStack(ModItems.SPENT_ALCHEMICAL_SALT.get()))
                            : ModParticles.DUST.get();
                    emitTinted(level, particle, pos, world(station, settledSalt ? StationAnchors.ALEMBIC_WASTE : ALEMBIC_SIEVE),
                            settledSalt ? 0.05 : 0.07, settledSalt ? 0.005 : 0.012, random, BrewingPalette.PAPER_3);
                }
            }
        } else if (station instanceof ApothecaryMortarBlockEntity) {
            var reagent = view.material();
            if (!reagent.isEmpty() && visual.mortar().pressing() && visual.mortar().workRate() > 0 && random.nextFloat() < .2 * rate * Math.min(1, visual.mortar().workRate() * 200)) {
                double x = (WorkshopParts.MORTAR_CX + visual.mortar().x() * WorkshopParts.MORTAR_R) / 16D;
                double z = (WorkshopParts.MORTAR_CZ + visual.mortar().z() * WorkshopParts.MORTAR_R) / 16D;
                Vec3 contact = new Vec3(x, (WorkshopParts.MORTAR_FLOOR + 0.65) / 16D, z);
                emit(level, new ItemParticleOption(ParticleTypes.ITEM, reagent), pos, world(station, contact), 0.07, 0.025, random);
            }
        }
    }

    /** A batch's presentation profile scales its vapour (steam 0..1, 0.5 by default keeps the usual amount). */
    private static double steam(BlockPos pos) {
        var profile = com.otectus.immersivebrewing.client.presentation.PresentationProfiles.forStation(pos);
        return profile == null ? 1 : 0.5 + profile.steam();
    }

    private static void emit(Level level, ParticleOptions type, BlockPos pos, double x, double y, double z, double spread, double rise,
                             RandomSource random) {
        if (!claim(pos.asLong())) return;
        spawn(type, pos.getX() + x + (random.nextDouble() - 0.5) * spread, pos.getY() + y, pos.getZ() + z + (random.nextDouble() - 0.5) * spread, rise);
    }

    private static Vec3 world(StationBlockEntity station, Vec3 anchor) {
        return StationAnchors.world(station.getBlockPos(), station.getBlockState().getValue(StationBlock.FACING), anchor);
    }

    private static void emitTinted(Level level, ParticleOptions type, BlockPos station, Vec3 point, double spread, double rise,
                                   RandomSource random, int tintRgb) {
        if (!claim(station.asLong())) return;
        spawn(station.asLong(), type, point.x + (random.nextDouble() - .5) * spread, point.y, point.z + (random.nextDouble() - .5) * spread, rise, tintRgb);
    }

    private static void emit(Level level, ParticleOptions type, BlockPos station, Vec3 point, double spread, double rise, RandomSource random) {
        if (!claim(station.asLong())) return;
        spawn(station.asLong(), type, point.x + (random.nextDouble() - .5) * spread, point.y, point.z + (random.nextDouble() - .5) * spread, rise, BrewingPalette.WHITE);
    }

    private static boolean claim(long station) {
        var policy = PresentationPolicy.current();
        if (policy.particleDensity() <= 0 || policy.decorativeMotion() <= 0) return false;
        int limit = policy.reducedMotion() ? REDUCED_STATION_PER_SECOND : NORMAL_STATION_PER_SECOND;
        ArrayDeque<Particle> perStation = STATION_LIVE.computeIfAbsent(station, k -> new ArrayDeque<>());
        perStation.removeIf(p -> !p.isAlive());
        int liveCap = policy.reducedMotion() ? 4 : (policy.particleDensity() > 1.0 ? 24 : 12);
        if (perStation.size() >= liveCap) return false;
        if (emittedThisSecond >= (policy.reducedMotion() ? REDUCED_GLOBAL_PER_SECOND : NORMAL_GLOBAL_PER_SECOND)
                || stationSecond.getOrDefault(station, 0) >= limit) return false;
        emittedThisSecond++; stationSecond.merge(station, 1, Integer::sum); return true;
    }

    /** Settings and distance were checked above; retain actual live instances to enforce the global and per-station caps. */
    private static void spawn(ParticleOptions type, double x, double y, double z, double rise) {
        spawn(0L, type, x, y, z, rise, BrewingPalette.WHITE);
    }

    private static void spawn(long stationKey, ParticleOptions type, double x, double y, double z, double rise, int tintRgb) {
        Particle particle = Minecraft.getInstance().particleEngine.createParticle(type, x, y, z, 0, rise, 0);
        if (particle != null) {
            if ((tintRgb & 0xFFFFFF) != 0xFFFFFF) {
                particle.setColor((tintRgb >> 16 & 255) / 255F, (tintRgb >> 8 & 255) / 255F, (tintRgb & 255) / 255F);
            }
            LIVE.addLast(particle);
            if (stationKey != 0L) STATION_LIVE.computeIfAbsent(stationKey, k -> new ArrayDeque<>()).addLast(particle);
        }
    }

    public static int liveCount() { LIVE.removeIf(p -> !p.isAlive()); return LIVE.size(); }
    public static int emittedThisSecond() { return emittedThisSecond; }
    public static void remove(long pos) { FRESH.remove(pos); LAST_BURNER.remove(pos); STATION_LIVE.remove(pos); stationSecond.remove(pos); }
    public static void clear() { LIVE.forEach(Particle::remove); LIVE.clear(); STATION_LIVE.clear(); FRESH.clear(); LAST_BURNER.clear(); stationSecond.clear(); emittedThisSecond = 0; budgetSecond = Long.MIN_VALUE; }

    private StationParticles() {}
}
