package com.otectus.immersivebrewing.data;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.blockentity.StationBlockEntity;
import com.otectus.immersivebrewing.config.EffectivePolicy;
import com.otectus.immersivebrewing.config.ServerConfig;
import com.otectus.immersivebrewing.event.CommonEvents;
import com.otectus.immersivebrewing.integration.PotionMods;
import com.otectus.immersivebrewing.network.ModNetwork;
import com.otectus.immersivebrewing.network.SyncCodec;
import com.otectus.immersivebrewing.potion.EffectPolicies;
import com.otectus.immersivebrewing.recipe.CatalogSearch;
import com.otectus.immersivebrewing.recipe.DiscoveryIndex;
import com.otectus.immersivebrewing.recipe.PlanIndex;
import com.otectus.immersivebrewing.workshop.ReactionFamilyDefinition;
import com.otectus.immersivebrewing.workshop.WorkshopProfile;
import com.otectus.immersivebrewing.workshop.WorkshopProfiles;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.tags.TagKey;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraftforge.common.crafting.CraftingHelper;
import net.minecraftforge.common.crafting.conditions.ICondition;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.resource.DelegatingPackResources;
import net.minecraftforge.server.ServerLifecycleHooks;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Predicate;

/**
 * Loads {@code data/<ns>/immersive_brewing/{reaction_families,reagent_profiles,brew_profiles,effect_policies,exclusions,workshop_profiles}},
 * captures resource-pack provenance for packaged compat definitions and recipes, validates candidates as a whole,
 * preflights wire encoding, and activates definitions, effective policy, and plan coverage atomically (spec 16.6, 1.5.0 §4.5–4.6).
 */
public final class BrewingDataLoader extends SimplePreparableReloadListener<BrewingDataLoader.Candidate> {
    public static final int MAX_DEFINITIONS = 2048;
    private static final Gson GSON = new Gson();
    private static final String ROOT = "immersive_brewing/";
    private static final AtomicInteger GENERATIONS = new AtomicInteger();
    private static final AtomicLong SYNC_EPOCHS = new AtomicLong();

    private static volatile Report lastReport = new Report(0, List.of(), List.of(), false);
    @Nullable
    private static volatile BaseDataset baseDataset;
    @Nullable
    private static volatile SyncCodec.SyncBundle committedBundle;
    private static volatile boolean hasCommittedEffective;
    private static volatile int lastConfigSignature;
    private static volatile boolean hasLastConfigSignature;

    private final ICondition.IContext conditions;

    /** The outcome of the last reload, for the log and {@code /immersivebrewing report}. */
    public record Report(int generation, List<String> errors, List<String> warnings, boolean keptPrevious) {}

    /** Provenance captured during {@code prepare} for shipped compat definitions and recipes. */
    public record Provenance(
            Map<PotionMods.Kind, Set<ResourceLocation>> packaged,
            Map<PotionMods.Kind, Set<ResourceLocation>> overridden) {
        public static final Provenance EMPTY = createEmpty();

        private static Provenance createEmpty() {
            Map<PotionMods.Kind, Set<ResourceLocation>> p = new EnumMap<>(PotionMods.Kind.class);
            Map<PotionMods.Kind, Set<ResourceLocation>> o = new EnumMap<>(PotionMods.Kind.class);
            for (PotionMods.Kind k : PotionMods.Kind.values()) {
                p.put(k, Set.of());
                o.put(k, Set.of());
            }
            return new Provenance(Collections.unmodifiableMap(p), Collections.unmodifiableMap(o));
        }

        public boolean isPackaged(PotionMods.Kind kind, ResourceLocation id) {
            return packaged.getOrDefault(kind, Set.of()).contains(id);
        }

        public boolean isOverridden(PotionMods.Kind kind, ResourceLocation id) {
            return overridden.getOrDefault(kind, Set.of()).contains(id);
        }
    }

    /** Parsed files of one reload, before validation. */
    public record Candidate(
            List<ReagentProfile> reagents,
            Map<ResourceLocation, BrewProfile> brews,
            List<EffectPolicyDefinition> policies,
            Exclusions exclusions,
            List<WorkshopProfile> workshop,
            Map<ResourceLocation, ReactionFamilyDefinition> families,
            List<KettleOutputDefinition.RawSpec> kettleOutputs,
            Provenance provenance,
            List<String> errors,
            List<String> warnings) {
        public Candidate(
                List<ReagentProfile> reagents,
                Map<ResourceLocation, BrewProfile> brews,
                List<EffectPolicyDefinition> policies,
                Exclusions exclusions,
                List<WorkshopProfile> workshop,
                Map<ResourceLocation, ReactionFamilyDefinition> families,
                Provenance provenance,
                List<String> errors,
                List<String> warnings) {
            this(reagents, brews, policies, exclusions, workshop, families, List.of(), provenance, errors, warnings);
        }

        public Candidate(
                List<ReagentProfile> reagents,
                Map<ResourceLocation, BrewProfile> brews,
                List<EffectPolicyDefinition> policies,
                Exclusions exclusions,
                List<WorkshopProfile> workshop,
                Map<ResourceLocation, ReactionFamilyDefinition> families,
                List<String> errors,
                List<String> warnings) {
            this(reagents, brews, policies, exclusions, workshop, families, List.of(), Provenance.EMPTY, errors, warnings);
        }
    }

