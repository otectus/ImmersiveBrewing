package com.otectus.immersivebrewing.data;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.config.ServerConfig;
import com.otectus.immersivebrewing.minigame.brewing.KettleSetup;
import com.otectus.immersivebrewing.minigame.brewing.Signature;
import com.otectus.immersivebrewing.minigame.preparation.PreparationMode;
import com.otectus.immersivebrewing.workshop.ReactionFamily;
import com.otectus.immersivebrewing.workshop.ReactionFamilyDefinition;
import com.otectus.immersivebrewing.workshop.WorkshopProfile;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Compiles {@code immersive_brewing-server.toml}'s {@code [reagents].mappings} entries through the same validated data
 * model used by datapacks (1.4.1, 1.5.0 §4.5), producing synthetic {@link ReagentProfile}, {@link BrewProfile}, and
 * {@link WorkshopProfile} entries with exact source diagnostics ({@code serverconfig:reagents.mappings[i]}).
 */
public final class ConfigReagentMappings {
    public static final int DEFAULT_PRIORITY = 1000;

    public record Compiled(
            List<ReagentProfile> reagents,
            Map<ResourceLocation, BrewProfile> brews,
            List<WorkshopProfile> workshop,
            List<String> errors,
            List<String> warnings,
            boolean structuralFailure) {
        public Compiled(
                List<ReagentProfile> reagents,
                Map<ResourceLocation, BrewProfile> brews,
                List<WorkshopProfile> workshop,
                List<String> errors,
                List<String> warnings) {
            this(reagents, brews, workshop, errors, warnings, false);
        }
    }

    public static Compiled compile(
            List<String> rawLines,
            Predicate<ResourceLocation> knownItem,
            Map<ResourceLocation, ReactionFamilyDefinition> families,
            List<ReagentProfile> baseReagents,
            List<WorkshopProfile> baseWorkshop) {
        return compile(rawLines, knownItem, families, baseReagents, baseWorkshop, Map.of(), null);
    }

