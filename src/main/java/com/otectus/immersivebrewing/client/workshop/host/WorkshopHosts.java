package com.otectus.immersivebrewing.client.workshop.host;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.client.workshop.ClientWorkshop;
import com.otectus.immersivebrewing.client.workshop.WorkshopCamera;
import com.otectus.immersivebrewing.config.ClientConfig;
import com.otectus.immersivebrewing.integration.diegesis.DiegesisPresence;
import com.otectus.immersivebrewing.integration.diegesis.HostPreference;
import com.otectus.immersivebrewing.network.ModNetwork;
import com.otectus.immersivebrewing.network.packet.WorkshopHostC2S;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.Connection;
import net.minecraftforge.network.NetworkHooks;
import org.jetbrains.annotations.Nullable;

/**
 * The client side of the presentation host boundary (ADR-6). Two hosts present the same working view over the same domain:
 * <ul>
 * <li><b>Diegesis</b> ({@link DiegesisClientHost}) for CLOSE_UP: the library's station session, scene, camera flight and
 * framing, with Brewing's {@code WorkshopScreen} on top as a registered child screen.</li>
 * <li><b>Native</b> ({@link WorkshopCamera} and the same {@code WorkshopScreen}) for INSTANT (a cut), EYE (no movement at
 * all, which the library can not promise), the {@code cinematicHost = NATIVE} option, a view with no clear close-up shot,
 * and any library failure.</li>
 * </ul>
 * Both hosts share every command (one {@code WorkshopIntentC2S} path), snapshot, tool geometry, picking
 * ({@code WorkshopProjector} reads the camera the world was drawn with, whoever placed it), accessibility path and rule.
 * Exactly one camera provider is active per frame: the native camera only runs when this class did not start a Diegesis
 * session for the view, and the native camera hook checks {@link WorkshopCamera#active()}.
 *
 * <p>Diegesis is optional on both sides. This class names no library type, and it reaches {@link DiegesisClientHost} only when
 * the library is installed here ({@link DiegesisPresence}); the Diegesis host is wanted only when the server has it too. Without
 * it on either side the native host presents every view, for every camera style, with the same work and results.</p>
 */
public final class WorkshopHosts {
    @Nullable
    private static HostPreference.Host sent;
    private static int recheck;
    /** Whether this connection's log already says that its server can not host library sessions. */
    private static boolean notedServerWithoutLibrary;

    /** Whether the Diegesis host exists in this game: the library is installed here (its classes load only after this). */
    private static boolean library() {
        return DiegesisPresence.loaded();
    }

    /**
     * Whether the server this client plays on runs Diegesis too, so that it can admit a library session: the integrated server
     * runs this game's own mods; a remote one names its mods in Forge's handshake. A server without it hosts no sessions (the
     * library would not even begin one), so the native host presents its views from the start.
     */
    private static boolean serverHasLibrary() {
        var listener = Minecraft.getInstance().getConnection();
        if (listener == null) return false;
        Connection connection = listener.getConnection();
        if (connection.isMemoryConnection()) return library();
        var data = NetworkHooks.getConnectionData(connection);
        return data != null && data.getModList().contains(DiegesisPresence.MOD_ID);
    }

    /** The host this client wants for its next working view. */
    public static HostPreference.Host desired() {
        if (!library() || !DiegesisClientHost.available() || !serverHasLibrary()) return HostPreference.Host.NATIVE;
        if (ClientConfig.get(ClientConfig.CINEMATIC_HOST) == ClientConfig.CinematicHost.NATIVE) return HostPreference.Host.NATIVE;
        return ClientConfig.cameraStyle() == ClientConfig.CameraStyle.CLOSE_UP ? HostPreference.Host.DIEGESIS : HostPreference.Host.NATIVE;
    }

    /**
     * Tells the server the host when it changed (login, options changed, a view closed). A view that went over to the native host
     * stays native for the server as long as it is open, whenever the library's session there ends; the wanted host counts again
     * from the next one.
     */
    public static void sync(boolean force) {
        HostPreference.Host host = library() && DiegesisClientHost.gaveUp(ClientWorkshop.focus()) ? HostPreference.Host.NATIVE : desired();
        if (force || host != sent) tell(host);
        if (force) noteServerWithoutLibrary();
    }

    /** One line in the log per connection when this client has Diegesis and the server does not (diagnostics). */
    private static void noteServerWithoutLibrary() {
        if (!library() || notedServerWithoutLibrary || Minecraft.getInstance().getConnection() == null || serverHasLibrary()) return;
        notedServerWithoutLibrary = true;
        ImmersiveBrewing.LOGGER.info("Immersive Brewing: this server does not run Diegesis; Brewing's own close-up camera presents every "
                + "working view here");
    }

