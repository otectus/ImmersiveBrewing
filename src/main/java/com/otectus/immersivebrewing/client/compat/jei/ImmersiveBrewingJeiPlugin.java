package com.otectus.immersivebrewing.client.compat.jei;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.client.ServerCatalog;
import com.otectus.immersivebrewing.config.ServerConfig;
import com.otectus.immersivebrewing.data.BrewingDefinitions;
import com.otectus.immersivebrewing.data.ReagentProfile;
import com.otectus.immersivebrewing.integration.PotionMods;
import com.otectus.immersivebrewing.item.KitData;
import com.otectus.immersivebrewing.recipe.DistillationRecipe;
import com.otectus.immersivebrewing.recipe.InfusionRecipe;
import com.otectus.immersivebrewing.recipe.PlanIndex;
import com.otectus.immersivebrewing.recipe.ReclamationRecipe;
import com.otectus.immersivebrewing.registry.ModItems;
import com.otectus.immersivebrewing.registry.ModRecipeTypes;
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
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * JEI (spec 18): Preparation, Brewing, Distillation and Reclamation categories built from the synced recipes and
 * definitions, information pages for the stations and items, and the Kettle transfer handler. Every infusion recipe is
 * validated on the client exactly as the server does; recipes the brewing system can not perform are not listed, so JEI
 * only shows what the Kettle will actually brew. JEI rebuilds this after every reload.
 */
@JeiPlugin
public class ImmersiveBrewingJeiPlugin implements IModPlugin {
    private static final ResourceLocation UID = ImmersiveBrewing.id("jei_plugin");
    private record PrepKey(Item item, ReagentProfile profile) {}