    public static Compiled compile(
            List<String> rawLines,
            Predicate<ResourceLocation> knownItem,
            Map<ResourceLocation, ReactionFamilyDefinition> families,
            List<ReagentProfile> activeReagents,
            List<WorkshopProfile> activeWorkshop,
            Map<ResourceLocation, ReagentProfile> disabledReagents,
            @Nullable Predicate<ResourceLocation> isTagEmpty) {
        List<ReagentProfile> reagents = new ArrayList<>();
        Map<ResourceLocation, BrewProfile> brews = new LinkedHashMap<>();
        List<WorkshopProfile> workshop = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        List<String> warnings = new ArrayList<>();

        if (rawLines == null || rawLines.isEmpty()) {
            return new Compiled(reagents, brews, workshop, errors, warnings, false);
        }

        if (rawLines.size() > ServerConfig.MAX_REAGENT_MAPPINGS) {
            errors.add("immersive_brewing-server.toml: reagents.mappings has " + rawLines.size()
                    + " entries (maximum " + ServerConfig.MAX_REAGENT_MAPPINGS + "); rejecting whole mapping set");
            return new Compiled(reagents, brews, workshop, errors, warnings, true);
        }

        for (int index = 0; index < rawLines.size(); index++) {
            String raw = rawLines.get(index);
            String origin = "immersive_brewing-server.toml: reagents.mappings[" + index + "]";
            if (raw == null || raw.isBlank()) {
                warnings.add(origin + ": empty entry ignored");
                continue;
            }
            if (raw.length() > ServerConfig.MAX_REAGENT_MAPPING_LENGTH) {
                errors.add(origin + ": expression exceeds " + ServerConfig.MAX_REAGENT_MAPPING_LENGTH + " characters");
                continue;
            }
            int eq = raw.indexOf('=');
            if (eq <= 0 || eq == raw.length() - 1) {
                errors.add(origin + ": expected '<item_or_#tag> = <family>[, <material_or_profile>]' (missing '=')");
                continue;
            }
            String lhs = raw.substring(0, eq).trim();
            String rhs = raw.substring(eq + 1).trim();
            Selector selector = parseSelector(lhs, knownItem, origin, errors);
            if (selector == null) continue;

            if (isTagEmpty != null && !selector.tags().isEmpty()) {
                for (ResourceLocation tag : selector.tags()) {
                    if (isTagEmpty.test(tag)) {
                        warnings.add(origin + ": item tag '#" + tag + "' currently matches no items (preserved for reload)");
                    }
                }
            }

            String[] tokens = rhs.split(",");
            String familyToken = tokens[0].trim();
            if (familyToken.isEmpty() || familyToken.contains("=")) {
                errors.add(origin + ": first value after '=' must be a reaction family name or resource id");
                continue;
            }
            ResourceLocation familyId = ReactionFamily.resolveId(familyToken);
            if (familyId == null || !families.containsKey(familyId)) {
                errors.add(origin + ": unknown reaction family '" + familyToken + "'");
                continue;
            }
            ReactionFamilyDefinition familyDef = families.get(familyId);

            String prepSpec = null;
            boolean hasPrep = false;
            Double coolingOpt = null;
            boolean hasCooling = false;
            Double sensitivityOpt = null;
            boolean hasSensitivity = false;
            int priority = DEFAULT_PRIORITY;
            boolean hasPriority = false;
            boolean override = false;
            boolean hasOverride = false;
            boolean badOption = false;

            for (int t = 1; t < tokens.length; t++) {
                String tok = tokens[t].trim();
                if (tok.isEmpty()) continue;
                int kvEq = tok.indexOf('=');
                if (kvEq < 0) {
                    if (hasPrep) {
                        errors.add(origin + ": unexpected extra positional token '" + tok + "'");
                        badOption = true;
                        break;
                    }
                    prepSpec = tok;
                    hasPrep = true;
                    continue;
                }
                String k = tok.substring(0, kvEq).trim().toLowerCase(Locale.ROOT);
                String v = tok.substring(kvEq + 1).trim();
                switch (k) {
                    case "prep", "preparation", "material", "profile" -> {
                        if (hasPrep) {
                            errors.add(origin + ": duplicate preparation option '" + k + "'");
                            badOption = true;
                        } else {
                            prepSpec = v;
                            hasPrep = true;
                        }
                    }
                    case "cooling", "addition_cooling" -> {
                        if (hasCooling) {
                            errors.add(origin + ": duplicate cooling option '" + k + "'");
                            badOption = true;
                        } else {
                            Double parsed = parseDouble(v, 0.0, 0.3, origin + ": cooling", errors);
                            if (parsed == null) badOption = true;
                            else {
                                coolingOpt = parsed;
                                hasCooling = true;
                            }
                        }
                    }
                    case "sensitivity", "foam_sensitivity" -> {
                        if (hasSensitivity) {
                            errors.add(origin + ": duplicate sensitivity option '" + k + "'");
                            badOption = true;
                        } else {
                            Double parsed = parseDouble(v, 0.0, 2.0, origin + ": sensitivity", errors);
                            if (parsed == null) badOption = true;
                            else {
                                sensitivityOpt = parsed;
                                hasSensitivity = true;
                            }
                        }
                    }
                    case "priority" -> {
                        if (hasPriority) {
                            errors.add(origin + ": duplicate priority option");
                            badOption = true;
                        } else {
                            Integer parsed = parseInt(v, -100000, 100000, origin + ": priority", errors);
                            if (parsed == null) badOption = true;
                            else {
                                priority = parsed;
                                hasPriority = true;
                            }
                        }
                    }
                    case "override" -> {
                        if (hasOverride) {
                            errors.add(origin + ": duplicate override option");
                            badOption = true;
                        } else if ("true".equalsIgnoreCase(v)) {
                            override = true;
                            hasOverride = true;
                        } else if ("false".equalsIgnoreCase(v)) {
                            override = false;
                            hasOverride = true;
                        } else {
                            errors.add(origin + ": override must be true or false (got '" + v + "')");
                            badOption = true;
                        }
                    }
                    default -> {
                        errors.add(origin + ": unknown option '" + k + "'");
                        badOption = true;
                    }
                }
                if (badOption) break;
            }
            if (badOption) continue;

            ResolvedPrep prep = resolvePreparation(prepSpec, activeReagents, activeWorkshop, disabledReagents, origin, errors);
            if (!prep.valid()) continue;

            double cooling = coolingOpt != null ? coolingOpt : prep.defaultCooling();
            double sensitivity = sensitivityOpt != null ? sensitivityOpt : prep.defaultSensitivity();

            ResourceLocation mappingId = ImmersiveBrewing.id("serverconfig/mapping_" + index);
            ResourceLocation brewId = ImmersiveBrewing.id("serverconfig/brew_" + index);
            ResourceLocation workshopBrewId = ImmersiveBrewing.id("serverconfig/workshop_brewing_" + index);

            brews.put(brewId, synthesizeBrewProfile(brewId, familyDef));
            workshop.add(new WorkshopProfile(
                    workshopBrewId, WorkshopProfile.Kind.BREWING, Math.max(priority, DEFAULT_PRIORITY),
                    Selector.NONE, null, brewId, null,
                    new WorkshopProfile.Brewing(familyDef.id(), null, null, 1.0, 9.0, null),
                    null, null));

            if (prep.preparation() != null && prep.workshopPrep() != null) {
                ResourceLocation workshopPrepId = ImmersiveBrewing.id("serverconfig/workshop_prep_" + index);
                workshop.add(new WorkshopProfile(
                        workshopPrepId, WorkshopProfile.Kind.PREPARATION, priority,
                        selector, mappingId, null, prep.workshopPrep(), null, null, null));
            }

            String provenance = "serverconfig:reagents.mappings[" + index + "]";
            ReagentProfile profile = new ReagentProfile(
                    mappingId, priority, selector, prep.preparation(),
                    new ReagentProfile.Reaction(brewId, cooling, sensitivity), override, provenance);
            reagents.add(profile);
        }

        return new Compiled(reagents, brews, workshop, errors, warnings, false);
    }