    private record BaseDataset(
            List<ReagentProfile> reagents,
            Map<ResourceLocation, BrewProfile> brews,
            List<EffectPolicyDefinition> policies,
            Exclusions exclusions,
            List<WorkshopProfile> workshop,
            Map<ResourceLocation, ReactionFamilyDefinition> families,
            List<KettleOutputDefinition> kettleOutputs,
            Provenance provenance,
            List<String> errors,
            List<String> warnings) {}

    public BrewingDataLoader(ICondition.IContext conditions) {
        this.conditions = conditions;
    }

    public static Report lastReport() {
        return lastReport;
    }

    public static Provenance activeProvenance() {
        BaseDataset base = baseDataset;
        return base != null ? base.provenance() : Provenance.EMPTY;
    }

    /**
     * Whether a recipe ID is from the packaged built-in compat resources (true) rather than a user-pack override or
     * unrelated mod/user recipe (false).
     */
    public static boolean isRecipePackaged(ResourceLocation id) {
        BaseDataset base = baseDataset;
        if (base == null) {
            return PotionMods.packagedEntry(PotionMods.Kind.RECIPES, id) != null;
        }
        return base.provenance().isPackaged(PotionMods.Kind.RECIPES, id);
    }

    public static boolean isRecipeOverridden(ResourceLocation id) {
        BaseDataset base = baseDataset;
        return base != null && base.provenance().isOverridden(PotionMods.Kind.RECIPES, id);
    }

    /** Checks whether a recipe is allowed under current server compat switches + origin provenance. */
    public static boolean isServerRecipeAllowed(ResourceLocation recipeId) {
        PotionMods.CompatEntry entry = PotionMods.packagedEntry(PotionMods.Kind.RECIPES, recipeId);
        if (entry == null) return true;
        boolean packaged = isRecipePackaged(recipeId);
        return PotionMods.isPackagedAllowed(
                PotionMods.Kind.RECIPES, recipeId, packaged,
                ServerConfig.enableBuiltInCompat(), ServerConfig.disabledCompatMods(), PotionMods::loaded);
    }

    /** Reason a recipe was denied by server compat switches, or null when allowed. */
    @Nullable
    public static String serverRecipeDenialReason(ResourceLocation recipeId) {
        PotionMods.CompatEntry entry = PotionMods.packagedEntry(PotionMods.Kind.RECIPES, recipeId);
        if (entry == null) return null;
        boolean packaged = isRecipePackaged(recipeId);
        return PotionMods.denialReason(
                PotionMods.Kind.RECIPES, recipeId, packaged,
                ServerConfig.enableBuiltInCompat(), ServerConfig.disabledCompatMods(), PotionMods::loaded);
    }

    @Override
    protected Candidate prepare(ResourceManager manager, ProfilerFiller profiler) {
        List<String> errors = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        List<ReagentProfile> reagents = new ArrayList<>();
        Map<ResourceLocation, BrewProfile> brews = new LinkedHashMap<>();
        List<EffectPolicyDefinition> policies = new ArrayList<>();
        Exclusions[] exclusions = {Exclusions.NONE};
        Map<ResourceLocation, ReactionFamilyDefinition> families = new LinkedHashMap<>(ReactionFamilyDefinition.builtIns());
        List<WorkshopProfile> workshop = new ArrayList<>();
        List<KettleOutputDefinition.RawSpec> kettleOutputs = new ArrayList<>();

        Map<PotionMods.Kind, Set<ResourceLocation>> packaged = new EnumMap<>(PotionMods.Kind.class);
        Map<PotionMods.Kind, Set<ResourceLocation>> overridden = new EnumMap<>(PotionMods.Kind.class);
        for (PotionMods.Kind k : PotionMods.Kind.values()) {
            packaged.put(k, new LinkedHashSet<>());
            overridden.put(k, new LinkedHashSet<>());
        }

        read(manager, "reaction_families", PotionMods.Kind.REACTION_FAMILIES, errors, warnings, conditions, packaged, overridden,
                (id, json, w) -> families.put(id, ReactionFamilyDefinition.parse(id, json, w)));
        read(manager, "reagent_profiles", PotionMods.Kind.REAGENT_PROFILES, errors, warnings, conditions, packaged, overridden,
                (id, json, w) -> reagents.add(ReagentProfile.parse(id, json, w)));
        read(manager, "brew_profiles", PotionMods.Kind.BREW_PROFILES, errors, warnings, conditions, packaged, overridden,
                (id, json, w) -> brews.put(id, BrewProfile.parse(id, json, w)));
        read(manager, "effect_policies", PotionMods.Kind.EFFECT_POLICIES, errors, warnings, conditions, packaged, overridden,
                (id, json, w) -> policies.add(EffectPolicyDefinition.parse(id, json, w)));
        read(manager, "exclusions", null, errors, warnings, conditions, packaged, overridden,
                (id, json, w) -> exclusions[0] = exclusions[0].merge(Exclusions.parse(json, w)));
        read(manager, "workshop_profiles", PotionMods.Kind.WORKSHOP_PROFILES, errors, warnings, conditions, packaged, overridden,
                (id, json, w) -> workshop.add(WorkshopProfile.parse(id, json, w)));
        read(manager, "kettle_outputs", null, errors, warnings, conditions, packaged, overridden,
                (id, json, w) -> kettleOutputs.add(KettleOutputDefinition.parseRaw(id, json, w)));

        // Capture winning resource-pack provenance for every known shipped compat recipe.
        scanRecipeProvenance(manager, packaged.get(PotionMods.Kind.RECIPES), overridden.get(PotionMods.Kind.RECIPES));

        Map<PotionMods.Kind, Set<ResourceLocation>> frozenPackaged = new EnumMap<>(PotionMods.Kind.class);
        Map<PotionMods.Kind, Set<ResourceLocation>> frozenOverridden = new EnumMap<>(PotionMods.Kind.class);
        for (PotionMods.Kind k : PotionMods.Kind.values()) {
            frozenPackaged.put(k, Set.copyOf(packaged.get(k)));
            frozenOverridden.put(k, Set.copyOf(overridden.get(k)));
        }
        Provenance prov = new Provenance(Collections.unmodifiableMap(frozenPackaged), Collections.unmodifiableMap(frozenOverridden));
        return new Candidate(reagents, brews, policies, exclusions[0], workshop, families, kettleOutputs, prov, errors, warnings);
    }

