package com.otectus.immersivebrewing.recipe.adapter;

import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.PotionItem;
import net.minecraft.world.item.alchemy.PotionBrewing;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.crafting.Ingredient;
import net.neoforged.neoforge.common.brewing.BrewingRecipe;
import net.neoforged.neoforge.common.brewing.IBrewingRecipe;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;
import java.util.function.Supplier;

/**
 * One brewing registry query against 1.21.1's instance-based {@link PotionBrewing}.
 * Note: {@link PotionBrewing#hasMix(ItemStack, ItemStack)} takes {@code (input, ingredient)} whereas
 * {@link PotionBrewing#mix(ItemStack, ItemStack)} takes {@code (ingredient, input)}.
 */
public final class RegistryQuery {
    public record Result(ItemStack output, boolean loose) {
        static final Result NONE = new Result(ItemStack.EMPTY, false);

        public boolean found() {
            return !output.isEmpty();
        }
    }

    private static final ThreadLocal<PotionBrewing> OVERRIDE = new ThreadLocal<>();
    private static volatile Supplier<@Nullable PotionBrewing> clientBrewingSupplier = () -> null;
    private static volatile @Nullable PotionBrewing fallbackBrewing;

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

    public static void setClientBrewingSupplier(Supplier<@Nullable PotionBrewing> supplier) {
        clientBrewingSupplier = supplier;
    }

    public static <T> T withBrewing(@Nullable PotionBrewing brewing, Supplier<T> action) {
        PotionBrewing prev = OVERRIDE.get();
        if (brewing != null) OVERRIDE.set(brewing);
        else OVERRIDE.remove();
        try {
            return action.get();
        } finally {
            if (prev != null) OVERRIDE.set(prev);
            else OVERRIDE.remove();
        }
    }

    public static PotionBrewing activeBrewing() {
        PotionBrewing override = OVERRIDE.get();
        if (override != null) return override;
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server != null) return server.potionBrewing();
        PotionBrewing client = clientBrewingSupplier.get();
        if (client != null) return client;
        PotionBrewing fallback = fallbackBrewing;
        if (fallback == null) {
            fallback = PotionBrewing.bootstrap(FeatureFlags.VANILLA_SET,
                    RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY));
            fallbackBrewing = fallback;
        }
        return fallback;
    }

    /** Queries count-1 stacks, as a brewing stand slot holds them. */
    public static Result query(ItemStack input, ItemStack ingredient) {
        return query(activeBrewing(), input, ingredient);
    }

    public static Result query(PotionBrewing brewing, ItemStack input, ItemStack ingredient) {
        if (input.isEmpty() || ingredient.isEmpty()) return Result.NONE;
        if (!brewing.hasMix(input, ingredient)) return Result.NONE;
        ItemStack output = brewing.mix(ingredient, input);
        if (output.isEmpty() || output == input) return Result.NONE;
        for (IBrewingRecipe recipe : brewing.getRecipes()) {
            if (recipe instanceof BrewingRecipe finite && (!finite.isInput(input) || !finite.isIngredient(ingredient))) continue;
            if (recipe.getOutput(input, ingredient).isEmpty()) continue;
            return new Result(output, recipe instanceof BrewingRecipe finite && loose(finite, input));
        }
        return new Result(output, false);
    }

    /** Public helper for coverage tests: whether a plain NeoForge recipe matches {@code input} loosely. */
    public static boolean isLoose(BrewingRecipe recipe, ItemStack input) {
        return loose(recipe, input);
    }

    /** Whether a plain NeoForge BrewingRecipe matched {@code input} by item alone, against the components its declared input names. */
    static boolean loose(BrewingRecipe recipe, ItemStack input) {
        if (OWN_INPUT_TEST.get(recipe.getClass())) return false;
        Ingredient declared = recipe.getInput();
        if (declared.isCustom()) return false;
        boolean named = false;
        for (ItemStack stack : declared.getItems()) {
            if (!stack.is(input.getItem())) continue;
            DataComponentPatch patch = stack.getComponentsPatch();
            PotionContents wantedPotion = stack.get(DataComponents.POTION_CONTENTS);
            boolean hasNamedContents = (wantedPotion != null && !wantedPotion.equals(PotionContents.EMPTY)) || !patch.isEmpty();
            if (!hasNamedContents) {
                if (stack.getItem() instanceof PotionItem
                        && (com.otectus.immersivebrewing.potion.PotionContentsService.hasEffects(input) || !isBaseBottle(input))) {
                    named = true;
                    continue;
                }
                return false;
            }
            named = true;
            if (Objects.equals(patch, input.getComponentsPatch())) return false;
        }
        return named;
    }

    private static boolean isBaseBottle(ItemStack input) {
        return com.otectus.immersivebrewing.potion.PotionContentsService.potionHolder(input)
                .map(h -> h.is(Potions.WATER) || h.is(Potions.AWKWARD) || h.is(Potions.MUNDANE) || h.is(Potions.THICK))
                .orElse(false);
    }

    private RegistryQuery() {}
}
