package com.otectus.immersivebrewing.client.compat.jei;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.client.ClientPacketHandler;
import com.otectus.immersivebrewing.client.ServerCatalog;
import com.otectus.immersivebrewing.config.EffectivePolicy;
import com.otectus.immersivebrewing.data.BrewingDefinitions;
import com.otectus.immersivebrewing.data.ReagentProfile;
import com.otectus.immersivebrewing.item.KitData;
import com.otectus.immersivebrewing.recipe.DistillationRecipe;
import com.otectus.immersivebrewing.recipe.InfusionRecipe;
import com.otectus.immersivebrewing.recipe.PlanIndex;
import com.otectus.immersivebrewing.recipe.PlanStep;
import com.otectus.immersivebrewing.recipe.ReclamationRecipe;
import com.otectus.immersivebrewing.registry.ModItems;
import com.otectus.immersivebrewing.registry.ModRecipeTypes;
import com.otectus.immersivebrewing.workshop.WorkshopTuning;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.ingredients.subtypes.ISubtypeInterpreter;
import mezz.jei.api.ingredients.subtypes.UidContext;
import mezz.jei.api.recipe.IRecipeManager;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.registration.IRecipeCatalystRegistration;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.registration.IRecipeRegistration;
import mezz.jei.api.registration.IRecipeTransferRegistration;
import mezz.jei.api.registration.ISubtypeRegistration;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RecipesUpdatedEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.TagsUpdatedEvent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;

/**
 * JEI (§6.4): Preparation, Brewing, Distillation and Reclamation categories synchronized from the committed client
 * policy, definitions and catalog epoch pair. Coalesces recipe, tag, definitions and catalog notifications into a single
 * client-thread refresh, tracks keyed content signatures to reuse/hide/add/unhide handles without leaks, suppresses
 * effective recipes while waiting on remote policy, and clears all per-world state on unload.
 */
@JeiPlugin
public class ImmersiveBrewingJeiPlugin implements IModPlugin {
    private static final ResourceLocation UID = ImmersiveBrewing.id("jei_plugin");

    private record KeyedHandle<T>(T value, String signature) {}
    private record PrepId(ResourceLocation itemId, ResourceLocation profileId) {}

    private final Map<ResourceLocation, PlanIndex.Status> statuses = new HashMap<>();
    /** 1.21 recipes carry no id of their own; the categories and the transfer handler read it here. */
    private final Map<InfusionRecipe, ResourceLocation> recipeIds = new IdentityHashMap<>();
    private final Map<ResourceLocation, KeyedHandle<InfusionRecipe>> brewingHandles = new LinkedHashMap<>();
    private final Map<PrepId, KeyedHandle<PreparationCategory.Entry>> prepHandles = new LinkedHashMap<>();
    private final Map<ResourceLocation, KeyedHandle<DistillationRecipe>> distillHandles = new LinkedHashMap<>();
    private final Map<ResourceLocation, KeyedHandle<ReclamationRecipe>> reclaimHandles = new LinkedHashMap<>();

    private final Set<ResourceLocation> visibleBrewing = new HashSet<>();
    private final Set<PrepId> visiblePrep = new HashSet<>();
    private final Set<ResourceLocation> visibleDistill = new HashSet<>();
    private final Set<ResourceLocation> visibleReclaim = new HashSet<>();

    private IJeiRuntime runtime;
    private boolean listenersRegistered;
    private boolean refreshScheduled;
    private long tagVersion;
    private long lastPrepTagVersion = -1L;
    private String lastPrepKey;
    private Map<PrepId, KeyedHandle<PreparationCategory.Entry>> cachedPrep;

    private final Consumer<RecipesUpdatedEvent> recipesListener = this::onRecipesUpdated;
    private final Consumer<TagsUpdatedEvent> tagsListener = this::onTagsUpdated;
    private final Consumer<ClientPlayerNetworkEvent.LoggingOut> logoutListener = this::onLogout;

    @Override
    public ResourceLocation getPluginUid() {
        return UID;
    }

    @Override
    public void registerItemSubtypes(ISubtypeRegistration registration) {
        registration.registerSubtypeInterpreter(ModItems.PREPARED_REAGENT_KIT.get(), new ISubtypeInterpreter<ItemStack>() {
            @Override
            public Object getSubtypeData(ItemStack stack, UidContext context) {
                return KitData.read(stack).map(k -> String.valueOf(BuiltInRegistries.ITEM.getKey(k.source().getItem()))).orElse("");
            }

            @Override
            public String getLegacyStringSubtypeInfo(ItemStack stack, UidContext context) {
                return KitData.read(stack).map(k -> String.valueOf(BuiltInRegistries.ITEM.getKey(k.source().getItem()))).orElse("");
            }
        });
    }