    private static void scanRecipeProvenance(
            ResourceManager manager,
            Set<ResourceLocation> packagedRecipes,
            Set<ResourceLocation> overriddenRecipes) {
        for (Map.Entry<ResourceLocation, PotionMods.CompatEntry> entry : PotionMods.allPackaged(PotionMods.Kind.RECIPES).entrySet()) {
            ResourceLocation recipeId = entry.getKey();
            ResourceLocation fileLoc = new ResourceLocation(recipeId.getNamespace(), "recipes/" + recipeId.getPath() + ".json");
            Optional<Resource> resOpt = manager.getResource(fileLoc);
            if (resOpt.isEmpty()) continue;
            Resource res = resOpt.get();
            try (InputStream in = res.open()) {
                byte[] bytes = in.readAllBytes();
                String sha = sha256Hex(bytes);
                if (isPackagedModResource(res, fileLoc, sha, entry.getValue())) {
                    packagedRecipes.add(recipeId);
                } else {
                    overriddenRecipes.add(recipeId);
                }
            } catch (IOException ignored) {
                // Leave unclassified if unreadable; RecipeManager reports the IO problem.
            }
        }
    }

    private interface Parser {
        void parse(ResourceLocation id, JsonObject json, List<String> warnings);
    }

    private static void read(
            ResourceManager manager,
            String dirName,
            @Nullable PotionMods.Kind kind,
            List<String> errors,
            List<String> warnings,
            ICondition.IContext conditions,
            Map<PotionMods.Kind, Set<ResourceLocation>> packaged,
            Map<PotionMods.Kind, Set<ResourceLocation>> overridden,
            Parser parser) {
        String dir = ROOT + dirName;
        Map<ResourceLocation, Resource> files = manager.listResources(dir, loc -> loc.getPath().endsWith(".json"));
        int count = 0;
        for (Map.Entry<ResourceLocation, Resource> entry : files.entrySet()) {
            ResourceLocation file = entry.getKey();
            String path = file.getPath();
            ResourceLocation id = new ResourceLocation(file.getNamespace(), path.substring(dir.length() + 1, path.length() - ".json".length()));
            if (++count > MAX_DEFINITIONS) {
                errors.add(dirName + ": more than " + MAX_DEFINITIONS + " files; rejecting reload");
                break;
            }
            List<String> fileWarnings = new ArrayList<>();
            Resource resource = entry.getValue();
            try (InputStream rawStream = resource.open()) {
                byte[] bytes = rawStream.readAllBytes();
                PotionMods.CompatEntry compatEntry = kind != null ? PotionMods.packagedEntry(kind, id) : null;
                boolean isPackaged = false;
                if (compatEntry != null) {
                    String sha = sha256Hex(bytes);
                    isPackaged = isPackagedModResource(resource, file, sha, compatEntry);
                }
                JsonObject json = Json.object(
                        GSON.fromJson(new InputStreamReader(new java.io.ByteArrayInputStream(bytes), StandardCharsets.UTF_8), JsonElement.class),
                        "root");
                if (json.has("conditions")) {
                    if (!CraftingHelper.processConditions(json, "conditions", conditions)) continue;
                    json.remove("conditions");
                }
                parser.parse(id, json, fileWarnings);
                if (compatEntry != null) {
                    if (isPackaged) packaged.get(kind).add(id);
                    else overridden.get(kind).add(id);
                }
            } catch (JsonParseException | IllegalArgumentException | IllegalStateException e) {
                errors.add(dirName + " " + id + ": " + e.getMessage());
            } catch (Exception e) {
                errors.add(dirName + " " + id + ": unreadable (" + e.getClass().getSimpleName() + ": " + e.getMessage() + ")");
            }
            for (String w : fileWarnings) warnings.add(dirName + " " + id + ": " + w);
        }
    }

