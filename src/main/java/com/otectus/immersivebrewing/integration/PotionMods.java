package com.otectus.immersivebrewing.integration;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.otectus.immersivebrewing.ImmersiveBrewing;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.fml.ModList;
import org.jetbrains.annotations.Nullable;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * The third-party potion mods Immersive Brewing ships data for (spec 18, 1.5.0 §4.6).
 *
 * <p>Packaged compat ownership and multi-mod dependency records are generated into
 * {@code /immersive_brewing-compat.json} and loaded from the bundled classpath resource. Filtering checks the exact
 * resource kind, ID, originating resource pack, and every required mod dependency so disabling one shared dependency
 * (e.g. {@code irons_spellbooks}) removes all shared routes without touching deliberate user-pack replacements or
 * unrelated namespaces.
 */
public final class PotionMods {
    public static final String OWNERSHIP_RESOURCE = "/immersive_brewing-compat.json";

    /** Original 1.0–1.4 integrations: Apothecary, Potions, Potions And More Potions, PotionsMaster, RPG Potions. */
    public static final List<String> IDS = List.of("apothecary", "morepotions", "potionsmaster", "rpg_potions");

    /** 1.4.1 Forge registry-backed mod integrations shipped under {@code compat/<modid>/}. */
    public static final List<String> EXTENDED_IDS = List.of(
            "apotheosis", "alexsmobs", "alexscaves", "irons_spellbooks",
            "brewing_notes", "floral_tonics_and_tinctures",
            "ars_nouveau",
            "autumnity", "upgrade_aquatic", "atmospheric", "buzzier_bees", "caverns_and_chasms",
            "the_bumblezone", "netherdepthsupgrade", "l2complements", "mythicupgrades",
            "undergarden", "eidolon", "forbidden_arcanus", "malum",
            "sizeshiftingpotions", "cyclic", "enigmaticlegacy", "davespotioneering",
            "miners_delight", "deeperdarker", "illagerinvasion", "rottencreatures",
            "mowziesmobs", "parcool", "iceandfire", "gulliver", "shulespotions");

    /** All 37 shipped built-in integrations audited by {@code /immersivebrewing report}. */
    public static final List<String> ALL_IDS = combineIds();

    private static final Set<String> KNOWN_SET = Set.copyOf(ALL_IDS);

    public enum Kind {
        RECIPES("recipes"),
        REAGENT_PROFILES("reagent_profiles"),
        EFFECT_POLICIES("effect_policies"),
        BREW_PROFILES("brew_profiles"),
        WORKSHOP_PROFILES("workshop_profiles"),
        REACTION_FAMILIES("reaction_families");

        private final String key;

        Kind(String key) {
            this.key = key;
        }

        public String key() {
            return key;
        }

        @Nullable
        public static Kind fromKey(String key) {
            for (Kind k : values()) {
                if (k.key.equals(key)) return k;
            }
            return null;
        }
    }

    /** Packaged ownership record from {@code immersive_brewing-compat.json}. */
    public record CompatEntry(
            String owner,
            List<String> requiredMods,
            @Nullable ResourceLocation recipeType,
            String sha256) {}

    private static final Map<Kind, Map<ResourceLocation, CompatEntry>> PACKAGED = loadOwnership();
    private static final int TOTAL_PACKAGED = PACKAGED.values().stream().mapToInt(Map::size).sum();

    private static List<String> combineIds() {
        List<String> out = new ArrayList<>(IDS.size() + EXTENDED_IDS.size());
        out.addAll(IDS);
        out.addAll(EXTENDED_IDS);
        return List.copyOf(out);
    }

