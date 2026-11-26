package com.otectus.immersivebrewing.integration.diegesis;

import net.minecraftforge.fml.ModList;

/**
 * Whether Diegesis is installed on this side. Diegesis is optional on both sides (ADR-6): without it, here or on the server,
 * Brewing's own close-up camera presents every working view, and nothing about the work, the items or the results changes.
 *
 * <p>This class names no Diegesis type, so it loads with or without the library. Every path into the classes that do
 * ({@link BrewingStations}, {@code BrewingStationLogic}, and on the client {@code DiegesisClientHost} and the other library
 * classes in {@code client/workshop/host}) asks it first, so a missing library's classes are never loaded. {@link DiegesisHost}
 * and {@link HostPreference} are the server's library-free boundary; {@code WorkshopHosts} is the client's.</p>
 */
public final class DiegesisPresence {
    /** Diegesis's mod id (its {@code Diegesis.MOD_ID}, repeated here so that reading it loads nothing of the library). */
    public static final String MOD_ID = "diegesis";

    private static final boolean LOADED = ModList.get() != null && ModList.get().isLoaded(MOD_ID);

    /** Whether Diegesis is installed in this game (client or server). */
    public static boolean loaded() {
        return LOADED;
    }

    private DiegesisPresence() {}
}