    /**
     * Verifies whether a winning {@link Resource} originates unmodified from this mod's packaged resources (including
     * when merged inside Forge's combined {@code mod_resources} delegating pack). Any user datapack or modified content
     * returns {@code false} and therefore bypasses packaged compat switches.
     */
    static boolean isPackagedModResource(
            Resource resource,
            ResourceLocation fileLoc,
            String sha256,
            PotionMods.CompatEntry entry) {
        PackResources source = resource.source();
        String packId = resource.sourcePackId();
        boolean contentMatches = entry.sha256().isEmpty() || entry.sha256().equalsIgnoreCase(sha256);
        if (!contentMatches) {
            return false;
        }
        if (source instanceof DelegatingPackResources delegating) {
            boolean ownModHasIt = false;
            boolean otherModHasIt = false;
            var children = delegating.getChildren();
            if (children != null) {
                for (PackResources child : children) {
                    if (child.getResource(PackType.SERVER_DATA, fileLoc) != null) {
                        if (isOwnModPack(child, child.packId())) ownModHasIt = true;
                        else otherModHasIt = true;
                    }
                }
            }
            // If only our mod pack provides this file with matching shipped SHA-256, it is packaged.
            // If another mod also supplies the same path in mod_resources, treat as external override if not purely ours.
            return ownModHasIt && !otherModHasIt;
        }
        return isOwnModPack(source, packId);
    }

    private static boolean isOwnModPack(@Nullable PackResources pack, @Nullable String packId) {
        if (net.minecraftforge.fml.ModList.get() != null) {
            var ownPack = net.minecraftforge.resource.ResourcePackLoader.getPackFor(ImmersiveBrewing.MOD_ID).orElse(null);
            if (ownPack != null) {
                if (pack != null && (pack == ownPack || ownPack.packId().equals(pack.packId()))) return true;
                if (packId != null && ownPack.packId().equals(packId)) return true;
            }
            var modFile = net.minecraftforge.fml.ModList.get().getModFileById(ImmersiveBrewing.MOD_ID);
            if (modFile != null) {
                String fileName = modFile.getFile().getFileName();
                if (fileName != null && (fileName.equals(packId) || (pack != null && fileName.equals(pack.packId())))) {
                    return true;
                }
            }
        }
        if (packId == null) return false;
        return packId.equals("mod:" + ImmersiveBrewing.MOD_ID)
                || packId.equals(ImmersiveBrewing.MOD_ID);
    }

    private static String sha256Hex(byte[] bytes) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    @Override
    protected void apply(Candidate candidate, ResourceManager manager, ProfilerFiller profiler) {
        List<String> errors = new ArrayList<>(candidate.errors());
        List<String> warnings = new ArrayList<>(candidate.warnings());

        List<ReagentProfile> reagents = new ArrayList<>();
        for (ReagentProfile p : candidate.reagents()) {
            boolean missing = false;
            for (var item : p.selector().ids()) {
                if (!ForgeRegistries.ITEMS.containsKey(item)) {
                    errors.add("data/" + p.id().getNamespace() + "/immersive_brewing/reagent_profiles/" + p.id().getPath()
                            + ".json: selector.items: unknown registry id " + item);
                    missing = true;
                }
            }
            if (missing) continue;
            ResourceLocation ref = p.reaction().profile();
            if (ref != null && !candidate.brews().containsKey(ref)) {
                errors.add("reagent_profiles " + p.id() + ": reaction.profile: unknown brew profile " + ref);
                continue;
            }
            reagents.add(p);
        }

        List<EffectPolicyDefinition> policies = new ArrayList<>();
        for (EffectPolicyDefinition p : candidate.policies()) {
            boolean missing = false;
            for (var effect : p.selector().ids()) {
                if (!ForgeRegistries.MOB_EFFECTS.containsKey(effect)) {
                    errors.add("data/" + p.id().getNamespace() + "/immersive_brewing/effect_policies/" + p.id().getPath()
                            + ".json: effects: unknown registry id " + effect);
                    missing = true;
                }
            }
            if (missing) continue;
            if (candidate.exclusions().effectPolicies().contains(p.id())) {
                warnings.add("effect_policies " + p.id() + ": excluded by an exclusions file");
                continue;
            }
            policies.add(p);
        }

        List<WorkshopProfile> workshop = new ArrayList<>();
        Set<ResourceLocation> reagentIds = new HashSet<>();
        for (ReagentProfile r : reagents) reagentIds.add(r.id());
        for (var w : candidate.workshop()) {
            String file = "data/" + w.id().getNamespace() + "/immersive_brewing/workshop_profiles/" + w.id().getPath() + ".json";
            boolean bad = false;
            for (var item : w.selector().ids()) {
                if (!ForgeRegistries.ITEMS.containsKey(item)) {
                    errors.add(file + ": selector.items: unknown registry id " + item);
                    bad = true;
                }
            }
            if (w.sourceProfile() != null && !reagentIds.contains(w.sourceProfile())) {
                errors.add(file + ": source_profile: unknown reagent profile " + w.sourceProfile());
                bad = true;
            }
            if (w.kind() == WorkshopProfile.Kind.BREWING) {
                if (!candidate.brews().containsKey(w.target())) {
                    errors.add(file + ": target: unknown brew profile " + w.target());
                    bad = true;
                }
                if (w.brewing() != null) {
                    ReactionFamilyDefinition fam = candidate.families().get(w.brewing().familyId());
                    if (fam == null) {
                        errors.add(file + ": reaction: unknown reaction family " + w.brewing().familyId());
                        bad = true;
                    } else if (w.brewing().explicitWorkable() != null && w.brewing().explicitIdeal() == null) {
                        double[] workable = w.brewing().explicitWorkable();
                        if (workable[0] > fam.idealLow() || workable[1] < fam.idealHigh()) {
                            errors.add(file + ": temperature.workable: must contain family " + fam.id()
                                    + " ideal band [" + fam.idealLow() + ", " + fam.idealHigh() + "]");
                            bad = true;
                        }
                    }
                }
            }
            if (!bad) workshop.add(w);
        }

        BrewingDefinitions previous = BrewingDefinitions.server();
        record SelectorKey(Selector selector, int priority) {}
        Map<SelectorKey, ResourceLocation> selectors = new HashMap<>();
        for (var profile : reagents) {
            ResourceLocation first = selectors.putIfAbsent(new SelectorKey(profile.selector(), profile.priority()), profile.id());
            if (first != null) {
                warnings.add("data/" + profile.id().getNamespace() + "/immersive_brewing/reagent_profiles/"
                        + profile.id().getPath() + ".json: selector and priority conflict with " + first + "; lowest id wins");
            }
        }

        List<KettleOutputDefinition> kettleOutputs = new ArrayList<>();
        for (KettleOutputDefinition.RawSpec raw : candidate.kettleOutputs()) {
            KettleOutputDefinition resolved = KettleOutputDefinition.resolve(raw, errors);
            if (resolved != null) {
                resolved.checkRuntimeWarnings(warnings);
                kettleOutputs.add(resolved);
            }
        }
        KettleOutputs.detectConflicts(kettleOutputs, warnings);

        boolean initial = previous.generation() == 0;
        if (!errors.isEmpty() && !initial) {
            lastReport = new Report(previous.generation(), List.copyOf(errors), List.copyOf(warnings), true);
            ImmersiveBrewing.LOGGER.error(
                    "Immersive Brewing: the reloaded brewing data has {} problem(s); keeping generation {} active",
                    errors.size(), previous.generation());
            errors.forEach(e -> ImmersiveBrewing.LOGGER.error("  {}", e));
            return;
        }

        BaseDataset candidateBase = new BaseDataset(
                List.copyOf(reagents),
                Collections.unmodifiableMap(new LinkedHashMap<>(candidate.brews())),
                List.copyOf(policies),
                candidate.exclusions(),
                List.copyOf(workshop),
                Collections.unmodifiableMap(new LinkedHashMap<>(candidate.families())),
                List.copyOf(kettleOutputs),
                candidate.provenance(),
                List.copyOf(errors),
                List.copyOf(warnings));
        baseDataset = candidateBase;
        activateEffective(candidateBase, ServerLifecycleHooks.getCurrentServer(), !initial, false);
    }