    @Override
    public void registerCategories(IRecipeCategoryRegistration registration) {
        var helper = registration.getJeiHelpers().getGuiHelper();
        registration.addRecipeCategories(new PreparationCategory(helper), new BrewingCategory(helper, statuses, recipeIds),
                new DistillationCategory(helper), new ReclamationCategory(helper));
    }

    private static boolean policyReady() {
        return EffectivePolicy.clientReady() && ServerCatalog.ready() && !ClientPacketHandler.syncBlocked();
    }

    private static boolean recipeAllowed(ResourceLocation type, ResourceLocation id) {
        return EffectivePolicy.clientReady() && !EffectivePolicy.client().isRecipeDenied(type, id);
    }

    private static String stackSig(ItemStack stack) {
        if (stack.isEmpty()) return "empty";
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        return id + "#" + stack.getCount() + "#" + (stack.getComponentsPatch().isEmpty() ? "" : stack.getComponentsPatch().toString());
    }

    private static String infusionSignature(ResourceLocation id, InfusionRecipe r, PlanIndex.Status status, EffectivePolicy pol) {
        StringBuilder sb = new StringBuilder();
        sb.append(id).append('|').append(status).append('|')
                .append(r.generic()).append('|')
                .append(Math.min(r.maxServings(), pol.maxBatchServings())).append('|')
                .append(stackSig(r.input().stack(null))).append("->")
                .append(stackSig(r.expectedOutput().stack(null)));
        for (PlanStep step : r.steps()) {
            sb.append('|').append(step.phase().serialized()).append(':');
            for (ItemStack s : step.reagent().getItems()) sb.append(stackSig(s)).append(',');
        }
        return sb.toString();
    }

    private static String prepSignature(Item item, ReagentProfile profile, long tagVer) {
        var prep = profile.preparation();
        return BuiltInRegistries.ITEM.getKey(item) + "|" + profile.id() + "|"
                + (prep == null ? "none" : prep.mode().serialized()) + "|t=" + tagVer;
    }

    private static String distillSignature(ResourceLocation id, DistillationRecipe r, EffectivePolicy pol) {
        int cap = Math.min(r.qualityCap(), pol.purificationQualityCap());
        int effYield = WorkshopTuning.effectiveYield(r.yield(), r.groupSize(), pol.alembicMaxYieldPerGroup());
        return id + "|" + r.groupSize() + "->" + effYield + "|cap=" + cap
                + "|fuel=" + r.fuelCharges() + "|cool=" + pol.coolantPerGroupMb()
                + "|c=" + BuiltInRegistries.ITEM.getKey(r.container())
                + "|in=" + r.input().itemList().size();
    }

    private static String reclaimSignature(ResourceLocation id, ReclamationRecipe r, EffectivePolicy pol) {
        int effTicks = WorkshopTuning.reclaimTicks(r.durationTicks(), pol.alembicReclaimTimeMultiplier());
        return id + "|" + r.groupSize() + "|res=" + stackSig(r.result())
                + "|c=" + BuiltInRegistries.ITEM.getKey(r.container())
                + "|t=" + effTicks + "|fuel=" + r.fuelCharges()
                + "|in=" + r.input().itemList().size();
    }

    private Map<ResourceLocation, KeyedHandle<InfusionRecipe>> computeBrewing(RecipeManager recipes, BrewingDefinitions defs) {
        statuses.clear();
        if (!policyReady()) return Map.of();
        EffectivePolicy pol = EffectivePolicy.client();
        if (pol.disabled()) return Map.of();
        List<RecipeHolder<InfusionRecipe>> shown = new ArrayList<>();
        for (RecipeHolder<InfusionRecipe> holder : recipes.getAllRecipesFor(ModRecipeTypes.INFUSION.get())) {
            ResourceLocation id = holder.id();
            if (defs.exclusions().excludesRecipe(id)
                    || !recipeAllowed(EffectivePolicy.TYPE_INFUSION, id)) continue;
            PlanIndex.Entry entry = ServerCatalog.entry(id);
            if (entry == null || entry.status() == PlanIndex.Status.UNSUPPORTED || entry.status() == PlanIndex.Status.EXCLUDED) continue;
            statuses.put(id, entry.status());
            recipeIds.put(holder.value(), id);
            shown.add(holder);
        }
        shown.sort(Comparator.comparing(h -> h.id().toString()));
        Map<ResourceLocation, KeyedHandle<InfusionRecipe>> out = new LinkedHashMap<>();
        for (RecipeHolder<InfusionRecipe> h : shown) {
            out.put(h.id(), new KeyedHandle<>(h.value(), infusionSignature(h.id(), h.value(), statuses.get(h.id()), pol)));
        }
        return out;
    }

