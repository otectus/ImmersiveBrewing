package com.otectus.immersivebrewing.recipe.adapter;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.PotionItem;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionBrewing;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraftforge.common.brewing.BrewingRecipe;
import net.minecraftforge.common.brewing.BrewingRecipeRegistry;
import net.minecraftforge.common.brewing.IBrewingRecipe;
import net.minecraftforge.common.brewing.VanillaBrewingRecipe;

/**
 * One brewing registry query as the Forge adapter and discovery see it. The output is exactly
 * {@link BrewingRecipeRegistry#getOutput}; {@link Result#loose()} marks an answer from a plain Forge
 * {@link BrewingRecipe} whose declared input names potion contents (an input stack with NBT) that the queried bottle does
 * not have. A vanilla {@link Ingredient} compares items only, so such a recipe turns every other potion in that container
 * into its output as well: RPG Potions 1.2.0 declares its recipes from Awkward, yet a stand also makes Smoke from Water
 * or Swiftness and Charcoal. The Kettle brews what the recipe declares, which is also what JEI shows for it. A subclass
 * with its own {@code isInput} has decided its inputs itself and is never loose.
 */
public final class RegistryQuery {
    public record Result(ItemStack output, boolean loose) {
        static final Result NONE = new Result(ItemStack.EMPTY, false);

        public boolean found() {
            return !output.isEmpty();
        }
    }

    private static final ClassValue<Boolean> OWN_INPUT_TEST = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            try {
                return type.getMethod("isInput", ItemStack.class).getDeclaringClass() != BrewingRecipe.class;
            } catch (NoSuchMethodException e) {
                return true;
            }
        }
    };

    /** Queries count-1 stacks, as a brewing stand slot holds them. */
    public static Result query(ItemStack input, ItemStack ingredient) {
        if (input.isEmpty() || input.getCount() != 1 || ingredient.isEmpty()) return Result.NONE;
        // The registry answers with its first recipe that has an output; honor PotionBrewing.hasMix guards (e.g., drink-only mixins)
        // and custom IBrewingRecipe predicates so broken third-party getOutput implementations cannot hijack unrelated queries.
        for (IBrewingRecipe recipe : BrewingRecipeRegistry.getRecipes()) {
            if (recipe.getClass() != VanillaBrewingRecipe.class && (!recipe.isInput(input) || !recipe.isIngredient(ingredient))) continue;
            ItemStack output = recipe.getOutput(input, ingredient);
            if (output.isEmpty()) continue;
            if (recipe.getClass() == VanillaBrewingRecipe.class && !PotionBrewing.hasMix(input, ingredient)) continue;
            return new Result(output, recipe instanceof BrewingRecipe finite && loose(finite, input));
        }
        return Result.NONE;
    }

    /** Public helper for coverage tests: whether a plain Forge recipe matches {@code input} loosely. */
    public static boolean isLoose(BrewingRecipe recipe, ItemStack input) {
        return loose(recipe, input);
    }

    /** Whether a plain Forge recipe matched {@code input} by item alone, against the contents its declared input names. */
    static boolean loose(BrewingRecipe recipe, ItemStack input) {
        if (OWN_INPUT_TEST.get(recipe.getClass())) return false;
        Ingredient declared = recipe.getInput();
        if (!declared.isVanilla()) return false;
        boolean named = false;
        for (ItemStack stack : declared.getItems()) {
            if (!stack.is(input.getItem())) continue;
            CompoundTag wanted = stack.getTag();
            if (wanted == null || wanted.isEmpty()) {
                if (stack.getItem() instanceof PotionItem
                        && (!PotionUtils.getMobEffects(input).isEmpty() || !isBaseBottle(input))) {
                    named = true;
                    continue;
                }
                return false;
            }
            named = true;
            if (NbtUtils.compareNbt(wanted, input.getTag(), true)) return false;
        }
        return named;
    }

    private static boolean isBaseBottle(ItemStack input) {
        Potion potion = PotionUtils.getPotion(input);
        return potion == Potions.WATER || potion == Potions.AWKWARD || potion == Potions.MUNDANE || potion == Potions.THICK;
    }

    private RegistryQuery() {}
}