    /** Re-applies active server config filters and reagent mappings on top of the loaded datapack dataset. */
    public static synchronized boolean applyServerConfig() {
        return applyServerConfig(ServerLifecycleHooks.getCurrentServer(), hasCommittedEffective, false);
    }

    /**
     * Re-applies active server config on the owning server thread. When {@code skipNoOp} is true and the validated
     * server config signature has not changed since the last commit, returns {@code false} without bumping epochs.
     */
    public static synchronized boolean applyServerConfig(@Nullable MinecraftServer server, boolean liveReload, boolean skipNoOp) {
        BaseDataset base = baseDataset;
        if (base == null) return false;
        int sig = ServerConfig.fullConfigSignature();
        if (skipNoOp && hasLastConfigSignature && sig == lastConfigSignature && committedBundle != null) {
            return false;
        }
        return activateEffective(base, server, liveReload, false);
    }

    /**
     * Revalidates active definitions against the server's current {@link net.minecraft.world.item.crafting.RecipeManager}
     * (used after global {@code /reload} or when a failed datapack reload kept prior definitions while Forge reloaded recipes).
     */
    @Nullable
    public static synchronized SyncCodec.SyncBundle revalidateAfterDatapackSync(MinecraftServer server) {
        BaseDataset base = baseDataset;
        if (base == null) return ensureSyncBundle(server);
        Report prevReport = lastReport;
        if (prevReport.keptPrevious()) {
            // Prior definitions stayed active while Forge reloaded RecipeManager: rebuild PlanIndex + sync bundle cleanly.
            BrewingDefinitions defs = BrewingDefinitions.server();
            EffectivePolicy policy = EffectivePolicy.server();
            PlanIndex rebuilt = PlanIndex.buildCandidate(server.getRecipeManager(), defs, policy);
            long epoch = SYNC_EPOCHS.incrementAndGet();
            try {
                SyncCodec.SyncBundle bundle = SyncCodec.encode(
                        epoch, policy, defs, rebuilt.generation(), rebuilt.report(),
                        !CommonEvents.tippedArrowOverrideActive());
                EffectivePolicy.activateServer(epoch, policy);
                PlanIndex.activateServer(rebuilt);
                EffectPolicies.invalidate();
                DiscoveryIndex.invalidate();
                CatalogSearch.clear();
                StationBlockEntity.onPolicyOrDataReloaded(server);
                committedBundle = bundle;
                return bundle;
            } catch (RuntimeException e) {
                ImmersiveBrewing.LOGGER.error("Immersive Brewing: degraded datapack sync bundle failed preflight: {}", e.getMessage());
                return committedBundle;
            }
        }
        activateEffective(base, server, false, true);
        return committedBundle;
    }