    private Map<PrepId, KeyedHandle<PreparationCategory.Entry>> computePreparation(BrewingDefinitions defs) {
        if (!policyReady()) return Map.of();
        EffectivePolicy pol = EffectivePolicy.client();
        if (pol.disabled()) return Map.of();
        String key = EffectivePolicy.clientEpoch() + "|" + defs.generation() + "|" + System.identityHashCode(defs);
        if (cachedPrep != null && key.equals(lastPrepKey) && lastPrepTagVersion == tagVersion) {
            return cachedPrep;
        }
        Map<PrepId, KeyedHandle<PreparationCategory.Entry>> out = new LinkedHashMap<>();
        var items = BuiltInRegistries.ITEM.entrySet().stream()
                .filter(e -> e.getValue() != Items.AIR)
                .sorted(Comparator.comparing(e -> e.getKey().location().toString()))
                .toList();
        for (var e : items) {
            Item item = e.getValue();
            var choice = defs.reagentProfile(item, null, null);
            if (choice == null || choice.value().preparation() == null) continue;
            ReagentProfile profile = choice.value();
            PrepId id = new PrepId(e.getKey().location(), profile.id());
            String sig = prepSignature(item, profile, tagVersion);
            KeyedHandle<PreparationCategory.Entry> existing = prepHandles.get(id);
            if (existing != null && existing.signature().equals(sig)) {
                out.put(id, existing);
            } else {
                out.put(id, new KeyedHandle<>(new PreparationCategory.Entry(new ItemStack(item), profile), sig));
            }
        }
        cachedPrep = Map.copyOf(out);
        lastPrepKey = key;
        lastPrepTagVersion = tagVersion;
        return cachedPrep;
    }

    private Map<ResourceLocation, KeyedHandle<DistillationRecipe>> computeDistillation(RecipeManager recipes, BrewingDefinitions defs) {
        if (!policyReady()) return Map.of();
        EffectivePolicy pol = EffectivePolicy.client();
        if (pol.disabled() || !pol.allowPurification() || pol.maxPurificationsPerLineage() <= 0) return Map.of();
        Map<ResourceLocation, KeyedHandle<DistillationRecipe>> out = new LinkedHashMap<>();
        recipes.getAllRecipesFor(ModRecipeTypes.DISTILLATION.get()).stream()
                .filter(h -> !defs.exclusions().excludesRecipe(h.id())
                        && recipeAllowed(EffectivePolicy.TYPE_DISTILLATION, h.id()))
                .sorted(Comparator.comparing(h -> h.id().toString()))
                .forEach(h -> out.put(h.id(), new KeyedHandle<>(h.value(), distillSignature(h.id(), h.value(), pol))));
        return out;
    }

    private Map<ResourceLocation, KeyedHandle<ReclamationRecipe>> computeReclamation(RecipeManager recipes, BrewingDefinitions defs) {
        if (!policyReady()) return Map.of();
        EffectivePolicy pol = EffectivePolicy.client();
        if (pol.disabled() || !pol.allowReclamation()) return Map.of();
        Map<ResourceLocation, KeyedHandle<ReclamationRecipe>> out = new LinkedHashMap<>();
        recipes.getAllRecipesFor(ModRecipeTypes.RECLAMATION.get()).stream()
                .filter(h -> !defs.exclusions().excludesRecipe(h.id())
                        && recipeAllowed(EffectivePolicy.TYPE_RECLAMATION, h.id()))
                .sorted(Comparator.comparing(h -> h.id().toString()))
                .forEach(h -> out.put(h.id(), new KeyedHandle<>(h.value(), reclaimSignature(h.id(), h.value(), pol))));
        return out;
    }

