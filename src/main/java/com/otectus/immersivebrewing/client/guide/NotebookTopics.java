package com.otectus.immersivebrewing.client.guide;

import com.otectus.immersivebrewing.workshop.WorkshopKind;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * Where the Notebook opens (entry ids of {@code immersive_brewing:brewers_notebook}, checked by tools/generate_book.py):
 * the help entry for a station in a given state, and the entry an old (1.2) Notebook tab preference maps to, so a player's
 * saved tab is honoured instead of discarded.
 */
public final class NotebookTopics {
    public static final String WELCOME = "start/welcome";

    /** The entry that helps with what is in front of the player at a station. */
    public static String station(WorkshopKind kind, boolean running, boolean sealed) {
        return switch (kind) {
            case KETTLE -> sealed ? "recovery/sealing" : running ? "brewing/heat" : "start/first_batch";
            case MORTAR -> sealed ? "recovery/sealing" : running ? "preparation/endpoints" : "preparation/families";
            case ALEMBIC -> sealed ? "recovery/sealing" : "alembic/purification";
            case RACK -> "storage/rack";
        };
    }

    /** The entry an old Notebook tab (1.2's eleven pages) opens at. */
    public static String forTab(@Nullable String tab) {
        if (tab == null || tab.isEmpty()) return WELCOME;
        return switch (tab.toLowerCase(Locale.ROOT)) {
            case "stations" -> "stations/kettle";
            case "controls" -> "controls/keys";
            case "quality" -> "quality/score";
            case "recovery" -> "recovery/sealing";
            case "recipes" -> "workspace/recipes";
            case "reagents" -> "preparation/families";
            case "compatibility" -> "workspace/compatibility";
            case "favorites" -> "workspace/favorites";
            case "journal" -> "workspace/journal";
            case "practice" -> "workspace/practice";
            default -> WELCOME;
        };
    }

    private NotebookTopics() {}
}