    /** Returns the current pre-encoded sync bundle for {@code server}, building one once if none exists yet. */
    @Nullable
    public static synchronized SyncCodec.SyncBundle ensureSyncBundle(MinecraftServer server) {
        SyncCodec.SyncBundle current = committedBundle;
        BrewingDefinitions defs = BrewingDefinitions.server();
        PlanIndex activeIndex = PlanIndex.current();
        if (current != null && activeIndex != null
                && current.definitionGeneration() == defs.generation()
                && current.indexGeneration() == activeIndex.generation()) {
            return current;
        }
        if (server == null) return current;
        PlanIndex index = PlanIndex.get(server.getRecipeManager());
        long epoch = EffectivePolicy.serverEpoch();
        if (epoch <= 0L) epoch = SYNC_EPOCHS.incrementAndGet();
        EffectivePolicy policy = EffectivePolicy.server();
        try {
            SyncCodec.SyncBundle built = SyncCodec.encode(
                    epoch, policy, defs, index.generation(), index.report(),
                    !CommonEvents.tippedArrowOverrideActive());
            EffectivePolicy.activateServer(epoch, policy);
            committedBundle = built;
            return built;
        } catch (RuntimeException e) {
            ImmersiveBrewing.LOGGER.error("Immersive Brewing: failed to encode sync bundle: {}", e.getMessage());
            return current;
        }
    }

