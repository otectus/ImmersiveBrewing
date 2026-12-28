package com.otectus.immersivebrewing.client.guide;

import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * The demonstrations (Ponder scenes, {@code client/compat/ponder}). Library-free: the Notebook's Watch buttons, the help paths
 * and the tests name lessons through this enum. Each lesson has the entry it belongs to (the Watch button returns there) and
 * the items its scene is listed under in Ponder. The ids are the contract with {@code tools/notebook/outline.py} and the lang
 * keys {@code lesson.immersive_brewing.<id>}.
 */
public enum Lessons {
    FIRST_BREW("start/first_batch", "brewers_kettle", "wooden_brewing_paddle", "brewers_notebook"),
    CHOOSING_ROUTE("brewing/routes", "brewers_kettle"),
    PREPARED_REAGENTS("preparation/kits", "apothecary_mortar", "prepared_reagent_kit"),
    PREPARATION_MATERIALS("preparation/families", "apothecary_mortar"),
    HEAT_AND_SETTLING("brewing/heat", "brewers_kettle"),
    REACTION_FAMILIES("brewing/reactions", "brewers_kettle"),
    PADDLE_POSTURE("brewing/posture", "wooden_brewing_paddle", "iron_brewing_paddle"),
    CONTROLLED_TRANSFERS("brewing/transfers", "brewers_kettle"),
    CONTAINER_FINISHING("brewing/finishing", "brewers_kettle"),
    PURIFICATION("alembic/purification", "alembic"),
    RECLAMATION("alembic/reclamation", "alembic", "spent_alchemical_salt"),
    RACK_AND_CARRIER("storage/rack", "apothecary_rack", "batch_carrier"),
    QUALITY_IN_PRACTICE("quality/score", "brewers_notebook", "prepared_reagent_kit"),
    COOPERATIVE_BREWING("cooperation/parts", "brewers_kettle"),
    SEAL_AND_RECOVER("recovery/sealing", "recovery_batch", "brewers_kettle"),
    BLOCKED_OUTPUT("recovery/blocked", "alembic", "brewers_kettle"),
    STAND_MODES("world/stands", "brewers_notebook"),
    AUTOMATION("world/automation", "apothecary_rack", "brewers_kettle"),
    OPTIONAL_INTEGRATIONS("world/mods", "brewers_notebook"),
    ACCESS_AND_CONTROLS("controls/keyboard_only", "brewers_notebook", "brewers_kettle");

    /** The Notebook entry the lesson belongs to. */
    public final String entry;
    /** Items (this mod's paths) whose Ponder index lists the lesson. */
    public final String[] items;

    Lessons(String entry, String... items) {
        this.entry = entry;
        this.items = items;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** Demonstration structure name under {@code assets/immersive_brewing/ponder/<name>.nbt}. Library-free. */
    public String structure() {
        return switch (this) {
            case PREPARED_REAGENTS, QUALITY_IN_PRACTICE -> "workshop";
            case PREPARATION_MATERIALS -> "mortar";
            case PURIFICATION, RECLAMATION, BLOCKED_OUTPUT -> "alembic";
            case RACK_AND_CARRIER -> "rack";
            case COOPERATIVE_BREWING -> "cooperation";
            case STAND_MODES -> "stands";
            case AUTOMATION -> "automation";
            default -> "kettle";
        };
    }

    @Nullable
    public static Lessons byId(@Nullable String id) {
        if (id == null) return null;
        for (Lessons lesson : values()) if (lesson.id().equals(id)) return lesson;
        return null;
    }
}
