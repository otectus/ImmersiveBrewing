package com.otectus.immersivebrewing.recipe;

import com.otectus.immersivebrewing.potion.BrewingMetadata;
import com.otectus.immersivebrewing.registry.ModRecipeSerializers;
import net.minecraft.core.HolderLookup;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.TippedArrowRecipe;

/**
 * Vanilla's tipped-arrow recipe, unchanged, plus the lingering potion's brewing metadata copied onto the arrows
 * (spec 12.2). Vanilla's {@code assemble} builds a fresh stack from the potion id and custom effects only, which would
 * drop the metadata. This mod's data overrides {@code minecraft:tipped_arrow} with this serializer; a startup check
 * reports when another pack replaced the override (docs/COMPATIBILITY.md).
 */
public class BrewingTippedArrowRecipe extends TippedArrowRecipe {
    public BrewingTippedArrowRecipe(CraftingBookCategory category) {
        super(category);
    }

    @Override
    public ItemStack assemble(CraftingInput input, HolderLookup.Provider registries) {
        ItemStack result = super.assemble(input, registries);
        if (result.isEmpty()) return result;
        ItemStack potion = input.getItem(1, 1);
        BrewingMetadata.read(potion).ifPresent(meta -> BrewingMetadata.write(result, meta));
        return result;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return ModRecipeSerializers.TIPPED_ARROW.get();
    }
}
