package com.otectus.immersivebrewing.client.compat.jei;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.client.screen.Ui;
import com.otectus.immersivebrewing.config.EffectivePolicy;
import com.otectus.immersivebrewing.config.ServerConfig;
import com.otectus.immersivebrewing.recipe.ReclamationRecipe;
import com.otectus.immersivebrewing.registry.ModItems;
import com.otectus.immersivebrewing.workshop.WorkshopTuning;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.IRecipeCategory;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.Locale;

/**
 * Reclamation at the Alembic (§6.4): legal single-count icons with explicit ×N badges where non-stackable,
 * policy-scaled effective duration with fractional seconds when non-integral, and explicit costs and returns.
 */
final class ReclamationCategory implements IRecipeCategory<ReclamationRecipe> {
    static final RecipeType<ReclamationRecipe> TYPE = RecipeType.create(ImmersiveBrewing.MOD_ID, "reclamation", ReclamationRecipe.class);

    private final IDrawable icon;

    ReclamationCategory(IGuiHelper helper) {
        this.icon = helper.createDrawableItemStack(new ItemStack(ModItems.SPENT_ALCHEMICAL_SALT.get()));
    }

    private static int effectiveTicks(ReclamationRecipe recipe) {
        double mult = EffectivePolicy.clientReady()
                ? EffectivePolicy.client().alembicReclaimTimeMultiplier()
                : ServerConfig.alembicReclaimTimeMultiplier();
        return WorkshopTuning.reclaimTicks(recipe.durationTicks(), mult);
    }

    static String formatSeconds(int ticks) {
        return ticks % 20 == 0 ? Integer.toString(ticks / 20) : String.format(Locale.ROOT, "%.1f", ticks / 20.0);
    }

    @Override
    public RecipeType<ReclamationRecipe> getRecipeType() {
        return TYPE;
    }

    @Override
    public Component getTitle() {
        return Component.translatable("jei.immersive_brewing.reclamation");
    }

    @Override
    public int getWidth() {
        return 160;
    }

    @Override
    public int getHeight() {
        return 34 + Ui.lines(Component.translatable("jei.immersive_brewing.reclamation.rule", "999.9", 99999), getWidth() - 4) * 10;
    }

    @Override
    public IDrawable getIcon() {
        return icon;
    }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, ReclamationRecipe recipe, IFocusGroup focuses) {
        int groupSize = recipe.groupSize();
        List<ItemStack> inputs = DistillationCategory.legalExamples(recipe.input(), groupSize);
        var inSlot = builder.addSlot(RecipeIngredientRole.INPUT, 4, 6).addItemStacks(inputs).setStandardSlotBackground();
        if (DistillationCategory.needsExplicitBadge(inputs, groupSize)) {
            inSlot.addRichTooltipCallback((slot, tip) -> tip.add(Component.literal("×" + groupSize).withStyle(ChatFormatting.GRAY)));
        }
        ItemStack res = recipe.result();
        int resLegal = Math.max(1, Math.min(res.getCount(), res.getMaxStackSize()));
        var resSlot = builder.addSlot(RecipeIngredientRole.OUTPUT, 80, 6).addItemStack(res.copyWithCount(resLegal)).setOutputSlotBackground();
        if (resLegal < res.getCount()) {
            resSlot.addRichTooltipCallback((slot, tip) -> tip.add(Component.literal("×" + res.getCount()).withStyle(ChatFormatting.GRAY)));
        }
        ItemStack retBase = new ItemStack(recipe.container());
        int retLegal = Math.max(1, Math.min(groupSize, retBase.getMaxStackSize()));
        var retSlot = builder.addSlot(RecipeIngredientRole.OUTPUT, 110, 6).addItemStack(retBase.copyWithCount(retLegal)).setStandardSlotBackground();
        if (retLegal < groupSize) {
            retSlot.addRichTooltipCallback((slot, tip) -> tip.add(Component.literal("×" + groupSize).withStyle(ChatFormatting.GRAY)));
        }
        builder.addSlot(RecipeIngredientRole.CATALYST, 138, 6).addItemStack(new ItemStack(ModItems.ALEMBIC.get()));
    }

    @Override
    public void draw(ReclamationRecipe recipe, IRecipeSlotsView view, GuiGraphics g, double mouseX, double mouseY) {
        int groupSize = recipe.groupSize();
        if (groupSize > 1 && recipe.input().itemList().stream().anyMatch(i -> i.getMaxStackSize(new ItemStack(i)) < groupSize)) {
            DistillationCategory.drawCountBadge(g, 4, 6, groupSize);
        }
        if (recipe.result().getCount() > recipe.result().getMaxStackSize()) {
            DistillationCategory.drawCountBadge(g, 80, 6, recipe.result().getCount());
        }
        if (groupSize > 1 && recipe.container().getMaxStackSize(new ItemStack(recipe.container())) < groupSize) {
            DistillationCategory.drawCountBadge(g, 110, 6, groupSize);
        }
        JeiDraw.arrow(g, 40, 9);
        int ticks = effectiveTicks(recipe);
        Ui.wrapped(g, Component.translatable("jei.immersive_brewing.reclamation.rule", formatSeconds(ticks), recipe.fuelCharges()),
                2, 30, getWidth() - 4, 0xFF404040);
    }
}