    private static Map<Kind, Map<ResourceLocation, CompatEntry>> loadOwnership() {
        Map<Kind, Map<ResourceLocation, CompatEntry>> table = new EnumMap<>(Kind.class);
        for (Kind kind : Kind.values()) {
            table.put(kind, Map.of());
        }
        try (InputStream stream = PotionMods.class.getResourceAsStream(OWNERSHIP_RESOURCE)) {
            if (stream == null) {
                ImmersiveBrewing.LOGGER.error("Immersive Brewing: missing bundled compat ownership resource {}", OWNERSHIP_RESOURCE);
                return Collections.unmodifiableMap(table);
            }
            JsonObject root = new Gson().fromJson(new InputStreamReader(stream, StandardCharsets.UTF_8), JsonObject.class);
            JsonObject entries = root != null && root.has("entries") ? root.getAsJsonObject("entries") : null;
            if (entries == null) return Collections.unmodifiableMap(table);
            for (Kind kind : Kind.values()) {
                if (!entries.has(kind.key())) continue;
                JsonObject kindObj = entries.getAsJsonObject(kind.key());
                Map<ResourceLocation, CompatEntry> map = new LinkedHashMap<>(kindObj.size());
                for (Map.Entry<String, JsonElement> e : kindObj.entrySet()) {
                    ResourceLocation id = ResourceLocation.tryParse(e.getKey());
                    if (id == null || !e.getValue().isJsonObject()) continue;
                    JsonObject obj = e.getValue().getAsJsonObject();
                    String owner = normalizeModId(obj.has("owner") ? obj.get("owner").getAsString() : "");
                    List<String> required = new ArrayList<>();
                    if (obj.has("required_mods") && obj.get("required_mods").isJsonArray()) {
                        JsonArray arr = obj.getAsJsonArray("required_mods");
                        for (JsonElement m : arr) {
                            String norm = normalizeModId(m.getAsString());
                            if (!norm.isEmpty() && !required.contains(norm)) required.add(norm);
                        }
                    }
                    if (required.isEmpty() && !owner.isEmpty()) required.add(owner);
                    ResourceLocation recipeType = obj.has("recipe_type") ? ResourceLocation.tryParse(obj.get("recipe_type").getAsString()) : null;
                    String sha256 = obj.has("sha256") ? obj.get("sha256").getAsString() : "";
                    map.put(id, new CompatEntry(owner, List.copyOf(required), recipeType, sha256));
                }
                table.put(kind, Collections.unmodifiableMap(map));
            }
        } catch (Exception e) {
            ImmersiveBrewing.LOGGER.error("Immersive Brewing: failed to read {}", OWNERSHIP_RESOURCE, e);
        }
        return Collections.unmodifiableMap(table);
    }

    public static boolean loaded(String id) {
        ModList list = ModList.get();
        return list != null && list.isLoaded(id);
    }

    public static String normalizeModId(@Nullable String raw) {
        return raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
    }

    public static boolean isKnownMod(@Nullable String id) {
        return id != null && KNOWN_SET.contains(normalizeModId(id));
    }

    /** The id path prefix of a mod's data, for recipes and definitions alike. */
    public static String prefix(String id) {
        return "compat/" + id + "/";
    }

    @Nullable
    public static CompatEntry packagedEntry(Kind kind, @Nullable ResourceLocation id) {
        if (kind == null || id == null) return null;
        return PACKAGED.getOrDefault(kind, Map.of()).get(id);
    }

    public static Map<ResourceLocation, CompatEntry> allPackaged(Kind kind) {
        return PACKAGED.getOrDefault(kind, Map.of());
    }

    public static int totalPackagedCount() {
        return TOTAL_PACKAGED;
    }

    /**
     * All required mod IDs for a packaged compat resource, or empty if not packaged.
     */
    public static List<String> requiredModsOf(Kind kind, @Nullable ResourceLocation id) {
        CompatEntry entry = packagedEntry(kind, id);
        return entry != null ? entry.requiredMods() : List.of();
    }

    /**
     * Evaluates whether a packaged compat resource is permitted under the active compatibility switches.
     * Deliberate user-pack replacements ({@code packagedSource == false}) bypass packaged switches completely.
     */
    public static boolean isPackagedAllowed(
            Kind kind,
            @Nullable ResourceLocation id,
            boolean packagedSource,
            boolean enableBuiltInCompat,
            Set<String> disabledCompatMods,
            Predicate<String> modLoaded) {
        if (!packagedSource) return true;
        CompatEntry entry = packagedEntry(kind, id);
        if (entry == null) return true;
        if (!enableBuiltInCompat) return false;
        for (String req : entry.requiredMods()) {
            if (!modLoaded.test(req)) return false;
            if (disabledCompatMods.contains(req)) return false;
        }
        return true;
    }

