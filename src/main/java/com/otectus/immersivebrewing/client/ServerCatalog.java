package com.otectus.immersivebrewing.client;

import com.otectus.immersivebrewing.network.packet.CatalogSupportS2C;
import com.otectus.immersivebrewing.recipe.PlanIndex;
import net.minecraft.resources.ResourceLocation;

import java.util.Collection;
import java.util.Map;

/**
 * One source of recipe support for the Notebook, JEI and compatibility page (1.5.0 §4.6).
 * Populated atomically alongside {@code BrewingDefinitions} and {@code EffectivePolicy} when a matching sync epoch pair
 * commits in {@link ClientPacketHandler}. Unknown means not yet synced.
 */
public final class ServerCatalog {
    private static volatile Map<ResourceLocation, PlanIndex.Entry> entries = Map.of();
    private static volatile long syncEpoch = 0L;
    private static volatile int generation = -1;
    private static volatile boolean arrowConflict;
    public static volatile Runnable changed = () -> {};

    /** Entry point for packet routing; forwards into the atomic epoch pair assembler. */
    public static void accept(CatalogSupportS2C p) {
        ClientPacketHandler.catalogSupport(p);
    }

    /** Commits validated catalog entries without firing listeners (used by atomic pair commit). */
    public static void commitQuiet(long epoch, int gen, boolean conflict, Map<ResourceLocation, PlanIndex.Entry> committed) {
        syncEpoch = epoch;
        generation = gen;
        arrowConflict = conflict;
        entries = Map.copyOf(committed);
    }

    public static PlanIndex.Entry entry(ResourceLocation id) {
        return entries.get(id);
    }

    public static Collection<PlanIndex.Entry> entries() {
        return entries.values();
    }

    public static long syncEpoch() {
        return syncEpoch;
    }

    public static int generation() {
        return generation;
    }

    public static boolean ready() {
        return generation >= 0 && syncEpoch > 0L;
    }

    public static boolean arrowConflict() {
        return arrowConflict;
    }

    public static void reset() {
        entries = Map.of();
        syncEpoch = 0L;
        generation = -1;
        arrowConflict = false;
    }

    private ServerCatalog() {}
}