    private static boolean activateEffective(
            BaseDataset base,
            @Nullable MinecraftServer server,
            boolean liveReload,
            boolean forcePublish) {
        boolean enableBuiltIn = ServerConfig.enableBuiltInCompat();
        PotionMods.NormalizedDisabledMods disabledNorm = PotionMods.normalizeDisabledMods(ServerConfig.rawDisabledCompatMods());
        Set<String> disabledMods = disabledNorm.mods();
        boolean disabledListOverflow = ServerConfig.rawDisabledCompatMods().size() > ServerConfig.MAX_DISABLED_COMPAT_MODS;

        // 1. Filter base datasets using origin-aware provenance + multi-mod dependencies.
        List<ReagentProfile> effectiveReagents = new ArrayList<>();
        Map<ResourceLocation, ReagentProfile> disabledReagents = new LinkedHashMap<>();
        for (ReagentProfile r : base.reagents()) {
            boolean isPackaged = base.provenance().isPackaged(PotionMods.Kind.REAGENT_PROFILES, r.id());
            if (PotionMods.isPackagedAllowed(PotionMods.Kind.REAGENT_PROFILES, r.id(), isPackaged,
                    enableBuiltIn, disabledMods, PotionMods::loaded)) {
                effectiveReagents.add(r);
            } else {
                disabledReagents.put(r.id(), r);
            }
        }

        List<EffectPolicyDefinition> effectivePolicies = new ArrayList<>();
        for (EffectPolicyDefinition p : base.policies()) {
            boolean isPackaged = base.provenance().isPackaged(PotionMods.Kind.EFFECT_POLICIES, p.id());
            if (PotionMods.isPackagedAllowed(PotionMods.Kind.EFFECT_POLICIES, p.id(), isPackaged,
                    enableBuiltIn, disabledMods, PotionMods::loaded)) {
                effectivePolicies.add(p);
            }
        }

        List<WorkshopProfile> effectiveWorkshop = new ArrayList<>();
        for (WorkshopProfile w : base.workshop()) {
            boolean isPackaged = base.provenance().isPackaged(PotionMods.Kind.WORKSHOP_PROFILES, w.id());
            if (PotionMods.isPackagedAllowed(PotionMods.Kind.WORKSHOP_PROFILES, w.id(), isPackaged,
                    enableBuiltIn, disabledMods, PotionMods::loaded)) {
                effectiveWorkshop.add(w);
            }
        }

        Map<ResourceLocation, BrewProfile> effectiveBrews = new LinkedHashMap<>();
        for (Map.Entry<ResourceLocation, BrewProfile> entry : base.brews().entrySet()) {
            boolean isPackaged = base.provenance().isPackaged(PotionMods.Kind.BREW_PROFILES, entry.getKey());
            if (PotionMods.isPackagedAllowed(PotionMods.Kind.BREW_PROFILES, entry.getKey(), isPackaged,
                    enableBuiltIn, disabledMods, PotionMods::loaded)) {
                effectiveBrews.put(entry.getKey(), entry.getValue());
            }
        }

        Map<ResourceLocation, ReactionFamilyDefinition> effectiveFamilies = new LinkedHashMap<>(ReactionFamilyDefinition.builtIns());
        for (Map.Entry<ResourceLocation, ReactionFamilyDefinition> entry : base.families().entrySet()) {
            boolean isPackaged = base.provenance().isPackaged(PotionMods.Kind.REACTION_FAMILIES, entry.getKey());
            if (PotionMods.isPackagedAllowed(PotionMods.Kind.REACTION_FAMILIES, entry.getKey(), isPackaged,
                    enableBuiltIn, disabledMods, PotionMods::loaded)) {
                effectiveFamilies.put(entry.getKey(), entry.getValue());
            }
        }

        // Compute sorted denied packaged recipes for EffectivePolicy (clients never re-derive from path).
        List<EffectivePolicy.DeniedRecipe> deniedRecipes = new ArrayList<>();
        for (Map.Entry<ResourceLocation, PotionMods.CompatEntry> entry : PotionMods.allPackaged(PotionMods.Kind.RECIPES).entrySet()) {
            ResourceLocation recipeId = entry.getKey();
            PotionMods.CompatEntry meta = entry.getValue();
            if (meta.recipeType() == null) continue;
            boolean isPackaged = base.provenance().isPackaged(PotionMods.Kind.RECIPES, recipeId);
            if (!isPackaged) continue;
            // Only record denial when all required mods are loaded (so the recipe could exist in RecipeManager) OR disabled.
            boolean allLoaded = true;
            for (String req : meta.requiredMods()) {
                if (!PotionMods.loaded(req)) {
                    allLoaded = false;
                    break;
                }
            }
            if (!allLoaded) continue;
            if (!PotionMods.isPackagedAllowed(PotionMods.Kind.RECIPES, recipeId, true,
                    enableBuiltIn, disabledMods, PotionMods::loaded)) {
                deniedRecipes.add(new EffectivePolicy.DeniedRecipe(meta.recipeType(), recipeId));
            }
        }

        // 2. Compile operator reagent mappings strictly against the FILTERED active definitions.
        Predicate<ResourceLocation> isTagEmpty = null;
        if (server != null && ForgeRegistries.ITEMS.tags() != null) {
            isTagEmpty = tag -> {
                try {
                    return ForgeRegistries.ITEMS.tags().getTag(TagKey.create(Registries.ITEM, tag)).isEmpty();
                } catch (RuntimeException ignored) {
                    return false;
                }
            };
        }
        ConfigReagentMappings.Compiled cfg = ConfigReagentMappings.compile(
                ServerConfig.reagentMappings(),
                ForgeRegistries.ITEMS::containsKey,
                effectiveFamilies,
                effectiveReagents,
                effectiveWorkshop,
                disabledReagents,
                isTagEmpty);
        effectiveReagents.addAll(cfg.reagents());
        effectiveBrews.putAll(cfg.brews());
        effectiveWorkshop.addAll(cfg.workshop());

        List<String> configErrors = new ArrayList<>();
        configErrors.addAll(disabledNorm.errors());
        configErrors.addAll(cfg.errors());

        List<String> structuralErrors = new ArrayList<>();
        if (disabledListOverflow || cfg.structuralFailure()) {
            structuralErrors.addAll(configErrors);
        }
        if (effectiveReagents.size() > MAX_DEFINITIONS) {
            structuralErrors.add("reagent_profiles effective total (" + effectiveReagents.size() + ") exceeds " + MAX_DEFINITIONS);
        }
        if (effectiveBrews.size() > MAX_DEFINITIONS) {
            structuralErrors.add("brew_profiles effective total (" + effectiveBrews.size() + ") exceeds " + MAX_DEFINITIONS);
        }
        if (effectivePolicies.size() > MAX_DEFINITIONS) {
            structuralErrors.add("effect_policies effective total (" + effectivePolicies.size() + ") exceeds " + MAX_DEFINITIONS);
        }
        if (effectiveFamilies.size() > MAX_DEFINITIONS) {
            structuralErrors.add("reaction_families effective total (" + effectiveFamilies.size() + ") exceeds " + MAX_DEFINITIONS);
        }
        if (effectiveWorkshop.size() > MAX_DEFINITIONS) {
            structuralErrors.add("workshop_profiles effective total (" + effectiveWorkshop.size() + ") exceeds " + MAX_DEFINITIONS);
        }
        if (base.kettleOutputs().size() > MAX_DEFINITIONS) {
            structuralErrors.add("kettle_outputs effective total (" + base.kettleOutputs().size() + ") exceeds " + MAX_DEFINITIONS);
        }
        if (deniedRecipes.size() > EffectivePolicy.MAX_DENIED_RECIPES) {
            structuralErrors.add("denied compat recipes (" + deniedRecipes.size() + ") exceeds " + EffectivePolicy.MAX_DENIED_RECIPES);
        }

        List<String> allErrors = new ArrayList<>(base.errors());
        allErrors.addAll(configErrors);
        for (String se : structuralErrors) {
            if (!allErrors.contains(se)) allErrors.add(se);
        }
        List<String> allWarnings = new ArrayList<>(base.warnings());
        allWarnings.addAll(disabledNorm.warnings());
        allWarnings.addAll(cfg.warnings());

        // 3. Enforce structural rejection and rejectInvalidReload on live edits.
        if (!structuralErrors.isEmpty()) {
            if (hasCommittedEffective) {
                lastReport = new Report(BrewingDefinitions.server().generation(), List.copyOf(allErrors), List.copyOf(allWarnings), true);
                ImmersiveBrewing.LOGGER.error("Immersive Brewing: rejecting reload due to {} structural/cap violation(s); keeping generation {} active",
                        structuralErrors.size(), BrewingDefinitions.server().generation());
                structuralErrors.forEach(e -> ImmersiveBrewing.LOGGER.error("  {}", e));
                return false;
            }
            ImmersiveBrewing.LOGGER.error("Immersive Brewing: initial dataset exceeded structural caps ({}); refusing overflow entries",
                    structuralErrors);
            lastReport = new Report(BrewingDefinitions.server().generation(), List.copyOf(allErrors), List.copyOf(allWarnings), true);
            return false;
        }

        if (liveReload && hasCommittedEffective && ServerConfig.rejectInvalidReload() && !configErrors.isEmpty()) {
            lastReport = new Report(BrewingDefinitions.server().generation(), List.copyOf(allErrors), List.copyOf(allWarnings), true);
            ImmersiveBrewing.LOGGER.error(
                    "Immersive Brewing: rejecting live server config edit with {} error(s) (rejectInvalidReload=true); keeping generation {} active",
                    configErrors.size(), BrewingDefinitions.server().generation());
            configErrors.forEach(e -> ImmersiveBrewing.LOGGER.error("  {}", e));
            return false;
        }

        // 4. Build candidate EffectivePolicy, BrewingDefinitions, PlanIndex, and preflight wire encoding BEFORE mutation.
        int candidateGen = GENERATIONS.incrementAndGet();
        long candidateEpoch = SYNC_EPOCHS.incrementAndGet();
        EffectivePolicy candidatePolicy;
        BrewingDefinitions candidateDefs;
        PlanIndex candidateIndex = null;
        SyncCodec.SyncBundle candidateBundle;
        List<KettleOutputDefinition> previousKettleOutputs = KettleOutputs.all();
        int previousKettleOutputsGen = KettleOutputs.generation();
        try {
            KettleOutputs.activate(candidateGen, base.kettleOutputs());
            candidatePolicy = EffectivePolicy.fromServerConfig(deniedRecipes);
            candidateDefs = new BrewingDefinitions(
                    candidateGen, effectiveReagents, effectiveBrews, effectivePolicies, base.exclusions(), effectiveFamilies);
            if (server != null) {
                candidateIndex = PlanIndex.buildCandidate(server.getRecipeManager(), candidateDefs, candidatePolicy);
                candidateBundle = SyncCodec.encode(
                        candidateEpoch, candidatePolicy, candidateDefs,
                        candidateIndex.generation(), candidateIndex.report(),
                        !CommonEvents.tippedArrowOverrideActive());
            } else {
                // Still preflight policy + definitions wire encoding even before MinecraftServer starts.
                candidateBundle = SyncCodec.encode(
                        candidateEpoch, candidatePolicy, candidateDefs, 0, List.of(), false);
            }
        } catch (RuntimeException e) {
            KettleOutputs.activate(previousKettleOutputsGen, previousKettleOutputs);
            allErrors.add("preflight serialization failed: " + e.getMessage());
            lastReport = new Report(BrewingDefinitions.server().generation(), List.copyOf(allErrors), List.copyOf(allWarnings), hasCommittedEffective);
            ImmersiveBrewing.LOGGER.error("Immersive Brewing: candidate dataset failed wire preflight; keeping prior state active", e);
            return false;
        }

        // 5. Atomic publication on the server thread.
        BrewingDefinitions.activateServer(candidateDefs);
        WorkshopProfiles.activate(candidateGen, effectiveWorkshop);
        KettleOutputs.activate(candidateGen, base.kettleOutputs());
        EffectivePolicy.activateServer(candidateEpoch, candidatePolicy);
        if (candidateIndex != null) {
            PlanIndex.activateServer(candidateIndex);
            committedBundle = candidateBundle;
        } else {
            PlanIndex.invalidate();
            committedBundle = null;
        }
        EffectPolicies.invalidate();
        DiscoveryIndex.invalidate();
        CatalogSearch.clear();
        if (server != null) {
            StationBlockEntity.onPolicyOrDataReloaded(server);
        }
        hasCommittedEffective = true;
        lastConfigSignature = ServerConfig.fullConfigSignature();
        hasLastConfigSignature = true;

        lastReport = new Report(candidateGen, List.copyOf(allErrors), List.copyOf(allWarnings), false);
        if (!allErrors.isEmpty()) {
            ImmersiveBrewing.LOGGER.error("Immersive Brewing: {} brewing definition issue(s) recorded", allErrors.size());
            allErrors.forEach(e -> ImmersiveBrewing.LOGGER.error("  {}", e));
        }
        allWarnings.forEach(w -> ImmersiveBrewing.LOGGER.warn("Immersive Brewing: {}", w));
        ImmersiveBrewing.LOGGER.info(
                "Immersive Brewing: brewing data generation {} (epoch {}) active ({} reaction families, {} reagent profiles [{} from serverconfig], {} brew profiles, {} effect policies, {} workshop profiles, {} denied compat recipes)",
                candidateGen, candidateEpoch, effectiveFamilies.size(), effectiveReagents.size(), cfg.reagents().size(),
                effectiveBrews.size(), effectivePolicies.size(), effectiveWorkshop.size(), deniedRecipes.size());
        return true;
    }

    /** Forgets the server dataset when a server stops, so the next world loads from scratch. */
    public static synchronized void reset() {
        baseDataset = null;
        committedBundle = null;
        hasCommittedEffective = false;
        hasLastConfigSignature = false;
        BrewingDefinitions.activateServer(BrewingDefinitions.EMPTY);
        EffectivePolicy.resetServer();
        WorkshopProfiles.reset();
        EffectPolicies.invalidate();
        DiscoveryIndex.invalidate();
        ModNetwork.clearRetryThrottle();
    }
}
