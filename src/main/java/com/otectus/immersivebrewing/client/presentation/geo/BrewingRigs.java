package com.otectus.immersivebrewing.client.presentation.geo;

import com.mojang.blaze3d.vertex.PoseStack;
import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.client.presentation.PresentationClock;
import com.otectus.immersivebrewing.client.presentation.PresentationPolicy;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.entity.BlockEntity;
import software.bernie.geckolib.cache.object.BakedGeoModel;

import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * The stations' GeckoLib rigs (ADR-7), posed from what the renderers already know (synced snapshots, accepted effects, the
 * transfer schedule) and drawn in the renderers' own frames. Three kinds of motion, each from authoritative state:
 * <ul>
 * <li><b>Persistent pose</b>, read from the latest snapshot on every draw (first sight and late joiners included): the burner
 * step, the clamp, the fitting, the diverter, the coolant valve, the lid, a sealed bowl's cover.</li>
 * <li><b>Continuous motion</b>, from bounded state: the spout carriage riding to the bottle being filled and its valve opening
 * with the accepted flow, the scraper blade bending while in contact, condensate forming while the still runs.</li>
 * <li><b>Transients</b>, timed from the moment a synced value changed (or an accepted effect arrived): the burner's detent, the
 * lid lifting on a seal, the recipe leaf turning, the pestle's press, the cup settling, a rack tag swinging. A station seen
 * for the first time never replays an old change.</li>
 * </ul>
 * Every time is {@link PresentationClock} time (the game time, or a demonstration's own scene time), so pause, seek and replay
 * reconstruct the same pose and repeated draws in one frame do not advance anything. Reduced motion keeps every state-driven
 * pose and drops the transients (cuts instead of eases). Rigs never change work: no clip, bone or draw writes anything but
 * the bones of this draw.
 *
 * <p>Each station instance has its own animatable ({@link StationRig}) and its own memory of changes, keyed weakly by the
 * block entity, so the stations of a Ponder level never share state with the world's.</p>
 */
public final class BrewingRigs {
    public static final RigRenderer KETTLE = new RigRenderer("kettle_apparatus", ImmersiveBrewing.id("textures/block/station_kettle.png"));
    public static final RigRenderer MORTAR_TOOLS = new RigRenderer("mortar_tools", ImmersiveBrewing.id("textures/block/station_mortar.png"));
    public static final RigRenderer MORTAR_STATION = new RigRenderer("mortar_station", ImmersiveBrewing.id("textures/block/station_mortar.png"));
    public static final RigRenderer ALEMBIC = new RigRenderer("alembic_apparatus", ImmersiveBrewing.id("textures/block/station_alembic.png"));
    public static final RigRenderer RACK = new RigRenderer("apothecary_rack", ImmersiveBrewing.id("textures/block/station_rack.png"));
    static final RigRenderer[] ALL = {KETTLE, MORTAR_TOOLS, MORTAR_STATION, ALEMBIC, RACK};

    private static final String[] KETTLE_BONES = {"root", "burner_knob", "fuel_door", "carriage", "nozzle_valve", "lid", "page"};
    private static final String[] TOOL_BONES = {"root", "pestle", "scraper", "blade"};
    private static final String[] MORTAR_BONES = {"root", "cup", "cover"};
    private static final String[] ALEMBIC_BONES = {"root", "clamp", "fitting", "fitting_pointer", "burner_knob", "handwheel", "diverter", "drip"};
    private static final String[] RACK_BONES = {"root", "tag_0", "tag_1", "tag_2", "tag_3", "tag_4", "tag_5", "latch"};

    /** Ticks a control takes to reach a new setting. */
    private static final double TURN_TICKS = 5, SWING_TICKS = 8, CLAMP_TICKS = 10;

    private static final Map<Object, Memory> MEMORY = new WeakHashMap<>();

    private static final class Memory {
        final StationRig rig = new StationRig();
        final Map<String, Track> tracks = new HashMap<>();
    }

    /** One synced value as last drawn: its target, where the previous ease started, and when it changed (presentation time). */
    private static final class Track {
        double value;
        double from;
        double changed = Double.NEGATIVE_INFINITY;
        double easing = 1;
    }

    private static Memory memory(Object owner) {
        return MEMORY.computeIfAbsent(owner, o -> new Memory());
    }

    /**
     * Follows a synced value: returns its track. A change restarts the ease from wherever the shown value is now; the first
     * sight of a value is not a change.
     */
    private static Track follow(Memory m, String key, double value, double now, double ticks) {
        Track t = m.tracks.get(key);
        if (t == null) {
            t = new Track();
            t.value = value;
            t.from = value;
            m.tracks.put(key, t);
            return t;
        }
        if (t.value != value) {
            t.from = shown(t, now);
            t.value = value;
            t.changed = now;
            t.easing = ticks;
        }
        return t;
    }

    /** The eased value of a track now (instant with reduced motion). */
    private static double shown(Track t, double now) {
        if (!settles() || t.easing <= 0) return t.value;
        double p = Mth.clamp((now - t.changed) / t.easing, 0, 1);
        double e = p * p * (3 - 2 * p);
        return t.from + (t.value - t.from) * e;
    }

    /** Ticks since a track's value last changed (infinite when never seen changing). */
    private static double since(Track t, double now) {
        return now - t.changed;
    }

    private static boolean settles() {
        return PresentationPolicy.current().animate();
    }

    // ------------------------------------------------------------------------------------------------ the kettle

    /**
     * The kettle's mechanisms in its renderer frame (north-facing station, blocks). False when the rig is unavailable: the
     * renderer then draws its plain knob, carriage and lid.
     *
     * @param burner      the burner step (0..steps)
     * @param carriageX   the spout carriage's x along its pipe, model pixels
     * @param spouting    an accepted fill is flowing from the nozzle now (the valve opens, and closes when it ends)
     * @param lidShown    whether the lid leans behind the vessel (not while the mouth is covered)
     * @param sealedState a value that changes when the batch is sealed or opened (the lid lifts)
     * @param page        the recipe stand's page (the leaf turns when it changes)
     */
    public static boolean kettle(BlockEntity be, PoseStack stack, MultiBufferSource buffers, int light, int burner, int steps, float carriageX,
                                 boolean spouting, boolean lidShown, int sealedState, int page) {
        return kettle(be, stack, buffers, light, burner, steps, carriageX, spouting, lidShown, sealedState, page, 0);
    }

    public static boolean kettle(BlockEntity be, PoseStack stack, MultiBufferSource buffers, int light, int burner, int steps, float carriageX,
                                 boolean spouting, boolean lidShown, int sealedState, int page, int fuelState) {
        Memory m = memory(be);
        double now = PresentationClock.now(be.getLevel());
        double angle = Math.toRadians(-(-135.0 + burner * (270.0 / Math.max(1, steps))));
        Track knob = follow(m, "burner", angle, now, TURN_TICKS);
        Track fuel = follow(m, "fuel", fuelState, now, 0);
        Track seal = follow(m, "sealed", sealedState, now, 0);
        Track leaf = follow(m, "page", page, now, 0);
        Track spout = follow(m, "spout", spouting ? 1 : 0, now, 4);
        return KETTLE.draw(stack, buffers, light, m.rig, model -> {
            RigClip.rest(model, KETTLE_BONES);
            RigClip.turnY(model, "burner_knob", shown(knob, now));
            if (settles() && since(knob, now) < 6) RigClip.apply(model, KETTLE.animations(), "burner_click", since(knob, now), 1F, false);
            if (settles() && since(fuel, now) < 12) RigClip.apply(model, KETTLE.animations(), "fuel_open", since(fuel, now), 1F, false);
            RigClip.move(model, "carriage", carriageX - 8.0, 0, 0);
            RigClip.applyProgress(model, KETTLE.animations(), "spout_open", (float) shown(spout, now), 1F);
            if (!lidShown) {
                model.getBone("lid").ifPresent(b -> {
                    b.setRotX(0F);
                    b.setRotY(0F);
                    b.setRotZ(0F);
                });
                RigClip.move(model, "lid", 0, 0, -11.0);
            }
            if (settles() && since(seal, now) < 16) RigClip.apply(model, KETTLE.animations(), "lid_lift", since(seal, now), 1F, false);
            if (settles() && since(leaf, now) < 12) RigClip.apply(model, KETTLE.animations(), "page_turn", since(leaf, now), 1F, false);
            else RigClip.hide(model, "page");
        });
    }

    // ------------------------------------------------------------------------------------------------ the mortar

    /**
     * The pestle in its own frame (stone tip at the origin, handle along +y). False when the rig is unavailable.
     *
     * @param press 0..1 phase of an acknowledged press (negative: none)
     */
    public static boolean pestle(BlockEntity be, PoseStack stack, MultiBufferSource buffers, int light, double press) {
        Memory m = memory(be);
        return MORTAR_TOOLS.draw(stack, buffers, light, m.rig, model -> {
            RigClip.rest(model, TOOL_BONES);
            RigClip.hide(model, "scraper", "blade");
            if (press >= 0 && settles()) RigClip.applyProgress(model, MORTAR_TOOLS.animations(), "pestle_press", (float) press, 1F);
        });
    }

    /**
     * The scraper in its own frame (blade edge at the origin, handle along +y). False when the rig is unavailable.
     *
     * @param contact whether the blade is down in the bowl (it bends a little)
     */
    public static boolean scraper(BlockEntity be, PoseStack stack, MultiBufferSource buffers, int light, boolean contact) {
        Memory m = memory(be);
        double now = PresentationClock.now(be.getLevel());
        Track bend = follow(m, "scraper", contact ? 1 : 0, now, 4);
        return MORTAR_TOOLS.draw(stack, buffers, light, m.rig, model -> {
            RigClip.rest(model, TOOL_BONES);
            RigClip.hide(model, "pestle");
            RigClip.applyProgress(model, MORTAR_TOOLS.animations(), "scraper_flex", (float) shown(bend, now), 1F);
        });
    }

    /**
     * The mortar's dose cup and the cover of a sealed bowl, in the renderer frame. False when the rig is unavailable.
     *
     * @param sealed    the bowl is sealed (the linen is tied over it)
     * @param gathered  a value that changes when the prepared result is scraped into the cup (it settles)
     */
    public static boolean mortarStation(BlockEntity be, PoseStack stack, MultiBufferSource buffers, int light, boolean sealed, int gathered) {
        Memory m = memory(be);
        double now = PresentationClock.now(be.getLevel());
        Track cover = follow(m, "cover", sealed ? 1 : 0, now, 0);
        Track cup = follow(m, "gathered", gathered, now, 0);
        return MORTAR_STATION.draw(stack, buffers, light, m.rig, model -> {
            RigClip.rest(model, MORTAR_BONES);
            if (!sealed) RigClip.hide(model, "cover");
            else if (settles() && since(cover, now) < 14) RigClip.apply(model, MORTAR_STATION.animations(), "cover_tie", since(cover, now), 1F, false);
            if (settles() && since(cup, now) < 12) RigClip.apply(model, MORTAR_STATION.animations(), "cup_set", since(cup, now), 1F, false);
        });
    }

    // ------------------------------------------------------------------------------------------------ the alembic

    /**
     * The alembic's mechanisms in its renderer frame. False when the rig is unavailable (the renderer draws its plain lever,
     * fitting, dial, wheel and diverter).
     *
     * @param clamped  the hood is clamped
     * @param reclaim  the fitting reads reclaim (else purify)
     * @param burner   the burner dial step (0..steps)
     * @param valve    the coolant valve setting (the handwheel turns 70 degrees a step)
     * @param receiver condensate goes to the receiver (else to the waste)
     * @param flowing  condensate is forming at the outlet now
     */
    public static boolean alembic(BlockEntity be, PoseStack stack, MultiBufferSource buffers, int light, boolean clamped, boolean reclaim, int burner,
                                  int steps, int valve, boolean receiver, boolean flowing) {
        Memory m = memory(be);
        double now = PresentationClock.now(be.getLevel());
        Track clamp = follow(m, "clamp", clamped ? 1 : 0, now, CLAMP_TICKS);
        Track fitting = follow(m, "fitting", reclaim ? 1 : 0, now, SWING_TICKS);
        Track dial = follow(m, "burner", Math.toRadians(-(-135.0 + burner * (270.0 / Math.max(1, steps)))), now, TURN_TICKS);
        Track wheel = follow(m, "valve", Math.toRadians(valve * 70.0), now, SWING_TICKS);
        Track route = follow(m, "route", receiver ? 0 : 1, now, SWING_TICKS);
        return ALEMBIC.draw(stack, buffers, light, m.rig, model -> {
            RigClip.rest(model, ALEMBIC_BONES);
            RigClip.applyProgress(model, ALEMBIC.animations(), "clamp_close", (float) shown(clamp, now), 1F);
            RigClip.applyProgress(model, ALEMBIC.animations(), "fitting_swap", (float) shown(fitting, now), 1F);
            RigClip.turnY(model, "burner_knob", shown(dial, now));
            model.getBone("handwheel").ifPresent(b -> b.setRotX(b.getRotX() + (float) shown(wheel, now)));
            RigClip.applyProgress(model, ALEMBIC.animations(), "diverter_swing", (float) shown(route, now), 1F);
            if (settles() && since(route, now) < 10) RigClip.apply(model, ALEMBIC.animations(), "receiver_seat", since(route, now), 1F, false);
            if (flowing && settles()) RigClip.apply(model, ALEMBIC.animations(), "drip_pulse", now, 1F, true);
            else if (!flowing) RigClip.hide(model, "drip");
        });
    }

    // ------------------------------------------------------------------------------------------------ the rack

    /**
     * The rack's label hooks and the carrier cradle's catch, in its renderer frame. False when the rig is unavailable.
     *
     * @param acceptedAt per position, a value that changes when a bottle is placed or taken there (its tag swings)
     * @param exchange   a value that changes when a carrier packs or unpacks (the catch closes over the cradle)
     */
    public static boolean rack(BlockEntity be, PoseStack stack, MultiBufferSource buffers, int light, long[] acceptedAt, long exchange) {
        Memory m = memory(be);
        double now = PresentationClock.now(be.getLevel());
        Track[] tags = new Track[6];
        for (int i = 0; i < 6; i++) tags[i] = follow(m, "tag" + i, i < acceptedAt.length ? acceptedAt[i] : 0, now, 0);
        Track latch = follow(m, "exchange", exchange, now, 0);
        return RACK.draw(stack, buffers, light, m.rig, model -> {
            RigClip.rest(model, RACK_BONES);
            for (int i = 0; i < 6; i++) {
                if (settles() && since(tags[i], now) < 20) RigClip.apply(model, RACK.animations(), "tag_swing_" + i, since(tags[i], now), 1F, false);
            }
            double l = since(latch, now);
            RigClip.applyProgress(model, RACK.animations(), "latch_close", settles() && l < 20 ? (float) (l / 20.0) : 1F, 1F);
        });
    }

    // ------------------------------------------------------------------------------------------------ lifecycle

    /** A resource reload: failed rigs try again and missing clips are reported again; memories stay (no replay). */
    public static void reload() {
        for (RigRenderer rig : ALL) rig.reset();
        RigClip.reloaded();
    }

    /** Leaving a world: forget every station's memory. */
    public static void forget() {
        MEMORY.clear();
    }

    /** Forgets every demonstration station's memory (a Ponder scene was restored for a replay or closed). */
    public static void forgetPreviews() {
        MEMORY.keySet().removeIf(owner -> owner instanceof net.minecraft.world.level.block.entity.BlockEntity be
                && PresentationClock.isPreview(be.getLevel()));
    }

    /** Forgets one station (it was removed). */
    public static void forget(Object owner) {
        MEMORY.remove(owner);
    }

    /** Whether every rig drew without failing so far (diagnostics, the client pack check). */
    public static boolean working() {
        for (RigRenderer rig : ALL) if (!rig.working()) return false;
        return true;
    }

    /** Test seam: applies a model pose function without drawing (bone poses are checked against the clips). */
    static void pose(BakedGeoModel model, String... bones) {
        RigClip.rest(model, bones);
    }

    private BrewingRigs() {}
}
