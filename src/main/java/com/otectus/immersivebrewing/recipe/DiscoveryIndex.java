package com.otectus.immersivebrewing.recipe;

import com.otectus.immersivebrewing.config.ServerConfig;
import com.otectus.immersivebrewing.data.BrewingDefinitions;
import com.otectus.immersivebrewing.potion.PotionContentsService;
import com.otectus.immersivebrewing.recipe.adapter.RegistryQuery;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionBrewing;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.crafting.RecipeManager;
import net.neoforged.neoforge.common.brewing.BrewingRecipe;
import net.neoforged.neoforge.common.brewing.IBrewingRecipe;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Bounded discovery of what the brewing registry can actually do (spec 15.3), compared with the validated plans.
 */
public final class DiscoveryIndex {
    /** One observed transformation. */
    public record Found(ItemStack input, Item ingredient, ItemStack output, boolean covered, boolean excluded, boolean finite, boolean loose) {}

    private static volatile DiscoveryIndex cached;

    private final RecipeManager recipes;
    private final int generation;
    private final int budget;
    private final long policyEpoch;
    private final int configSignature;
    private final List<Found> found = new ArrayList<>();
    private int queries;
    private boolean truncated;

    private DiscoveryIndex(RecipeManager recipes, int generation, int budget, long policyEpoch, int configSignature) {
        this.recipes = recipes;
        this.generation = generation;
        this.budget = budget;
        this.policyEpoch = policyEpoch;
        this.configSignature = configSignature;
    }

    public static void invalidate() {
        cached = null;
    }

    public static DiscoveryIndex get(RecipeManager recipes) {
        BrewingDefinitions defs = BrewingDefinitions.server();
        int budget = ServerConfig.get(ServerConfig.MAX_DISCOVERY_PAIRS);
        long policyEpoch = com.otectus.immersivebrewing.config.EffectivePolicy.serverEpoch();
        int configSig = ServerConfig.fullConfigSignature();
        DiscoveryIndex current = cached;
        if (current != null && current.recipes == recipes && current.generation == defs.generation()
                && current.budget == budget && current.policyEpoch == policyEpoch && current.configSignature == configSig) {
            return current;
        }
        DiscoveryIndex index = new DiscoveryIndex(recipes, defs.generation(), budget, policyEpoch, configSig);
        index.build(PlanIndex.get(recipes));
        cached = index;
        return index;
    }

    public static DiscoveryIndex withBudget(RecipeManager recipes, int budget) {
        DiscoveryIndex index = new DiscoveryIndex(
                recipes, BrewingDefinitions.server().generation(), budget,
                com.otectus.immersivebrewing.config.EffectivePolicy.serverEpoch(), ServerConfig.fullConfigSignature());
        index.build(PlanIndex.get(recipes));
        return index;
    }

    public List<Found> found() {
        return found;
    }

    public int queries() {
        return queries;
    }

    public boolean truncated() {
        return truncated;
    }

    public long uncovered() {
        return found.stream().filter(f -> !f.covered() && !f.excluded() && !f.loose()).count();
    }

    public long loose() {
        return found.stream().filter(Found::loose).count();
    }

    public long excluded() {
        return found.stream().filter(Found::excluded).count();
    }

