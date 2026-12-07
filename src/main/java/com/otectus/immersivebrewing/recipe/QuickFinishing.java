package com.otectus.immersivebrewing.recipe;

import com.otectus.immersivebrewing.potion.PotionContentsService;
import com.otectus.immersivebrewing.recipe.adapter.RegistryQuery;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionBrewing;

import java.util.Objects;

/** Container-only proof. A role label alone never authorizes quality preservation. */
public final class QuickFinishing {
    public static boolean containers(ItemStack before, ItemStack after) {
        return before.is(Items.POTION) && after.is(Items.SPLASH_POTION)
                || before.is(Items.SPLASH_POTION) && after.is(Items.LINGERING_POTION);
    }

    public static boolean vanillaWinner(ItemStack before, ItemStack reagent) {
        PotionBrewing brewing = RegistryQuery.activeBrewing();
        ItemStack oneIn = before.copyWithCount(1);
        ItemStack oneReagent = reagent.copyWithCount(1);
        for (var recipe : brewing.getRecipes()) {
            if (!recipe.getOutput(oneIn, oneReagent).isEmpty()) {
                return false;
            }
        }
        return brewing.hasContainerMix(oneIn, oneReagent);
    }

    public static ItemStack preserve(ItemStack before, ItemStack reagent, ItemStack actual) {
        if (!containers(before, actual)
                || !Objects.equals(PotionContentsService.potionKey(before), PotionContentsService.potionKey(actual))) {
            return actual;
        }
        if (!PotionContentsService.sameCanonicalComponents(before, actual)
                && !vanillaWinner(PotionContentsService.canonical(before), reagent)) {
            return actual;
        }
        // Preserve foreign components as well as every quality/provenance field.
        return before.transmuteCopy(actual.getItem(), 1);
    }

    public static boolean eligible(BrewPlan plan) {
        if (plan.steps().isEmpty()) return false;
        for (var s : plan.steps()) {
            if (s.spec().role() != com.otectus.immersivebrewing.minigame.brewing.KettleSetup.Role.CONTAINER
                    || !containers(s.before(), s.after())) return false;
            ItemStack output = preserve(s.before(), new ItemStack(s.reagent()), s.after());
            if (!PotionContentsService.sameCanonicalComponents(s.before(), output)) return false;
        }
        return true;
    }

    private QuickFinishing() {}
}
