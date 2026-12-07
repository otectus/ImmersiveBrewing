package com.otectus.immersivebrewing.registry;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.recipe.BrewingTippedArrowRecipe;
import com.otectus.immersivebrewing.recipe.DistillationRecipe;
import com.otectus.immersivebrewing.recipe.InfusionRecipe;
import com.otectus.immersivebrewing.recipe.ReclamationRecipe;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.SimpleCraftingRecipeSerializer;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModRecipeSerializers {
    public static final DeferredRegister<RecipeSerializer<?>> RECIPE_SERIALIZERS =
            DeferredRegister.create(Registries.RECIPE_SERIALIZER, ImmersiveBrewing.MOD_ID);

    public static final DeferredHolder<RecipeSerializer<?>, SimpleCraftingRecipeSerializer<BrewingTippedArrowRecipe>> TIPPED_ARROW =
            RECIPE_SERIALIZERS.register("tipped_arrow", () -> new SimpleCraftingRecipeSerializer<>(BrewingTippedArrowRecipe::new));

    public static final DeferredHolder<RecipeSerializer<?>, InfusionRecipe.Serializer> INFUSION =
            RECIPE_SERIALIZERS.register("infusion", InfusionRecipe.Serializer::new);
    public static final DeferredHolder<RecipeSerializer<?>, DistillationRecipe.Serializer> DISTILLATION =
            RECIPE_SERIALIZERS.register("distillation", DistillationRecipe.Serializer::new);
    public static final DeferredHolder<RecipeSerializer<?>, ReclamationRecipe.Serializer> RECLAMATION =
            RECIPE_SERIALIZERS.register("reclamation", ReclamationRecipe.Serializer::new);

    private ModRecipeSerializers() {}
}