    private void clearWorldState() {
        statuses.clear();
        recipeIds.clear();
        brewingHandles.clear();
        prepHandles.clear();
        distillHandles.clear();
        reclaimHandles.clear();
        visibleBrewing.clear();
        visiblePrep.clear();
        visibleDistill.clear();
        visibleReclaim.clear();
        cachedPrep = null;
        lastPrepKey = null;
        lastPrepTagVersion = -1L;
        refreshScheduled = false;
        JeiStatus.record(Map.of());
    }

    @Override
    public void registerRecipes(IRecipeRegistration registration) {
        clearWorldState();
        var level = Minecraft.getInstance().level;
        if (level != null) {
            RecipeManager recipes = level.getRecipeManager();
            BrewingDefinitions defs = BrewingDefinitions.client();

            var brewing = computeBrewing(recipes, defs);
            brewingHandles.putAll(brewing);
            visibleBrewing.addAll(brewing.keySet());
            if (!brewing.isEmpty()) registration.addRecipes(BrewingCategory.TYPE, brewing.values().stream().map(KeyedHandle::value).toList());

            var prep = computePreparation(defs);
            prepHandles.putAll(prep);
            visiblePrep.addAll(prep.keySet());
            if (!prep.isEmpty()) registration.addRecipes(PreparationCategory.TYPE, prep.values().stream().map(KeyedHandle::value).toList());

            var distill = computeDistillation(recipes, defs);
            distillHandles.putAll(distill);
            visibleDistill.addAll(distill.keySet());
            if (!distill.isEmpty()) registration.addRecipes(DistillationCategory.TYPE, distill.values().stream().map(KeyedHandle::value).toList());

            var reclaim = computeReclamation(recipes, defs);
            reclaimHandles.putAll(reclaim);
            visibleReclaim.addAll(reclaim.keySet());
            if (!reclaim.isEmpty()) registration.addRecipes(ReclamationCategory.TYPE, reclaim.values().stream().map(KeyedHandle::value).toList());
        }

        info(registration, ModItems.BREWERS_KETTLE.get(), "kettle");
        info(registration, ModItems.APOTHECARY_MORTAR.get(), "mortar");
        info(registration, ModItems.ALEMBIC.get(), "alembic");
        info(registration, ModItems.BATCH_CARRIER.get(), "carrier");
        info(registration, ModItems.BREWERS_NOTEBOOK.get(), "notebook");
        info(registration, ModItems.RECOVERY_BATCH.get(), "recovery");
        info(registration, ModItems.WOODEN_BREWING_PADDLE.get(), "paddle");
        info(registration, ModItems.IRON_BREWING_PADDLE.get(), "paddle");
    }

    private static void info(IRecipeRegistration registration, Item item, String key) {
        registration.addIngredientInfo(new ItemStack(item), VanillaTypes.ITEM_STACK, Component.translatable("jei.immersive_brewing.info." + key));
    }

    @Override
    public void registerRecipeCatalysts(IRecipeCatalystRegistration registration) {
        registration.addRecipeCatalyst(new ItemStack(ModItems.APOTHECARY_MORTAR.get()), PreparationCategory.TYPE);
        registration.addRecipeCatalyst(new ItemStack(ModItems.BREWERS_KETTLE.get()), BrewingCategory.TYPE);
        registration.addRecipeCatalyst(new ItemStack(ModItems.ALEMBIC.get()), DistillationCategory.TYPE, ReclamationCategory.TYPE);
    }

    @Override
    public void registerRecipeTransferHandlers(IRecipeTransferRegistration registration) {
        registration.addRecipeTransferHandler(new KettleBatchTransfer(registration.getTransferHelper(), recipeIds), BrewingCategory.TYPE);
    }