    @Nullable
    private static Selector parseSelector(String lhs, Predicate<ResourceLocation> knownItem, String origin, List<String> errors) {
        if (lhs.startsWith("#")) {
            ResourceLocation tag = ResourceLocation.tryParse(lhs.substring(1).trim());
            if (tag == null) {
                errors.add(origin + ": invalid item tag selector '" + lhs + "'");
                return null;
            }
            return new Selector(Set.of(), Set.of(tag), Set.of(), Set.of());
        }
        ResourceLocation item = ResourceLocation.tryParse(lhs);
        if (item == null) {
            errors.add(origin + ": invalid item id '" + lhs + "'");
            return null;
        }
        if (!knownItem.test(item)) {
            errors.add(origin + ": unknown item registry id " + item);
            return null;
        }
        return new Selector(Set.of(item), Set.of(), Set.of(), Set.of());
    }

    private record ResolvedPrep(
            boolean valid,
            @Nullable ReagentProfile.Preparation preparation,
            @Nullable WorkshopProfile.Preparation workshopPrep,
            double defaultCooling,
            double defaultSensitivity) {}

    private static ResolvedPrep resolvePreparation(
            @Nullable String spec,
            List<ReagentProfile> activeReagents,
            List<WorkshopProfile> activeWorkshop,
            Map<ResourceLocation, ReagentProfile> disabledReagents,
            String origin,
            List<String> errors) {
        if (spec == null || "none".equalsIgnoreCase(spec)) {
            return new ResolvedPrep(true, null, null, 0.06, 1.0);
        }
        PreparationMode mode = PreparationMode.parse(spec.toLowerCase(Locale.ROOT));
        if (mode != null) {
            return switch (mode) {
                case CRYSTALLINE -> preset(mode, 240, 0.60, 0.78, 0.70, 0.86, List.of("press", "grind", "fold"), 0.25, 0.70, 0.06, 0.8);
                case FIBROUS -> preset(mode, 260, 0.55, 0.75, 0.60, 0.85, List.of("press", "grind", "fold"), 0.25, 0.65, 0.06, 0.8);
                case SOFT -> preset(mode, 240, 0.55, 0.75, 0.50, 0.85, List.of("press", "grind", "fold"), 0.20, 0.55, 0.06, 1.0);
                case BRITTLE -> preset(mode, 220, 0.58, 0.76, 0.65, 0.86, List.of("press", "grind", "fold"), 0.20, 0.60, 0.06, 0.8);
                case LIQUID -> preset(mode, 260, 0.60, 0.80, 0.80, 0.90, List.of("grind", "fold", "sweep"), 0.15, 0.50, 0.04, 1.0);
            };
        }
        ResourceLocation ref = spec.indexOf(':') < 0 ? ImmersiveBrewing.id(spec) : ResourceLocation.tryParse(spec);
        ReagentProfile source = null;
        if (ref != null) {
            for (ReagentProfile p : activeReagents) {
                if (p.id().equals(ref)) {
                    source = p;
                    break;
                }
            }
        }
        if (source == null) {
            ReagentProfile disabled = ref != null && disabledReagents != null ? disabledReagents.get(ref) : null;
            if (disabled != null) {
                String suggestion = disabled.preparation() != null
                        ? "use material preset '" + disabled.preparation().mode().serialized() + "' or re-enable its built-in compatibility"
                        : "use 'none' or re-enable its built-in compatibility";
                errors.add(origin + ": reagent profile '" + ref + "' is disabled by active compatibility switches (" + suggestion + ")");
            } else {
                errors.add(origin + ": unknown preparation preset or reagent profile '" + spec
                        + "' (use crystalline, fibrous, soft, brittle, liquid, none, or an active reagent profile id)");
            }
            return new ResolvedPrep(false, null, null, 0.06, 1.0);
        }
        WorkshopProfile.Preparation workshopPrep = null;
        if (source.preparation() != null) {
            WorkshopProfile best = null;
            for (WorkshopProfile w : activeWorkshop) {
                if (w.kind() != WorkshopProfile.Kind.PREPARATION || !ref.equals(w.sourceProfile()) || w.preparation() == null) {
                    continue;
                }
                if (best == null || w.priority() > best.priority()
                        || (w.priority() == best.priority() && w.id().toString().compareTo(best.id().toString()) < 0)) {
                    best = w;
                }
            }
            workshopPrep = best != null && best.preparation() != null
                    ? best.preparation()
                    : com.otectus.immersivebrewing.workshop.WorkshopProfiles.translate(source.preparation());
        }
        return new ResolvedPrep(true, source.preparation(), workshopPrep,
                source.reaction().additionCooling(), source.reaction().sensitivity());
    }