    private void build(PlanIndex plans) {
        Set<String> covered = coveredSteps(plans);
        Set<String> seen = new HashSet<>();
        PotionBrewing brewing = RegistryQuery.activeBrewing();
        // 1. Finite NeoForge BrewingRecipes: their inputs and ingredients are public.
        for (IBrewingRecipe recipe : brewing.getRecipes()) {
            if (!(recipe instanceof BrewingRecipe finite)) continue;
            for (ItemStack input : finite.getInput().getItems()) {
                for (ItemStack ingredient : finite.getIngredient().getItems()) {
                    if (queries >= budget) {
                        truncated = true;
                        return;
                    }
                    probe(brewing, input, ingredient.getItem(), covered, seen, true);
                }
            }
        }
        // 2. Opaque recipes: probe registered potions in the vanilla containers with every valid ingredient.
        List<Item> ingredients = new ArrayList<>();
        for (Item item : BuiltInRegistries.ITEM) {
            if (brewing.isIngredient(new ItemStack(item))) ingredients.add(item);
        }
        for (Item container : List.of(Items.POTION, Items.SPLASH_POTION, Items.LINGERING_POTION)) {
            for (Holder.Reference<Potion> potion : BuiltInRegistries.POTION.holders().toList()) {
                ItemStack input = PotionContents.createItemStack(container, potion);
                for (Item ingredient : ingredients) {
                    if (queries >= budget) {
                        truncated = true;
                        return;
                    }
                    probe(brewing, input, ingredient, covered, seen, false);
                }
            }
        }
        // Custom non-PotionItem bottles that participate in opaque NeoForge IBrewingRecipes (excluding empty Glass Bottle).
        for (Item item : BuiltInRegistries.ITEM) {
            if (item == Items.POTION || item == Items.SPLASH_POTION || item == Items.LINGERING_POTION || item == Items.GLASS_BOTTLE) continue;
            ItemStack input = new ItemStack(item);
            if (!brewing.isInput(input)) continue;
            for (Item ingredient : ingredients) {
                if (queries >= budget) {
                    truncated = true;
                    return;
                }
                probe(brewing, input, ingredient, covered, seen, false);
            }
        }
    }

    private void probe(PotionBrewing brewing, ItemStack input, Item ingredient, Set<String> covered, Set<String> seen, boolean finite) {
        ItemStack one = input.copyWithCount(1);
        String key = PotionContentsService.fingerprint(one) + "|" + BuiltInRegistries.ITEM.getKey(ingredient);
        if (!seen.add(key)) return;
        queries++;
        RegistryQuery.Result result = RegistryQuery.query(brewing, one, new ItemStack(ingredient));
        ItemStack output = result.output();
        if (output.isEmpty() || PotionContentsService.sameCanonical(output, one)) return;
        var exclusions = BrewingDefinitions.server().exclusions();
        boolean excluded = exclusions.excludesItem(one.getItem()) || exclusions.excludesItem(ingredient) || exclusions.excludesItem(output.getItem());
        found.add(new Found(one, ingredient, output.copyWithCount(1), covered.contains(key), excluded, finite, result.loose()));
    }

    private static Set<String> coveredSteps(PlanIndex plans) {
        Set<String> out = new LinkedHashSet<>(plans.coveredStepKeys());
        PotionBrewing brewing = RegistryQuery.activeBrewing();
        for (Item container : List.of(Items.POTION, Items.SPLASH_POTION, Items.LINGERING_POTION)) {
            for (Holder.Reference<Potion> potion : BuiltInRegistries.POTION.holders().toList()) {
                ItemStack input = PotionContents.createItemStack(container, potion);
                for (BrewPlan plan : plans.plansFrom(input)) {
                    BrewPlan.Step first = plan.steps().get(0);
                    out.add(PotionContentsService.fingerprint(first.before()) + "|" + BuiltInRegistries.ITEM.getKey(first.reagent()));
                }
            }
        }
        for (Item item : BuiltInRegistries.ITEM) {
            if (item == Items.POTION || item == Items.SPLASH_POTION || item == Items.LINGERING_POTION || item == Items.GLASS_BOTTLE) continue;
            ItemStack input = new ItemStack(item);
            if (!brewing.isInput(input)) continue;
            for (BrewPlan plan : plans.plansFrom(input)) {
                BrewPlan.Step first = plan.steps().get(0);
                out.add(PotionContentsService.fingerprint(first.before()) + "|" + BuiltInRegistries.ITEM.getKey(first.reagent()));
            }
        }
        return out;
    }
}
