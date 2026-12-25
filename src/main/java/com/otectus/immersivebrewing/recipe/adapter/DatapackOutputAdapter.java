package com.otectus.immersivebrewing.recipe.adapter;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.api.BrewingAdapter;
import com.otectus.immersivebrewing.data.BrewingDefinitions;
import com.otectus.immersivebrewing.data.KettleOutputDefinition;
import com.otectus.immersivebrewing.data.KettleOutputs;
import com.otectus.immersivebrewing.potion.PotionContentsService;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * Opt-in Kettle adapter ({@code immersive_brewing:datapack_output}, v1) backed exclusively by validated server
 * {@link KettleOutputDefinition}s under {@code data/<ns>/immersive_brewing/kettle_outputs/}.
 *
 * <p>{@link #applies(ItemStack, ItemStack)} always returns {@code false} so contextual tray discovery is untouched;
 * only {@link com.otectus.immersivebrewing.recipe.InfusionRecipe}s explicitly naming this adapter invoke it, and
 * {@link com.otectus.immersivebrewing.recipe.PlanIndex} never adds its steps to vanilla brewing-stand replacement
 * coverage.
 */
public final class DatapackOutputAdapter implements BrewingAdapter {
    public static final ResourceLocation ID = ImmersiveBrewing.id("datapack_output");
    public static final int VERSION = 1;

    @Override
    public ResourceLocation id() {
        return ID;
    }

    @Override
    public int version() {
        return VERSION;
    }

    @Override
    public int priority() {
        return -100;
    }

    @Override
    public boolean applies(ItemStack input, ItemStack ingredient) {
        return false;
    }

    @Nullable
    public static KettleOutputDefinition findDefinition(ItemStack input, ItemStack ingredient) {
        return KettleOutputs.find(input, ingredient, BrewingDefinitions.server());
    }

    public static ItemStack extraRemainderForStep(ResourceLocation adapterId, ItemStack before, Item reagent) {
        if (!ID.equals(adapterId)) return ItemStack.EMPTY;
        KettleOutputDefinition def = findDefinition(before, new ItemStack(reagent));
        if (def == null) return ItemStack.EMPTY;
        ItemStack rem = def.buildRemainderStack();
        return KettleOutputDefinition.isSafeOutputStack(rem) ? rem : ItemStack.EMPTY;
    }

    public static boolean isNeutralQualityStep(ResourceLocation adapterId, ItemStack before, Item reagent) {
        if (!ID.equals(adapterId)) return false;
        KettleOutputDefinition def = findDefinition(before, new ItemStack(reagent));
        return def != null && def.qualityMode() == KettleOutputDefinition.QualityMode.NEUTRAL;
    }

    @Override
    public Preview preview(ItemStack input, ItemStack ingredient) {
        if (input.isEmpty() || ingredient.isEmpty()) {
            return Preview.unsupported("plan.immersive_brewing.unsupported.empty");
        }
        ItemStack canonicalInput = PotionContentsService.canonical(input).copyWithCount(1);
        KettleOutputDefinition def = KettleOutputs.find(canonicalInput, ingredient.copyWithCount(1), BrewingDefinitions.server());
        if (def == null) {
            return Preview.unsupported("plan.immersive_brewing.unsupported.no_kettle_output");
        }
        ItemStack out = def.buildResultStack();
        if (!KettleOutputDefinition.isSafeOutputStack(out)) {
            return Preview.unsupported("plan.immersive_brewing.unsupported.unsafe_output");
        }
        if (PotionContentsService.sameCanonical(out, canonicalInput) && out.getCount() == 1) {
            return Preview.unsupported("plan.immersive_brewing.unsupported.no_change");
        }
        return Preview.of(out);
    }

    @Override
    public BatchPolicy batchPolicy(ItemStack input, ItemStack ingredient) {
        KettleOutputDefinition def = findDefinition(input, ingredient);
        return def != null ? def.batchPolicy() : new BatchPolicy(3, 6, 1, true);
    }

    @Override
    public ItemStack commit(ItemStack input, ItemStack ingredient) {
        Preview p = preview(input, ingredient);
        return p.supported() ? p.output().copyWithCount(1) : ItemStack.EMPTY;
    }

    @Override
    public ContentsPolicy contentsPolicy(ItemStack output) {
        return ContentsPolicy.METADATA_ONLY;
    }
}
