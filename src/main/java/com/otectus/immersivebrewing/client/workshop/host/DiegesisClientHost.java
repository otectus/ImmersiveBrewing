package com.otectus.immersivebrewing.client.workshop.host;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.client.workshop.ClientWorkshop;
import com.otectus.immersivebrewing.client.workshop.WorkshopCamera;
import com.otectus.immersivebrewing.client.workshop.WorkshopScreen;
import com.otectus.immersivebrewing.integration.diegesis.BrewingStations;
import com.otectus.immersivebrewing.workshop.StationSceneOptions;
import com.otectus.immersivebrewing.workshop.WorkshopKind;
import com.pockyl.diegesis.api.Diegesis;
import com.pockyl.diegesis.api.client.DiegesisClient;
import com.pockyl.diegesis.api.client.StationView;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.ForgeHooks;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * The Diegesis host of the CLOSE_UP working view (ADR-6), client half. Only public {@code com.pockyl.diegesis.api} types.
 *
 * <h2>Lifecycle</h2>
 * <ol>
 * <li>An ordinary block use reaches the server; Brewing validates it and opens the working view, which sends the focus
 * message and issues a one-shot session ticket.</li>
 * <li>{@code ClientWorkshop.onFocus} asks {@link #start}: the station is framed by Brewing's own obstruction-aware fit, that
 * shot becomes the station's scene, and the library begins its session from the block-use event it listens to last, for that
 * one station only ({@link #gate}). The event alone is posted: no use is ever sent to the server for it, so whatever another
 * mod answers to the event, nothing in hand is used and no block is used twice. The library flies the camera and asks the
 * server, which consumes the ticket and confirms.</li>
 * <li>Brewing's {@code WorkshopScreen} replaces the library's own screen at once and is registered as its child screen, so
 * all input, outlines, labels, guidance and accessibility paths are the native host's, unchanged.</li>
 * <li>The drawer, the route planner, legacy screens, JEI's recipe pages opened from them and the Notebook opened from the
 * view are child screens too: the camera stays on the station. When one closes, the working screen returns at once
 * (before the next frame) and the view's epoch is refreshed with a validated FOCUS intent.</li>
 * <li>Closing the working screen ends the session (the library flies the camera back and tells the server, which ends the
 * working view); the server ending the view ends the session; the library ending the session ends the view.</li>
 * </ol>
 * A session that does not start (no clear close-up shot, another mod took the event, the library refused, nothing within three
 * seconds) leaves the view to the native camera; a library failure turns this host off for the game session and the native host
 * takes over, also in the middle of a view: the view, its leases and its batch stay as they are.
 *
 * <h2>Stations another player already uses</h2>
 * The library binds a scene when a station appears on this client (someone near begins a session there), not when the local
 * player's session begins, so at a shared station its camera would fly to whatever shot was registered then. The shot each
 * shown station is bound to is remembered; a session there moves the library's camera onto the fitted shot when both look the
 * same way, and is left to the native host when they do not.
 *
 * <h2>Single owners</h2>
 * One camera per frame (the native camera is never started for a cinematic view), one screen taking input, one carried
 * stack owner (Brewing's acknowledgements), no library slots. The library hides the HUD when a session begins; while this
 * host presents a view the survival HUD (health, food, armour, air, hotbar) is put back each frame, as the native view keeps
 * it, unless the player had hidden it before.
 */
public final class DiegesisClientHost {
    private static final long GATE_MS = 1000;
    private static final int START_TICKS = 60;
    /** How long the library may take to let go of a view this host gave up (its flight back takes well under a second). */
    private static final long LET_GO_MS = 2000;

    private static boolean failed;
    /** A view this host gave up with the library still at it, and until when the native camera waits for the library to leave. */
    @Nullable
    private static BlockPos abandoned;
    private static long abandonedUntil;
    @Nullable
    private static BlockPos expected;
    private static long expectedUntil;
    /** A session asked for and not yet confirmed. */
    @Nullable
    private static BlockPos pending;
    private static int pendingTicks;
    /** A station switch waiting for the previous session to finish leaving. */
    @Nullable
    private static BlockPos queued;
    @Nullable
    private static WorkshopKind queuedKind;
    private static int queuedTicks;
    /** The confirmed session. */
    @Nullable
    private static StationView view;
    private static boolean restoreHud;
    private static boolean inspecting;
    /** A Patchouli book was opened from the working view (it may stand over the session). */
    private static boolean reading;
    /** The shot each shown station's scene is bound to (stations appear and go with the library; the views are its own objects). */
    private static final Map<StationView, StationSceneOptions.Bound> BOUND = new WeakHashMap<>();
    /** Why the native host took the last view this host was asked to present, and where (diagnostics; smoke tests read it). */
    @Nullable
    private static BlockPos fallbackPos;
    @Nullable
    private static String fallbackReason;

    public static void init(IEventBus modBus) {
        BrewingStations.setClientGate(DiegesisClientHost::gate);
        modBus.addListener(DiegesisClientHost::onClientSetup);
        modBus.addListener(DiegesisClientHost::onReloadListeners);
        MinecraftForge.EVENT_BUS.addListener(DiegesisClientHost::onClientTick);
        MinecraftForge.EVENT_BUS.addListener(DiegesisClientHost::onRenderTick);
        MinecraftForge.EVENT_BUS.addListener(DiegesisClientHost::onLoggingOut);
    }

    private static void onClientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            try {
                for (var entry : BrewingStations.types().entrySet()) {
                    WorkshopKind kind = entry.getKey();
                    DiegesisClient.registerBehavior(entry.getValue().id(), v -> new BrewingStationBehavior(v, kind));
                }
                DiegesisClient.registerChildScreen(DiegesisClientHost::child);
                // Beside the behaviours of every other mod's stations: Brewing's notices stay readable there.
                DiegesisClient.addBehavior(NoticeCaptions::new);
            } catch (RuntimeException | LinkageError e) {
                fail(e);
            }
        });
    }

    private static void onReloadListeners(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener(StationScenes.INSTANCE);
    }

    /** Whether the cinematic host can be used at all this game session. */
    static boolean available() {
        return !failed && BrewingStations.types().size() == WorkshopKind.values().length;
    }

    // ---- starting ----

    /** The library's open condition on this client: only the station this host is starting a session for, briefly. */
    static boolean gate(Player player, BlockPos pos) {
        return expected != null && expected.equals(pos) && Util.getMillis() < expectedUntil;
    }

    /** See {@link WorkshopHosts#present}. */
    static boolean start(BlockPos pos, WorkshopKind kind) {
        if (!available()) {
            fellBack(pos, failed ? "the Diegesis host failed earlier in this game session" : "the stations are not registered with Diegesis");
            return false;
        }
        try {
            if (DiegesisClient.isFocused()) {
                StationView current = DiegesisClient.focusedStation().orElse(null);
                if (current != null && current.pos().equals(pos)) {
                    // Back from the drawer: the session is still here. Otherwise this view was left a moment ago and the camera is
                    // still on its way back: the library turns it round into a session of the new view.
                    return pos.equals(pending) || view != null && view.pos().equals(pos) || begin(pos, kind);
                }
                // Going over from another station: that session ends once its screen is replaced, then this one begins.
                queued = pos.immutable();
                queuedKind = kind;
                queuedTicks = 0;
                return true;
            }
            return begin(pos, kind);
        } catch (RuntimeException | LinkageError e) {
            fail(e);
            return false;
        }
    }

    private static boolean begin(BlockPos pos, WorkshopKind kind) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.player.isSpectator()) {
            fellBack(pos, "no player able to start a session");
            return false;
        }
        if (Diegesis.stationFor(mc.level.getBlockState(pos)).filter(t -> BrewingStations.kindOf(t.id()) == kind).isEmpty()) {
            fellBack(pos, "the block is not this Brewing station's Diegesis station");
            return false;
        }
        if (mc.player.getEyePosition().distanceToSqr(Vec3.atCenterOf(pos)) > BrewingStations.REACH * BrewingStations.REACH) {
            fellBack(pos, "beyond the library's reach");
            return false;
        }
        Direction facing = WorkshopCamera.facingAt(mc.level, pos);
        WorkshopCamera.Framing framing = WorkshopCamera.framing(mc, pos, kind, facing, WorkshopCamera.Flight.LIBRARY);
        // No clear close-up here: the native camera works from the eyes and says why.
        if (framing == null) {
            fellBack(pos, "no clear close-up shot");
            return false;
        }
        double aspect = mc.getWindow().getHeight() <= 0 ? 16.0 / 9.0 : (double) mc.getWindow().getWidth() / mc.getWindow().getHeight();
        StationSceneOptions.Options options = StationScenes.options(pos, facing, framing, aspect);
        if (!StationScenes.INSTANCE.register(kind, options)) {
            fellBack(pos, "the station scene could not be built");
            return false;
        }
        StationView shown = DiegesisClient.station(pos).orElse(null);
        if (shown != null && !adopt(shown, kind, options, framing)) {
            fellBack(pos, "the station is already shown here with another shot");
            return false;
        }
        boolean hudShown = !mc.options.hideGui;
        abandoned = null;
        expected = pos.immutable();
        expectedUntil = Util.getMillis() + GATE_MS;
        try {
            // Since 1.0.0-beta.14 the library opens a station from the last listener of Forge's client block-use event (a
            // registered station, the main hand, the gate above, no other session). Only the event is posted: the game's own
            // use (MultiPlayerGameMode.useItemOn) sends the use to the server whatever the event's result, so a mod taking the
            // event first would turn this into a second, real right-click on the station with whatever is in hand by then.
            ForgeHooks.onRightClickBlock(mc.player, InteractionHand.MAIN_HAND, pos, new BlockHitResult(Vec3.atCenterOf(pos), facing, pos, false));
        } finally {
            expected = null;
        }
        boolean started = DiegesisClient.isFocused() && DiegesisClient.focusedStation().map(v -> v.pos().equals(pos)).orElse(false);
        if (started) {
            pending = pos.immutable();
            pendingTicks = 0;
            inspecting = false;
            restoreHud = hudShown;
        } else {
            fellBack(pos, "the library did not take the use");
        }
        return started;
    }

    /**
     * Fits a session at a station this client already shows (another player works there) to the wanted shot: its scene is bound,
     * so the library's camera is moved onto it. False when the bound shot looks another way or not as wide, or when the way there
     * needs a cut (the bound scene's flight can not be shortened): the native host frames such a view exactly.
     */
    private static boolean adopt(StationView shown, WorkshopKind kind, StationSceneOptions.Options options, WorkshopCamera.Framing framing) {
        // A resource pack's complete scene frames the station itself, for everyone.
        if (StationScenes.INSTANCE.framesItself(kind)) return true;
        StationSceneOptions.Bound bound = BOUND.get(shown);
        if (bound == null || options.working() == null || framing.cut()) return false;
        double[] move = StationSceneOptions.shift(bound, options.working(), options.keepWidth());
        if (move == null) return false;
        shown.moveCamera((float) move[0], (float) move[1], (float) move[2]);
        return true;
    }

    // ---- behaviour callbacks ----

    /** The library bound a scene to a station it shows (the station appeared, or a resource reload rebuilt its scene). */
    static void sceneReady(StationView v, WorkshopKind kind) {
        StationSceneOptions.Bound bound = StationScenes.INSTANCE.registered(kind);
        if (bound == null) BOUND.remove(v);
        else BOUND.put(v, bound);
    }

    static void opened(StationView v, WorkshopKind kind) {
        if (pending != null && pending.equals(v.pos())) pending = null;
        if (v.pos().equals(fallbackPos)) {
            fallbackPos = null;
            fallbackReason = null;
        }
        view = v;
        inspecting = false;
        Minecraft mc = Minecraft.getInstance();
        // The working screen is the session's screen (registered as its child).
        BlockPos focus = ClientWorkshop.focus();
        if (focus != null && focus.equals(v.pos()) && !(mc.screen instanceof WorkshopScreen)) ClientWorkshop.reopenScreen();
    }

    static void closed(StationView v, WorkshopKind kind) {
        if (view == v) view = null;
        inspecting = false;
        reading = false;
        if (v.pos().equals(abandoned)) {
            // This host gave the view up: the library lets go of it, the view itself stays (the server was told first).
            ClientWorkshop.presentNatively(v.pos());
            return;
        }
        // Stations that appear from now on (other players' sessions) start from the authored shot again, not from this fit.
        StationScenes.INSTANCE.register(kind, StationScenes.defaults());
        // The library ended a session Brewing still shows (its own checks): the working view ends as well.
        ClientWorkshop.libraryClosed(v.pos());
    }

    // ---- per tick and frame ----

    private static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || failed) return;
        try {
            tickPending();
        } catch (RuntimeException | LinkageError e) {
            fail(e);
        }
    }

    private static void tickPending() {
        if (pending != null) {
            boolean alive = DiegesisClient.isFocused() && DiegesisClient.focusedStation().map(v -> v.pos().equals(pending)).orElse(false);
            if (!alive || ++pendingTicks > START_TICKS) {
                BlockPos at = pending;
                if (!alive) {
                    pending = null;
                    // The server's refusal (or the library ending its own session) arrives as the end of the focus. A refusal for
                    // protection has already ended the working view on the server (BrewingStations.admits), so nothing is
                    // presented natively for it; any other refusal leaves a view Brewing itself validated.
                    fellBack(at, "the session ended before the server confirmed it");
                    ClientWorkshop.presentNatively(at);
                } else if (pendingTicks > START_TICKS + 40) {
                    // Never confirmed: the native camera takes the view once the library has let go.
                    pending = null;
                    fellBack(at, "the server did not confirm the session in time");
                    giveUp(at);
                }
            }
        }
        if (queued != null) {
            BlockPos at = queued;
            WorkshopKind kind = queuedKind;
            if (!DiegesisClient.isFocused()) {
                queued = null;
                if (at.equals(ClientWorkshop.focus())) {
                    // The library's own screen stands in front once it begins: the working screen takes its place at once.
                    if (kind != null && begin(at, kind)) ClientWorkshop.reopenScreen();
                    else ClientWorkshop.presentNatively(at);
                }
            } else if (++queuedTicks > START_TICKS) {
                queued = null;
                fellBack(at, "the previous session did not end in time");
                ClientWorkshop.presentNatively(at);
            }
        }
    }

    /**
     * Before each frame, and so before the library looks for its screen in it: a child screen that closed has given way to the
     * working screen again, and the survival HUD stays while this host presents a view (the library hides it when it begins).
     */
    private static void onRenderTick(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.START || failed) return;
        try {
            resume();
        } catch (RuntimeException | LinkageError e) {
            fail(e);
            return;
        }
        if (!restoreHud) return;
        Minecraft mc = Minecraft.getInstance();
        boolean ours = view != null || pending != null;
        if (!ours || !DiegesisClient.isFocused()) {
            if (!DiegesisClient.isFocused()) restoreHud = false;
            return;
        }
        mc.options.hideGui = false;
    }

    // ---- child screens ----

    /** The screens that stand over a Brewing session without ending it. */
    static boolean child(Screen screen) {
        if (failed || screen == null) return false;
        StationView current = DiegesisClient.focusedStation().orElse(null);
        if (current == null || BrewingStations.kindOf(current.type().id()) == null || current.pos().equals(abandoned)) return false;
        if (screen instanceof WorkshopScreen ws) return ws.pos().equals(current.pos());
        if (!ClientWorkshop.returning()) return false;
        String name = screen.getClass().getName();
        return name.startsWith("com.otectus.immersivebrewing.client.screen.") || name.equals("mezz.jei.gui.recipes.RecipesGui")
                || reading && name.startsWith("vazkii.patchouli.client.book.gui.");
    }

    /**
     * A child screen closed back to nothing, from a key, a packet or another mod's tick (a controller's button): the working
     * screen takes its place, so the session stays. True when it did. Asked before each frame and in the client tick, whichever
     * comes first.
     */
    static boolean resume() {
        if (failed || view == null || Minecraft.getInstance().screen != null || !ClientWorkshop.returning() || !DiegesisClient.isFocused()) return false;
        reading = false;
        ClientWorkshop.resumeFromChild();
        return true;
    }

    /** Marks that the Notebook is being opened over this host's session (deliberate reading while the view stays). */
    public static void readingOver() {
        reading = view != null;
    }

    // ---- what the working screen asks ----

    /** Whether this host presents the view at {@code pos} (a session begun or confirmed there). */
    static boolean presenting(BlockPos pos) {
        if (failed) return false;
        if (pos.equals(pending) || pos.equals(queued)) return true;
        return view != null && view.pos().equals(pos) && DiegesisClient.isFocused();
    }

    /** Whether the library confirmed this host's session at {@code pos} (the server admitted it). */
    static boolean confirmed(BlockPos pos) {
        return view != null && view.pos().equals(pos) && pending == null;
    }

    static void toggleInspect() {
        if (view == null) return;
        if (inspecting) view.glanceBack();
        else if (!view.glance(StationSceneOptions.INSPECT)) return;
        inspecting = !inspecting;
    }

    static boolean inspecting() {
        return view != null && view.currentGlance().map(StationSceneOptions.INSPECT::equals).orElse(inspecting);
    }

    static boolean arriving() {
        return DiegesisClient.arrival() < 1F || DiegesisClient.goingOver() < 1F;
    }

    /** Ends this host's session from the client (the working screen is gone); the library tells the server. */
    private static void leaveSession() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen != null && DiegesisClient.isStationScreen(mc.screen)) mc.screen.onClose();
    }

    /**
     * Gives the view at {@code pos} up to the native host while the library is still at it. The server is told before the library's
     * session ends (its next frame, now that no Brewing screen counts as its child), so it keeps the view when that happens.
     */
    private static void giveUp(BlockPos pos) {
        view = null;
        abandoned = pos;
        abandonedUntil = Util.getMillis() + LET_GO_MS;
        WorkshopHosts.handOver();
        // A session the library never confirmed has no close to hear of.
        ClientWorkshop.presentNatively(pos);
    }

    /** Whether this host gave up the view at {@code pos} (the native host presents it until it closes). */
    static boolean gaveUp(@Nullable BlockPos pos) {
        return pos != null && pos.equals(abandoned);
    }

    /**
     * Whether any library session is active or still leaving. One this host gave up counts while its camera can still be flying
     * back; a library too broken to let go of it does not keep the native camera waiting.
     */
    static boolean busy() {
        try {
            if (!DiegesisClient.isFocused()) return false;
            if (abandoned == null || Util.getMillis() < abandonedUntil) return true;
            return DiegesisClient.focusedStation().map(v -> !v.pos().equals(abandoned)).orElse(false);
        } catch (RuntimeException | LinkageError e) {
            fail(e);
            return false;
        }
    }

    /** Ends this host's session (no Brewing screen stands over it any more). */
    static void end() {
        if (failed) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen == null || mc.screen instanceof WorkshopScreen) {
            if (mc.screen != null) mc.setScreen(null);
        } else {
            leaveSession();
        }
    }

    private static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        reset();
    }

    static void reset() {
        abandoned = null;
        expected = null;
        pending = null;
        queued = null;
        view = null;
        restoreHud = false;
        inspecting = false;
        reading = false;
    }

    /** The native host takes a view this host was asked to present: one line in the log, and the reason kept for diagnostics. */
    private static void fellBack(BlockPos pos, String reason) {
        fallbackPos = pos.immutable();
        fallbackReason = reason;
        ImmersiveBrewing.LOGGER.info("Immersive Brewing: the Diegesis host did not present the working view at {} ({}); the native host presents it",
                pos.toShortString(), reason);
    }

    /** Why the native host took the last view this host was asked to present at {@code pos}; null after a confirmed session there. */
    @Nullable
    static String fallback(BlockPos pos) {
        return pos.equals(fallbackPos) ? fallbackReason : null;
    }

    /**
     * Whether the library owns the view at {@code pos} now: its focused station is that Brewing station, the server confirmed the
     * session, and no fallback was taken. Stricter than {@link #presenting}, which is also true while a session is only asked for.
     */
    static boolean owns(BlockPos pos) {
        if (failed || !confirmed(pos) || fallback(pos) != null) return false;
        try {
            return DiegesisClient.isFocused() && DiegesisClient.focusedStation()
                    .map(v -> v.pos().equals(pos) && BrewingStations.kindOf(v.type().id()) != null).orElse(false);
        } catch (RuntimeException | LinkageError e) {
            fail(e);
            return false;
        }
    }

    private static void fail(Throwable e) {
        if (failed) return;
        failed = true;
        BlockPos at = view != null ? view.pos() : pending != null ? pending : queued;
        reset();
        if (at != null) fellBack(at, "library failure: " + e);
        ImmersiveBrewing.LOGGER.error("Immersive Brewing: the Diegesis host failed and is off for this session; the native host presents "
                + "working views (nothing about any work changes)", e);
        var player = Minecraft.getInstance().player;
        if (player != null) player.displayClientMessage(Component.translatable("workshop.immersive_brewing.host.failed"), false);
        if (at != null) giveUp(at);
        else WorkshopHosts.handOver();
    }

    private DiegesisClientHost() {}
}
