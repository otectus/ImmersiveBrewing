package com.otectus.immersivebrewing.integration;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.fml.ModList;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * The third-party potion mods Immersive Brewing ships data for (spec 18, "broader mod support"): plans for their
 * registered brewing recipes, reagent profiles, effect policies and Alembic recipes under {@code compat/<modid>/}, each
 * file loaded only with its mod ({@code neoforge:mod_loaded}). No class of theirs is referenced, so nothing here can load
 * without them; their brewing reaches the Kettle through NeoForge's potion brewing registry like any other recipe.
 */
public final class PotionMods {
    /** Original 1.0–1.4 integrations: Apothecary, Potions, Potions And More Potions, PotionsMaster, RPG Potions. */
    public static final List<String> IDS = List.of("apothecary", "morepotions", "potionsmaster", "rpg_potions");

    /** 1.4.1 registry-backed mod integrations shipped under {@code compat/<modid>/}. */
    public static final List<String> EXTENDED_IDS = List.of(
            "apotheosis", "alexsmobs", "alexscaves", "irons_spellbooks",
            "brewing_notes", "floral_tonics_and_tinctures",
            "ars_nouveau",
            "autumnity", "upgrade_aquatic", "atmospheric", "buzzier_bees", "caverns_and_chasms",
            "the_bumblezone", "netherdepthsupgrade", "l2complements", "mythicupgrades",
            "undergarden", "eidolon", "forbidden_arcanus", "malum",
            "sizeshiftingpotions", "cyclic", "enigmaticlegacy", "davespotioneering",
            "miners_delight", "deeperdarker", "illagerinvasion", "rottencreatures",
            "mowziesmobs", "parcool", "iceandfire");

    /** All shipped built-in integrations audited by {@code /immersivebrewing report}. */
    public static final List<String> ALL_IDS = combineIds();

    private static List<String> combineIds() {
        List<String> out = new ArrayList<>(IDS.size() + EXTENDED_IDS.size());
        out.addAll(IDS);
        out.addAll(EXTENDED_IDS);
        return List.copyOf(out);
    }

    public static boolean loaded(String id) {
        return ModList.get().isLoaded(id);
    }

    /** The id path prefix of a mod's data, for recipes and definitions alike. */
    public static String prefix(String id) {
        return "compat/" + id + "/";
    }

    /** If {@code id} belongs to shipped {@code immersive_brewing:compat/<modid>/...}, returns {@code <modid>}; else null. */
    @Nullable
    public static String compatModOf(@Nullable ResourceLocation id) {
        if (id == null || !ImmersiveBrewing.MOD_ID.equals(id.getNamespace())) return null;
        String path = id.getPath();
        if (!path.startsWith("compat/")) return null;
        String rest = path.substring("compat/".length());
        int slash = rest.indexOf('/');
        return slash >= 0 ? rest.substring(0, slash) : rest;
    }

    private PotionMods() {}
}
