package com.otectus.immersivebrewing.integration.diegesis;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.interaction.WorkshopPresence;
import com.otectus.immersivebrewing.workshop.WorkshopKind;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.common.util.FakePlayer;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * The server half of the presentation host boundary (ADR-6): ties a player's Brewing working view (its presence, the only
 * authority) to a Diegesis station session when that player's client asked for the cinematic host. Server thread only.
 *
 * <p>Opening: {@code WorkshopPresence.enter} (reached only from an ordinary validated block use, a validated neighbour switch or
 * a validated return from the drawer) calls {@link #viewOpened}, which issues that player a single-use ticket for exactly that
 * station and view epoch; the client host then starts the library session, and the library's open request consumes the
 * ticket ({@link BrewingStations#admits}).
 * Closing goes both ways without loops: Brewing ending a view closes the session ({@link #viewClosed}), the library ending a
 * session ends the view ({@link #closedByLibrary}, unless the client presents natively by then); a guard set stops each from
 * echoing the other.</p>
 *
 * <p>Diegesis is optional. This class names no library type: {@code WorkshopPresence} calls it for every view, and without the
 * library (on this server) it does nothing at all, so every view is the native host's. Only behind
 * {@link DiegesisPresence#loaded()} does it reach {@link BrewingStations}, which talks to the library.</p>
 */
public final class DiegesisHost {
    private static final Set<UUID> CLOSING = new HashSet<>();
    private static boolean failed;

    /**
     * Brewing opened (or moved) a working view: lets this player's client start the matching library session, if it asked for
     * the cinematic host. A session already open at the same station (returning from the drawer) is kept.
     */
    public static void viewOpened(ServerPlayer player, BlockPos pos, WorkshopKind kind, int epoch) {
        if (!DiegesisPresence.loaded() || failed || player instanceof FakePlayer
                || HostPreference.of(player.getUUID()) != HostPreference.Host.DIEGESIS) return;
        if (!BrewingStations.registered(kind)) return;
        BrewingStations.issue(player, pos, epoch);
    }

    /** Brewing ended a working view (leave, damage, death, range, station removed, logout): ends the matching session. */
    public static void viewClosed(ServerPlayer player, BlockPos pos) {
        if (!DiegesisPresence.loaded()) return;
        BrewingStations.withdraw(player.getUUID());
        if (failed || CLOSING.contains(player.getUUID())) return;
        closeSession(player, pos);
    }

    /** The server stopped: unused tickets are forgotten (there are none without the library). */
    public static void serverStopped() {
        CLOSING.clear();
        if (DiegesisPresence.loaded()) BrewingStations.clearTickets();
    }

    /** Ends this player's Diegesis session at {@code pos}, if they have one there. Only with the library installed. */
    static void closeSession(ServerPlayer player, BlockPos pos) {
        if (failed) return;
        UUID id = player.getUUID();
        try {
            if (!BrewingStations.inSession(player, pos)) return;
            CLOSING.add(id);
            BrewingStations.close(player);
        } catch (RuntimeException | LinkageError e) {
            failed = true;
            ImmersiveBrewing.LOGGER.error("Immersive Brewing: Diegesis could not close a station; cinematic views are off until restart", e);
        } finally {
            CLOSING.remove(id);
        }
    }

    /**
     * The library ended a session: the working view at that station ends too (only this player's leases are released). Not when the
     * client has handed its views to the native host meanwhile (the library failed there): then only the presentation ended, and
     * the view goes on under Brewing's own checks, exactly as a native view does.
     */
    static void closedByLibrary(ServerPlayer player, BlockPos pos) {
        UUID id = player.getUUID();
        if (CLOSING.contains(id) || !WorkshopPresence.at(player, pos) || HostPreference.of(id) != HostPreference.Host.DIEGESIS) return;
        CLOSING.add(id);
        try {
            WorkshopPresence.leave(player, "");
        } finally {
            CLOSING.remove(id);
        }
    }

    private DiegesisHost() {}
}