    /**
     * Returns the first disabled or unloaded required mod ID blocking a packaged resource, or {@code "builtin_disabled"}
     * if {@code enableBuiltInCompat} is false, or {@code null} when allowed.
     */
    @Nullable
    public static String denialReason(
            Kind kind,
            @Nullable ResourceLocation id,
            boolean packagedSource,
            boolean enableBuiltInCompat,
            Set<String> disabledCompatMods,
            Predicate<String> modLoaded) {
        if (!packagedSource) return null;
        CompatEntry entry = packagedEntry(kind, id);
        if (entry == null) return null;
        if (!enableBuiltInCompat) return "builtin_disabled";
        for (String req : entry.requiredMods()) {
            if (disabledCompatMods.contains(req)) return req;
        }
        for (String req : entry.requiredMods()) {
            if (!modLoaded.test(req)) return "missing:" + req;
        }
        return null;
    }

    /**
     * Normalizes and validates raw {@code disabledCompatMods} entries: trims, lowercases ROOT, deduplicates, checks
     * bounds (0..256 entries, ≤64 chars each, valid namespace syntax), and reports unknown syntactically valid IDs as
     * warnings (inert).
     */
    public record NormalizedDisabledMods(Set<String> mods, List<String> errors, List<String> warnings) {}

    public static NormalizedDisabledMods normalizeDisabledMods(List<String> raw) {
        List<String> errors = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        Set<String> normalized = new LinkedHashSet<>();
        if (raw == null || raw.isEmpty()) {
            return new NormalizedDisabledMods(Set.of(), List.of(), List.of());
        }
        if (raw.size() > com.otectus.immersivebrewing.config.ServerConfig.MAX_DISABLED_COMPAT_MODS) {
            errors.add("immersive_brewing-server.toml: reagents.disabledCompatMods has " + raw.size()
                    + " entries (maximum " + com.otectus.immersivebrewing.config.ServerConfig.MAX_DISABLED_COMPAT_MODS + ")");
            return new NormalizedDisabledMods(Set.of(), List.copyOf(errors), List.of());
        }
        Set<String> warnedUnknown = new LinkedHashSet<>();
        for (int i = 0; i < raw.size(); i++) {
            String entry = raw.get(i);
            String origin = "immersive_brewing-server.toml: reagents.disabledCompatMods[" + i + "]";
            if (entry == null || entry.isBlank()) {
                warnings.add(origin + ": empty mod id ignored");
                continue;
            }
            String norm = normalizeModId(entry);
            if (norm.length() > com.otectus.immersivebrewing.config.ServerConfig.MAX_COMPAT_MOD_ID_LENGTH) {
                errors.add(origin + ": mod id exceeds " + com.otectus.immersivebrewing.config.ServerConfig.MAX_COMPAT_MOD_ID_LENGTH + " characters");
                continue;
            }
            if (!ResourceLocation.isValidNamespace(norm)) {
                errors.add(origin + ": invalid mod id '" + entry + "'");
                continue;
            }
            normalized.add(norm);
            if (!isKnownMod(norm) && warnedUnknown.add(norm)) {
                warnings.add(origin + ": unknown built-in compat mod id '" + norm + "' (ignored; remains inert)");
            }
        }
        return new NormalizedDisabledMods(Set.copyOf(normalized), List.copyOf(errors), List.copyOf(warnings));
    }

    /**
     * If {@code id} uses the shipped {@code immersive_brewing:compat/<modid>/...} or flat
     * {@code immersive_brewing:compat/<modid>} layout, returns {@code <modid>}; else null. Never classifies arbitrary
     * third-party namespaces by path.
     */
    @Nullable
    public static String compatModOf(@Nullable ResourceLocation id) {
        if (id == null || !ImmersiveBrewing.MOD_ID.equals(id.getNamespace())) return null;
        for (Kind kind : Kind.values()) {
            CompatEntry entry = PACKAGED.getOrDefault(kind, Map.of()).get(id);
            if (entry != null) return entry.owner();
        }
        String path = id.getPath();
        if (!path.startsWith("compat/")) return null;
        String rest = path.substring("compat/".length());
        if (rest.endsWith(".json")) rest = rest.substring(0, rest.length() - ".json".length());
        int slash = rest.indexOf('/');
        String candidate = slash >= 0 ? rest.substring(0, slash) : rest;
        return candidate.isEmpty() ? null : candidate;
    }

    private PotionMods() {}
}