    @Override
    public void onRuntimeAvailable(IJeiRuntime runtime) {
        this.runtime = runtime;
        Runnable coalesced = this::scheduleRefresh;
        ClientPacketHandler.syncCommitted = coalesced;
        ServerCatalog.changed = coalesced;
        BrewingDefinitions.clientChanged = coalesced;
        if (!listenersRegistered) {
            NeoForge.EVENT_BUS.addListener(RecipesUpdatedEvent.class, recipesListener);
            NeoForge.EVENT_BUS.addListener(TagsUpdatedEvent.class, tagsListener);
            NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class, logoutListener);
            listenersRegistered = true;
        }
        // Rebuild immediately on late runtime availability.
        runCoalescedRefresh();
    }

    @Override
    public void onRuntimeUnavailable() {
        this.runtime = null;
        ClientPacketHandler.syncCommitted = () -> {};
        ServerCatalog.changed = () -> {};
        BrewingDefinitions.clientChanged = () -> {};
        if (listenersRegistered) {
            NeoForge.EVENT_BUS.unregister(recipesListener);
            NeoForge.EVENT_BUS.unregister(tagsListener);
            NeoForge.EVENT_BUS.unregister(logoutListener);
            listenersRegistered = false;
        }
        clearWorldState();
    }

    private void onRecipesUpdated(RecipesUpdatedEvent event) {
        cachedPrep = null;
        lastPrepKey = null;
        scheduleRefresh();
    }

    private void onTagsUpdated(TagsUpdatedEvent event) {
        if (event.getUpdateCause() == TagsUpdatedEvent.UpdateCause.CLIENT_PACKET_RECEIVED) {
            tagVersion++;
            cachedPrep = null;
            lastPrepKey = null;
            scheduleRefresh();
        }
    }

    private void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        clearWorldState();
    }

    private void scheduleRefresh() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) return;
        if (refreshScheduled) return;
        refreshScheduled = true;
        mc.execute(this::runCoalescedRefresh);
    }

    private static <K, T> void syncKeyedCategory(
            IRecipeManager manager,
            RecipeType<T> type,
            Map<K, KeyedHandle<T>> known,
            Set<K> visible,
            Map<K, KeyedHandle<T>> desired) {
        List<T> toHide = new ArrayList<>();
        List<K> toPrune = new ArrayList<>();
        for (K key : new ArrayList<>(visible)) {
            KeyedHandle<T> cur = known.get(key);
            KeyedHandle<T> next = desired.get(key);
            if (cur == null) {
                visible.remove(key);
                continue;
            }
            if (next == null) {
                toHide.add(cur.value());
                visible.remove(key);
            } else if (!Objects.equals(cur.signature(), next.signature())) {
                // Content changed: hide old handle and prune it so only the updated handle remains tracked.
                toHide.add(cur.value());
                visible.remove(key);
                toPrune.add(key);
            }
        }
        if (!toHide.isEmpty()) manager.hideRecipes(type, toHide);
        for (K key : toPrune) known.remove(key);

        // Also prune hidden handles that disappeared completely or changed signature to avoid unbounded growth.
        known.entrySet().removeIf(e -> !visible.contains(e.getKey()) && !desired.containsKey(e.getKey()));

        List<T> toAdd = new ArrayList<>();
        List<T> toUnhide = new ArrayList<>();
        for (var entry : desired.entrySet()) {
            K key = entry.getKey();
            KeyedHandle<T> next = entry.getValue();
            KeyedHandle<T> existing = known.get(key);
            if (existing != null && Objects.equals(existing.signature(), next.signature())) {
                if (visible.add(key)) {
                    toUnhide.add(existing.value());
                }
            } else {
                known.put(key, next);
                visible.add(key);
                toAdd.add(next.value());
            }
        }
        if (!toAdd.isEmpty()) manager.addRecipes(type, toAdd);
        if (!toUnhide.isEmpty()) manager.unhideRecipes(type, toUnhide);
    }

    private void runCoalescedRefresh() {
        refreshScheduled = false;
        var level = Minecraft.getInstance().level;
        if (runtime == null || level == null) {
            JeiStatus.record(Map.of());
            return;
        }
        RecipeManager recipes = level.getRecipeManager();
        BrewingDefinitions defs = BrewingDefinitions.client();
        IRecipeManager manager = runtime.getRecipeManager();

        syncKeyedCategory(manager, BrewingCategory.TYPE, brewingHandles, visibleBrewing, computeBrewing(recipes, defs));
        syncKeyedCategory(manager, PreparationCategory.TYPE, prepHandles, visiblePrep, computePreparation(defs));
        syncKeyedCategory(manager, DistillationCategory.TYPE, distillHandles, visibleDistill, computeDistillation(recipes, defs));
        syncKeyedCategory(manager, ReclamationCategory.TYPE, reclaimHandles, visibleReclaim, computeReclamation(recipes, defs));

        if (!policyReady() || defs.generation() <= 0) {
            JeiStatus.record(Map.of());
            return;
        }
        Map<String, Long> counts = new LinkedHashMap<>();
        for (RecipeType<?> type : List.of(BrewingCategory.TYPE, PreparationCategory.TYPE, DistillationCategory.TYPE, ReclamationCategory.TYPE)) {
            counts.put(type.getUid().getPath(), manager.createRecipeLookup(type).get().count());
        }
        JeiStatus.record(counts);
    }
}