    /**
     * The current view goes over to the native host while a library session may still be open at its station: told at once, so that
     * the server keeps the view when that session ends.
     */
    static void handOver() {
        tell(HostPreference.Host.NATIVE);
    }

    private static void tell(HostPreference.Host host) {
        var mc = Minecraft.getInstance();
        if (mc.getConnection() == null || mc.player == null) return;
        sent = host;
        try {
            ModNetwork.sendToServer(new WorkshopHostC2S(host));
        } catch (RuntimeException e) {
            ImmersiveBrewing.LOGGER.debug("Immersive Brewing: host preference not sent yet", e);
            sent = null;
        }
    }

    /** Client tick: keeps the server's copy of the preference current (options can change from several screens). */
    public static void tick() {
        if (++recheck >= 20) {
            recheck = 0;
            sync(false);
        }
    }

    /** Leaving a world: the next connection is told again. */
    public static void reset() {
        sent = null;
        notedServerWithoutLibrary = false;
    }

    /**
     * Starts presenting a working view the server just opened. True when the Diegesis host takes it (a session is starting or
     * already runs at this station); false when the native camera must frame it.
     */
    public static boolean present(BlockPos pos, com.otectus.immersivebrewing.workshop.WorkshopKind kind) {
        // A server that was last told "native" issued no ticket for this view (a view that went over to the native host is left
        // for a neighbour, or the option changed a moment ago). Without the library here or there, desired() is NATIVE.
        if (desired() != HostPreference.Host.DIEGESIS || sent == HostPreference.Host.NATIVE) return false;
        return DiegesisClientHost.start(pos, kind);
    }

    /** Whether the Diegesis host presents the view at {@code pos} now (a session asked for, or confirmed). */
    public static boolean cinematic(@Nullable BlockPos pos) {
        return pos != null && library() && DiegesisClientHost.presenting(pos);
    }

    /**
     * Whether Diegesis owns the view at {@code pos}: its focused station is that Brewing station and the server confirmed the
     * session, with no fallback taken. Positive compatibility checks assert this, so the native fallback can not pass for a
     * working integration.
     */
    public static boolean libraryOwns(@Nullable BlockPos pos) {
        return pos != null && library() && DiegesisClientHost.owns(pos);
    }

    /**
     * Why the native host took the last view the Diegesis host was asked to present at {@code pos}, or null (diagnostics). Null
     * in a game without the library, where the native host is simply the host, not a fallback.
     */
    @Nullable
    public static String fallbackReason(@Nullable BlockPos pos) {
        return pos == null || !library() ? null : DiegesisClientHost.fallback(pos);
    }

    /** The deliberate inspect action in whichever host presents the view. */
    public static void toggleInspect(@Nullable BlockPos pos) {
        if (cinematic(pos)) DiegesisClientHost.toggleInspect();
        else WorkshopCamera.toggleInspect();
    }

    public static boolean inspecting(@Nullable BlockPos pos) {
        return cinematic(pos) ? DiegesisClientHost.inspecting() : WorkshopCamera.inspecting();
    }

    /**
     * Whether the working view at {@code pos} has settled in whichever host presents it: the cinematic session has arrived, or
     * the native camera works (or works from the eyes). Smoke tests and footage wait for this.
     */
    public static boolean settled(@Nullable BlockPos pos) {
        if (pos == null) return false;
        if (cinematic(pos)) return !DiegesisClientHost.arriving() && DiegesisClientHost.confirmed(pos);
        return WorkshopCamera.phase() == WorkshopCamera.Phase.WORKING || WorkshopCamera.eyeView();
    }

    /** Whether the camera is still flying in (actions wait for arrival in either host, as the library's own clicks do). */
    public static boolean arriving(@Nullable BlockPos pos) {
        if (cinematic(pos)) return DiegesisClientHost.arriving();
        return WorkshopCamera.phase() == WorkshopCamera.Phase.ENTERING;
    }

    /** Whether a library session (any station's, any mod's) is still running or flying away: the native camera waits. */
    public static boolean libraryBusy() {
        return library() && DiegesisClientHost.busy();
    }

    /** A screen over a cinematic view closed: the working screen takes its place at once. False when there is no such view to return to. */
    public static boolean resumeCinematic() {
        return library() && DiegesisClientHost.resume();
    }

    /** Ends a cinematic view from the client (the player walked off while a child screen was open). */
    public static void endCinematic() {
        if (library()) DiegesisClientHost.end();
    }

    /** The Notebook opens over the view (deliberate reading): the cinematic session keeps the camera on the station. */
    public static void readingOver() {
        if (library()) DiegesisClientHost.readingOver();
    }

    private WorkshopHosts() {}
}
