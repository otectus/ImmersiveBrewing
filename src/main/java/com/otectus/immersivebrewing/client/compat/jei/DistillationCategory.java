package com.otectus.immersivebrewing.client.compat.jei;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.client.screen.Ui;
import com.otectus.immersivebrewing.config.EffectivePolicy;
import com.otectus.immersivebrewing.config.ServerConfig;
import com.otectus.immersivebrewing.recipe.DistillationRecipe;
import com.otectus.immersivebrewing.recipe.PotionMatcher;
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
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;

/**
 * Purification at the Alembic (§6.4): legal single-count icons with explicit ×N badges where non-stackable,
 * policy-clamped effective yield and quality cap, and explicit costs and returns.
 */
final class DistillationCategory implements IRecipeCategory<DistillationRecipe> {
    static final RecipeType<DistillationRecipe> TYPE = RecipeType.create(ImmersiveBrewing.MOD_ID, "distillation", DistillationRecipe.class);

    private final IDrawable icon;

    DistillationCategory(IGuiHelper helper) {
        this.icon = helper.createDrawableItemStack(new ItemStack(ModItems.ALEMBIC.get()));
    }

    /** Produces legal stacks capped at each item's maxStackSize (always 1 for non-stackable potions, paired with an explicit ×N badge). */
    static List<ItemStack> legalExamples(PotionMatcher matcher, int desiredCount) {
        List<ItemStack> out = new ArrayList<>();
        for (Item item : matcher.itemList()) {
            int legalCount = Math.max(1, Math.min(desiredCount, item.getMaxStackSize(new ItemStack(item))));
            for (Potion potion : ForgeRegistries.POTIONS) {
                ItemStack stack = PotionUtils.setPotion(new ItemStack(item, legalCount), potion);
                if (matcher.matches(stack)) out.add(stack);
            }
        }
        return out;
    }

    static boolean needsExplicitBadge(List<ItemStack> examples, int count) {
        if (count <= 1) return false;
        return examples.stream().anyMatch(s -> s.getCount() < count);
    }

    static void drawCountBadge(GuiGraphics g, int slotX, int slotY, int count) {
        if (count <= 1) return;
        var font = Minecraft.getInstance().font;
        String text = "×" + count;
        int w = font.width(text);
        g.pose().pushPose();
        g.pose().translate(0, 0, 200);
        g.drawString(font, text, slotX + 17 - w, slotY + 9, 0xFFFFFFFF, true);
        g.pose().popPose();
    }

    private static int effectiveYield(DistillationRecipe recipe) {
        int maxYield = EffectivePolicy.clientReady()
                ? EffectivePolicy.client().alembicMaxYieldPerGroup()
                : ServerConfig.alembicMaxYieldPerGroup();
        return WorkshopTuning.effectiveYield(recipe.yield(), recipe.groupSize(), maxYield);
    }

    private static int effectiveCap(DistillationRecipe recipe) {
        int cap = EffectivePolicy.clientReady()
                ? EffectivePolicy.client().purificationQualityCap()
                : ServerConfig.get(ServerConfig.PURIFICATION_QUALITY_CAP);
        return Math.min(recipe.qualityCap(), cap);
    }

    @Override
    public RecipeType<DistillationRecipe> getRecipeType() {
        return TYPE;
    }

    @Override
    public Component getTitle() {
        return Component.translatable("jei.immersive_brewing.distillation");
    }

    @Override
    public int getWidth() {
        return 160;
    }

    @Override
    public int getHeight() {
        return 36 + Ui.lines(Component.translatable("jei.immersive_brewing.distillation.rule", 100, 99999), getWidth() - 4) * 10
                + Ui.lines(Component.translatable("jei.immersive_brewing.distillation.once"), getWidth() - 4) * 10;
    }

    @Override
    public IDrawable getIcon() {
        return icon;
    }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, DistillationRecipe recipe, IFocusGroup focuses) {
        int groupSize = recipe.groupSize();
        int yield = effectiveYield(recipe);
        int returned = Math.max(0, groupSize - yield);
        List<ItemStack> in = legalExamples(recipe.input(), groupSize);
        List<ItemStack> out = new ArrayList<>(in.size());
        for (ItemStack s : in) {
            int outCount = Math.max(1, Math.min(yield, s.getMaxStackSize()));
            out.add(s.copyWithCount(outCount));
        }
        var inSlot = builder.addSlot(RecipeIngredientRole.INPUT, 4, 6).addItemStacks(in).setStandardSlotBackground();
        if (needsExplicitBadge(in, groupSize)) {
            inSlot.addRichTooltipCallback((slot, tip) -> tip.add(Component.literal("×" + groupSize).withStyle(ChatFormatting.GRAY)));
        }
        var outSlot = builder.addSlot(RecipeIngredientRole.OUTPUT, 80, 6).addItemStacks(out).setOutputSlotBackground();
        if (needsExplicitBadge(out, yield)) {
            outSlot.addRichTooltipCallback((slot, tip) -> tip.add(Component.literal("×" + yield).withStyle(ChatFormatting.GRAY)));
        }
        if (returned > 0) {
            ItemStack retStack = new ItemStack(recipe.container());
            int retCount = Math.max(1, Math.min(returned, retStack.getMaxStackSize()));
            var retSlot = builder.addSlot(RecipeIngredientRole.OUTPUT, 110, 6).addItemStack(retStack.copyWithCount(retCount))
                    .setStandardSlotBackground();
            if (retCount < returned) {
                retSlot.addRichTooltipCallback((slot, tip) -> tip.add(Component.literal("×" + returned).withStyle(ChatFormatting.GRAY)));
            }
        }
        builder.addSlot(RecipeIngredientRole.CATALYST, 138, 6).addItemStack(new ItemStack(ModItems.ALEMBIC.get()));
        builder.createFocusLink(inSlot, outSlot);
    }

    @Override
    public void draw(DistillationRecipe recipe, IRecipeSlotsView view, GuiGraphics g, double mouseX, double mouseY) {
        int groupSize = recipe.groupSize();
        int yield = effectiveYield(recipe);
        int returned = Math.max(0, groupSize - yield);
        // Explicit ×N badges when items are non-stackable so no illegal count>1 potion stack is ever built (§6.4).
        if (groupSize > 1 && recipe.input().itemList().stream().anyMatch(i -> i.getMaxStackSize(new ItemStack(i)) < groupSize)) {
            drawCountBadge(g, 4, 6, groupSize);
        }
        if (yield > 1 && recipe.input().itemList().stream().anyMatch(i -> i.getMaxStackSize(new ItemStack(i)) < yield)) {
            drawCountBadge(g, 80, 6, yield);
        }
        if (returned > 1 && recipe.container().getMaxStackSize(new ItemStack(recipe.container())) < returned) {
            drawCountBadge(g, 110, 6, returned);
        }
        JeiDraw.arrow(g, 40, 9);
        int cap = effectiveCap(recipe);
        int y = 32 + Ui.wrapped(g, Component.translatable("jei.immersive_brewing.distillation.rule", cap, recipe.fuelCharges()),
                2, 30, getWidth() - 4, 0xFF404040);
        Ui.wrapped(g, Component.translatable("jei.immersive_brewing.distillation.once"), 2, y, getWidth() - 4, 0xFF555555);
    }
}
