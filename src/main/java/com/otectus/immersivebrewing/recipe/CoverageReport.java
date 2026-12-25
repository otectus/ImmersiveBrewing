package com.otectus.immersivebrewing.recipe;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.api.BrewingAdapter;
import com.otectus.immersivebrewing.config.ServerConfig;
import com.otectus.immersivebrewing.data.BrewingDataLoader;
import com.otectus.immersivebrewing.data.BrewingDefinitions;
import com.otectus.immersivebrewing.event.CommonEvents;
import com.otectus.immersivebrewing.integration.PotionMods;
import com.otectus.immersivebrewing.potion.PotionContentsService;
import com.otectus.immersivebrewing.recipe.adapter.AdapterRegistry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;

import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The compatibility and coverage report (spec 25.3): every infusion recipe as supported, metadata-only, excluded or
 * unsupported with its reason; every discovered transformation no plan covers as opaque/query-only; adapters with their
 * versions; the active data generation and its problems; and the exact mod versions loaded. Bounded in size; contains
 * no labels and no item NBT beyond potion ids.
 */
public final class CoverageReport {
    public static final int MAX_LINES = 4000;

    public static List<String> build(MinecraftServer server) {
        List<String> out = new ArrayList<>();
        PlanIndex plans = PlanIndex.get(server.getRecipeManager());
        BrewingDefinitions defs = BrewingDefinitions.server();
        out.add("Immersive Brewing coverage report");
        out.add("Generated " + ZonedDateTime.now(ZoneOffset.UTC).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME));
        out.add("Mode: " + ServerConfig.brewingMode() + (ServerConfig.get(ServerConfig.REPLACE_MODIFIERS) ? " (modifiers too)" : ""));
        out.add("Tipped-arrow override active: " + CommonEvents.tippedArrowOverrideActive());
        out.add("");
        out.add("Loaded mods:");
        ModList.get().getMods().stream().sorted(java.util.Comparator.comparing(m -> m.getModId()))
                .forEach(m -> out.add("  " + m.getModId() + " " + m.getVersion()));
        out.add("");
        out.add("Adapters:");
        for (BrewingAdapter a : AdapterRegistry.all()) {
            out.add("  " + a.id() + " v" + a.version() + " priority " + a.priority() + (defs.exclusions().excludesAdapter(a.id()) ? " (excluded)" : ""));
        }
        out.add("");
        BrewingDataLoader.Report data = BrewingDataLoader.lastReport();
        out.add("Brewing data generation " + defs.generation() + ": " + defs.reagentProfiles().size() + " reagent profiles, "
                + defs.brewProfiles().size() + " brew profiles, " + defs.effectPolicies().size() + " effect policies, "
                + defs.reactionFamilies().size() + " reaction families, "
                + com.otectus.immersivebrewing.data.KettleOutputs.all().size() + " kettle outputs"
                + (data.keptPrevious() ? " (the last reload was invalid; previous generation kept)" : ""));
        for (var ko : com.otectus.immersivebrewing.data.KettleOutputs.all()) {
            out.add("  kettle output " + ko.id() + ": " + BuiltInRegistries.ITEM.getKey(ko.input().item())
                    + " -> " + BuiltInRegistries.ITEM.getKey(ko.resultItem())
                    + " (" + ko.qualityMode().name().toLowerCase(Locale.ROOT)
                    + (ko.remainderItem() != null ? ", remainder " + ko.remainderCount() + "x " + BuiltInRegistries.ITEM.getKey(ko.remainderItem()) : "")
                    + ")");
        }
        for (var entry : defs.reactionFamilies().entrySet()) {
            var fam = entry.getValue();
            if (!fam.isUnmodifiedBuiltIn()) {
                out.add("  reaction family " + entry.getKey() + ": preset " + fam.preset().serialized()
                        + ", posture " + fam.posture() + ", name \"" + fam.titleFallback() + "\"");
            }
        }
        data.errors().forEach(e -> out.add("  error: " + e));
        data.warnings().forEach(w -> out.add("  warning: " + w));
        var workshop = com.otectus.immersivebrewing.workshop.WorkshopProfiles.all();
        out.add("Workshop profiles: " + workshop.size() + " active ("
                + workshop.stream().filter(w -> w.kind() == com.otectus.immersivebrewing.workshop.WorkshopProfile.Kind.PREPARATION).count() + " preparation, "
                + workshop.stream().filter(w -> w.kind() == com.otectus.immersivebrewing.workshop.WorkshopProfile.Kind.BREWING).count() + " brewing, "
                + workshop.stream().filter(w -> w.kind() == com.otectus.immersivebrewing.workshop.WorkshopProfile.Kind.DISTILLATION).count()
                + " distillation); reagent and brew profiles without one use the translated fallback");
        for (var brew : defs.brewProfiles().keySet()) {
            var resolved = com.otectus.immersivebrewing.workshop.WorkshopProfiles.brewing(brew, defs);
            out.add("  brewing " + brew + ": " + resolved.value().familyId()
                    + (resolved.value().familyDef().isUnmodifiedBuiltIn() ? "" : " (\"" + resolved.value().familyDef().titleFallback() + "\")")
                    + " via " + resolved.source() + (resolved.fallback() ? " (fallback)" : ""));
        }
        out.add("");
        Map<PlanIndex.Status, Integer> counts = new EnumMap<>(PlanIndex.Status.class);
        for (PlanIndex.Entry e : plans.report()) counts.merge(e.status(), 1, Integer::sum);
        out.add("Infusion recipes: " + counts);
        out.addAll(plans.catalogDiagnostics());
        for (PlanIndex.Entry e : plans.report()) {
            if (e.status() == PlanIndex.Status.SUPPORTED && e.warnings().isEmpty()) continue;
            out.add("  " + e.status().name().toLowerCase(Locale.ROOT) + " " + e.recipe() + ": " + e.reason().replace('|', ' ')
                    + (e.warnings().isEmpty() ? "" : " " + e.warnings()));
            if (out.size() > MAX_LINES) break;
        }
        out.add("");
        out.add("Optional potion mods (packaged data under compat/, origin-aware filtering; "
                + PotionMods.ALL_IDS.size() + " integrations):");
        out.add("  enableBuiltInCompat=" + ServerConfig.enableBuiltInCompat()
                + ", disabledCompatMods=" + ServerConfig.disabledCompatMods()
                + ", packaged entries=" + PotionMods.totalPackagedCount());
        BrewingDataLoader.Provenance provenance = BrewingDataLoader.activeProvenance();
        for (String mod : PotionMods.ALL_IDS) {
            var container = ModList.get().getModContainerById(mod);
            if (container.isEmpty()) {
                out.add("  " + mod + ": not installed (missing dependency)");
                continue;
            }
            boolean enabled = ServerConfig.isCompatEnabled(mod);
            String prefix = PotionMods.prefix(mod);
            Map<PlanIndex.Status, Integer> own = new EnumMap<>(PlanIndex.Status.class);
            int userOverrides = 0;
            int missingSharedDeps = 0;
            for (var e : PotionMods.allPackaged(PotionMods.Kind.RECIPES).entrySet()) {
                if (!e.getValue().owner().equals(mod) && !e.getValue().requiredMods().contains(mod)) continue;
                if (provenance.isOverridden(PotionMods.Kind.RECIPES, e.getKey())) userOverrides++;
                for (String req : e.getValue().requiredMods()) {
                    if (!PotionMods.loaded(req)) {
                        missingSharedDeps++;
                        break;
                    }
                }
            }
            for (PlanIndex.Entry e : plans.report()) {
                if (e.recipe().getNamespace().equals(ImmersiveBrewing.MOD_ID) && e.recipe().getPath().startsWith(prefix)) {
                    own.merge(e.status(), 1, Integer::sum);
                }
            }
            long profiles = defs.reagentProfiles().stream().filter(p -> p.id().getPath().startsWith(prefix)).count();
            boolean policy = defs.effectPolicies().stream().anyMatch(p -> p.id().getPath().equals("compat/" + mod));
            if (!enabled) {
                out.add("  " + mod + " " + container.get().getModInfo().getVersion()
                        + ": disabled in server config (packaged routes suppressed; user overrides=" + userOverrides
                        + "; independent contextual Forge queries remain separate)");
                continue;
            }
            out.add("  " + mod + " " + container.get().getModInfo().getVersion()
                    + ": installed, plans " + own + ", " + profiles + " reagent profiles, effect policy "
                    + (policy ? "active" : "missing")
                    + (userOverrides > 0 ? ", user overrides=" + userOverrides : "")
                    + (missingSharedDeps > 0 ? ", shared-dependency skipped=" + missingSharedDeps : ""));
        }
        if (!data.errors().isEmpty()) {
            out.add("Invalid definitions/mappings (" + data.errors().size() + "): see error lines above");
        }
        DiscoveryIndex discovery = DiscoveryIndex.get(server.getRecipeManager());
        out.add("");
        out.add("Discovery (contextual Forge registry queries, distinct from packaged plans): " + discovery.queries() + " queries" + (discovery.truncated() ? " (budget reached)" : "") + ", "
                + discovery.found().size() + " transformations, " + discovery.uncovered() + " not covered by a packaged/authored plan, "
                + discovery.excluded() + " excluded by data, " + discovery.loose() + " loose (not offered)");
        out.add("Unresolved contextual steps: " + discovery.uncovered() + "; omitted discovery pairs: " + (discovery.truncated() ? "unknown (budget reached)" : "0 in enumerated search")
                + "; arbitrary handlers may remain non-enumerable");
        for (DiscoveryIndex.Found f : discovery.found()) {
            if (f.covered() || f.excluded() || f.loose()) continue;
            out.add("  opaque/query-only: " + describe(f.input()) + " + " + BuiltInRegistries.ITEM.getKey(f.ingredient()) + " -> " + describe(f.output())
                    + (f.finite() ? " (finite Forge recipe)" : ""));
            if (out.size() > MAX_LINES) {
                out.add("  ... truncated");
                break;
            }
        }
        out.add("");
        out.add("Replacement-mode coverage pairs: " + CoverageIndex.server().size());
        return out;
    }

    static String describe(ItemStack stack) {
        String item = String.valueOf(BuiltInRegistries.ITEM.getKey(stack.getItem()));
        String potion = String.valueOf(PotionContentsService.potionKey(stack));
        return item + "[" + potion + "]";
    }

    private CoverageReport() {}
}
