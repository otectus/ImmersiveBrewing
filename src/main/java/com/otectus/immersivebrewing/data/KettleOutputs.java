package com.otectus.immersivebrewing.data;

import com.otectus.immersivebrewing.potion.PotionContentsService;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Active server-side {@link KettleOutputDefinition} table, published atomically alongside {@link BrewingDefinitions}
 * and {@link com.otectus.immersivebrewing.workshop.WorkshopProfiles}.
 */
public final class KettleOutputs {
    private static final Comparator<KettleOutputDefinition> ORDER = Comparator
            .comparingInt(KettleOutputDefinition::priority).reversed()
            .thenComparing(d -> d.id().toString());

    private static volatile List<KettleOutputDefinition> active = List.of();
    private static volatile int generation;

    public static void activate(int gen, List<KettleOutputDefinition> definitions) {
        List<KettleOutputDefinition> sorted = new ArrayList<>(definitions);
        sorted.sort(ORDER);
        active = List.copyOf(sorted);
        generation = gen;
    }

    public static void reset() {
        active = List.of();
        generation = 0;
    }

    public static List<KettleOutputDefinition> all() {
        return active;
    }

    public static int generation() {
        return generation;
    }

    /** Reports same-priority overlap warnings across candidate definitions during reload validation. */
    public static void detectConflicts(List<KettleOutputDefinition> candidates, List<String> warnings) {
        List<KettleOutputDefinition> sorted = new ArrayList<>(candidates);
        sorted.sort(ORDER);
        Map<String, ResourceLocation> seen = new HashMap<>();
        for (KettleOutputDefinition def : sorted) {
            ItemStack in = def.input().stack(null);
            long inFp = PotionContentsService.fingerprint(in);
            for (ItemStack r : def.reagent().getItems()) {
                if (r.isEmpty()) continue;
                String key = inFp + "|" + BuiltInRegistries.ITEM.getKey(r.getItem()) + "|p=" + def.priority();
                ResourceLocation first = seen.putIfAbsent(key, def.id());
                if (first != null && !first.equals(def.id())) {
                    warnings.add("kettle_outputs " + def.id() + ": conflicts at priority " + def.priority()
                            + " on " + BuiltInRegistries.ITEM.getKey(r.getItem()) + " with " + first + "; lowest id wins");
                }
            }
        }
    }

    @Nullable
    public static KettleOutputDefinition find(ItemStack input, ItemStack ingredient, BrewingDefinitions defs) {
        if (input.isEmpty() || ingredient.isEmpty()) return null;
        ItemStack canonicalInput = PotionContentsService.canonical(input).copyWithCount(1);
        ItemStack singleIngredient = ingredient.copyWithCount(1);
        if (defs.exclusions().excludesItem(canonicalInput.getItem())
                || defs.exclusions().excludesItem(singleIngredient.getItem())) {
            return null;
        }
        for (KettleOutputDefinition def : active) {
            if (defs.exclusions().excludesItem(def.resultItem())) continue;
            if (def.reagent().getItems().length > 16) continue;
            if (def.input().matches(canonicalInput) && def.reagent().test(singleIngredient)) {
                return def;
            }
        }
        return null;
    }

    private KettleOutputs() {}
}