    private static ResolvedPrep preset(
            PreparationMode mode, int durationTicks, double endLo, double endHi, double pressureLimit, double overwork,
            List<String> operations, double usefulLo, double usefulHi, double cooling, double sensitivity) {
        ReagentProfile.Preparation prep = new ReagentProfile.Preparation(mode, durationTicks, endLo, endHi, pressureLimit, overwork);
        WorkshopProfile.Preparation work = new WorkshopProfile.Preparation(
                mode, operations, durationTicks / 240.0, 0.05, usefulLo, usefulHi, endLo, endHi, overwork);
        return new ResolvedPrep(true, prep, work, cooling, sensitivity);
    }

    private static BrewProfile synthesizeBrewProfile(ResourceLocation id, ReactionFamilyDefinition family) {
        Signature sig = Signature.values()[family.preset().signatureOrdinal()];
        double comfort = family.comfortableCirculation();
        double circLo = Math.max(0.05, Math.min(0.85, comfort - 0.14));
        double circHi = Math.max(circLo + 0.10, Math.min(0.95, comfort + 0.14));
        KettleSetup.Reaction infuse = new KettleSetup.Reaction(sig, family.idealLow(), family.idealHigh(), circLo, circHi, 0.0);
        int accent = family.accentColor() != null ? family.accentColor() : 0xFFFFFF;
        return new BrewProfile(id, infuse, null, null,
                List.of(com.otectus.immersivebrewing.minigame.brewing.Disturbance.Kind.values()),
                1.0, accent, "steam");
    }

    @Nullable
    private static Double parseDouble(String raw, double min, double max, String context, List<String> errors) {
        try {
            double v = Double.parseDouble(raw);
            if (!Double.isFinite(v) || v < min || v > max) {
                errors.add(context + ": " + raw + " is outside " + min + ".." + max);
                return null;
            }
            return v;
        } catch (NumberFormatException e) {
            errors.add(context + ": expected a number, got '" + raw + "'");
            return null;
        }
    }

    @Nullable
    private static Integer parseInt(String raw, int min, int max, String context, List<String> errors) {
        try {
            int v = Integer.parseInt(raw);
            if (v < min || v > max) {
                errors.add(context + ": " + raw + " is outside " + min + ".." + max);
                return null;
            }
            return v;
        } catch (NumberFormatException e) {
            errors.add(context + ": expected a whole number, got '" + raw + "'");
            return null;
        }
    }

    private ConfigReagentMappings() {}
}