    private final Map<ResourceLocation, PlanIndex.Status> statuses = new HashMap<>();
    /** 1.21 recipes carry no id of their own; the categories and the transfer handler read it here. */
    private final Map<InfusionRecipe, ResourceLocation> recipeIds = new IdentityHashMap<>();
    private final Map<PrepKey, PreparationCategory.Entry> prepCache = new HashMap<>();
    private final Set<InfusionRecipe> knownBrewing = new HashSet<>();
    private final Set<PreparationCategory.Entry> knownPrep = new HashSet<>();
    private final Set<DistillationRecipe> knownDistill = new HashSet<>();
    private final Set<ReclamationRecipe> knownReclaim = new HashSet<>();
    private List<InfusionRecipe> visibleBrewing = List.of();
    private List<PreparationCategory.Entry> visiblePrep = List.of();
    private List<DistillationRecipe> visibleDistill = List.of();
    private List<ReclamationRecipe> visibleReclaim = List.of();
    private mezz.jei.api.runtime.IJeiRuntime runtime;
    private boolean listenerRegistered;
    private List<PreparationCategory.Entry> prepComputed;
    private String prepComputedFor;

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
        registration.addRecipeCategories(new PreparationCategory(helper), new BrewingCategory(helper, statuses, recipeIds), new DistillationCategory(helper),
                new ReclamationCategory(helper));
    }

    private static boolean compatEnabled(ResourceLocation id) {
        String mod = PotionMods.compatModOf(id);
        return mod == null || ServerConfig.isCompatEnabled(mod);
    }

    private List<InfusionRecipe> computeBrewing(RecipeManager recipes, BrewingDefinitions defs) {
        statuses.clear();
        if (ServerConfig.disabled()) return List.of();
        List<InfusionRecipe> shown = new ArrayList<>();
        for (RecipeHolder<InfusionRecipe> holder : recipes.getAllRecipesFor(ModRecipeTypes.INFUSION.get())) {
            InfusionRecipe recipe = holder.value();
            ResourceLocation id = holder.id();
            if (defs.exclusions().excludesRecipe(id) || !compatEnabled(id)) continue;
            PlanIndex.Entry entry = ServerCatalog.entry(id);
            if (entry == null || entry.status() == PlanIndex.Status.UNSUPPORTED || entry.status() == PlanIndex.Status.EXCLUDED) continue;
            statuses.put(id, entry.status());
            // Kept for recipes hidden later: JEI still holds those instances. Cleared when JEI re-registers.
            recipeIds.put(recipe, id);
            shown.add(recipe);
        }
        shown.sort(Comparator.comparing(r -> String.valueOf(recipeIds.get(r))));
        return List.copyOf(shown);
    }

    private List<PreparationCategory.Entry> computePreparation(BrewingDefinitions defs) {
        if (ServerConfig.disabled()) return List.of();
        // Walking the whole item registry is the expensive part of a refresh, and refreshes fire on every catalog,
        // definitions and recipe sync: reuse the last result while the definitions and the compat switches are unchanged.
        String key = defs.generation() + "|" + System.identityHashCode(defs) + "|" + ServerConfig.enableBuiltInCompat() + "|"
                + new java.util.TreeSet<>(ServerConfig.disabledCompatMods());
        if (key.equals(prepComputedFor) && prepComputed != null) return prepComputed;
        List<PreparationCategory.Entry> out = new ArrayList<>();
        var items = BuiltInRegistries.ITEM.entrySet().stream()
                .filter(e -> e.getValue() != Items.AIR)
                .sorted(Comparator.comparing(e -> e.getKey().location().toString()))
                .toList();
        for (var e : items) {
            Item item = e.getValue();
            var choice = defs.reagentProfile(item, null, null);
            if (choice == null || choice.value().preparation() == null || !compatEnabled(choice.value().id())) continue;
            ReagentProfile profile = choice.value();
            out.add(prepCache.computeIfAbsent(new PrepKey(item, profile), k -> new PreparationCategory.Entry(new ItemStack(k.item()), k.profile())));
        }
        prepComputed = List.copyOf(out);
        prepComputedFor = key;
        return prepComputed;
    }

    private static List<DistillationRecipe> computeDistillation(RecipeManager recipes, BrewingDefinitions defs) {
        if (ServerConfig.disabled() || !ServerConfig.get(ServerConfig.ALLOW_PURIFICATION)) return List.of();
        return recipes.getAllRecipesFor(ModRecipeTypes.DISTILLATION.get()).stream()
                .filter(h -> !defs.exclusions().excludesRecipe(h.id()) && compatEnabled(h.id()))
                .sorted(Comparator.comparing(h -> h.id().toString()))
                .map(RecipeHolder::value)
                .toList();
    }

    private static List<ReclamationRecipe> computeReclamation(RecipeManager recipes, BrewingDefinitions defs) {
        if (ServerConfig.disabled() || !ServerConfig.get(ServerConfig.ALLOW_RECLAMATION)) return List.of();
        return recipes.getAllRecipesFor(ModRecipeTypes.RECLAMATION.get()).stream()
                .filter(h -> !defs.exclusions().excludesRecipe(h.id()) && compatEnabled(h.id()))
                .sorted(Comparator.comparing(h -> h.id().toString()))
                .map(RecipeHolder::value)
                .toList();
    }

    @Override
    public void registerRecipes(IRecipeRegistration registration) {
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        RecipeManager recipes = level.getRecipeManager();
        BrewingDefinitions defs = BrewingDefinitions.client();
        knownBrewing.clear();
        knownPrep.clear();
        knownDistill.clear();
        knownReclaim.clear();
        recipeIds.clear();
        prepCache.clear();
        prepComputed = null;
        prepComputedFor = null;

        visibleBrewing = computeBrewing(recipes, defs);
        knownBrewing.addAll(visibleBrewing);
        registration.addRecipes(BrewingCategory.TYPE, visibleBrewing);

        visiblePrep = computePreparation(defs);
        knownPrep.addAll(visiblePrep);
        registration.addRecipes(PreparationCategory.TYPE, visiblePrep);

        visibleDistill = computeDistillation(recipes, defs);
        knownDistill.addAll(visibleDistill);
        registration.addRecipes(DistillationCategory.TYPE, visibleDistill);

        visibleReclaim = computeReclamation(recipes, defs);
        knownReclaim.addAll(visibleReclaim);
        registration.addRecipes(ReclamationCategory.TYPE, visibleReclaim);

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
        registration.addRecipeTransferHandler(new KettleBatchTransfer(registration.getTransferHelper(), recipeIds),BrewingCategory.TYPE);
    }

    @Override
    public void onRuntimeAvailable(mezz.jei.api.runtime.IJeiRuntime runtime) {
        this.runtime = runtime;
        ServerCatalog.changed = () -> Minecraft.getInstance().execute(this::refresh);
        BrewingDefinitions.clientChanged = () -> Minecraft.getInstance().execute(this::refresh);
        if (!listenerRegistered) {
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(this::recipesUpdated);
            listenerRegistered = true;
        }
        refresh();
    }

    @Override
    public void onRuntimeUnavailable() {
        this.runtime = null;
        JeiStatus.record(Map.of());
    }

    private void recipesUpdated(net.neoforged.neoforge.client.event.RecipesUpdatedEvent event) {
        // A reload can change item tags, which reagent profiles may select by.
        prepComputed = null;
        prepComputedFor = null;
        refresh();
    }

    private static <T> List<T> syncCategory(IRecipeManager manager, RecipeType<T> type, Set<T> known,
                                            List<T> currentVisible, List<T> desired) {
        Set<T> visibleSet = new HashSet<>(currentVisible);
        Set<T> desiredSet = new HashSet<>(desired);
        List<T> toHide = new ArrayList<>();
        for (T entry : currentVisible) {
            if (!desiredSet.contains(entry)) toHide.add(entry);
        }
        if (!toHide.isEmpty()) manager.hideRecipes(type, toHide);

        List<T> toAdd = new ArrayList<>();
        List<T> toUnhide = new ArrayList<>();
        for (T entry : desired) {
            if (known.add(entry)) {
                toAdd.add(entry);
            } else if (!visibleSet.contains(entry)) {
                toUnhide.add(entry);
            }
        }
        if (!toAdd.isEmpty()) manager.addRecipes(type, toAdd);
        if (!toUnhide.isEmpty()) manager.unhideRecipes(type, toUnhide);
        return List.copyOf(desired);
    }

    private void refresh() {
        var level = Minecraft.getInstance().level;
        if (runtime == null || level == null) {
            JeiStatus.record(Map.of());
            return;
        }
        RecipeManager recipes = level.getRecipeManager();
        BrewingDefinitions defs = BrewingDefinitions.client();
        IRecipeManager manager = runtime.getRecipeManager();

        visibleBrewing = syncCategory(manager, BrewingCategory.TYPE, knownBrewing, visibleBrewing, computeBrewing(recipes, defs));
        visiblePrep = syncCategory(manager, PreparationCategory.TYPE, knownPrep, visiblePrep, computePreparation(defs));
        visibleDistill = syncCategory(manager, DistillationCategory.TYPE, knownDistill, visibleDistill, computeDistillation(recipes, defs));
        visibleReclaim = syncCategory(manager, ReclamationCategory.TYPE, knownReclaim, visibleReclaim, computeReclamation(recipes, defs));

        if (!ServerCatalog.ready() || defs.generation() <= 0) {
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
