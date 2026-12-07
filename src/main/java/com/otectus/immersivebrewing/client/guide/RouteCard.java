package com.otectus.immersivebrewing.client.guide;

import com.otectus.immersivebrewing.client.ServerCatalog;
import com.otectus.immersivebrewing.recipe.InfusionRecipe;
import com.otectus.immersivebrewing.recipe.PlanIndex;
import com.otectus.immersivebrewing.registry.ModRecipeTypes;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.crafting.RecipeHolder;
import vazkii.patchouli.api.IComponentRenderContext;

import java.util.function.UnaryOperator;

/**
 * Whether this server offers a route to a potion ({@code "output": "minecraft:swiftness"}) and how many of its routes are
 * supported: read from the synced recipes and the cached catalog once per display, never searched. The example in the
 * text stays an example; this card says what is true here (a pack may have changed or removed the authored route).
 */
public class RouteCard extends NotebookCard {
    String output;
    private transient ItemStack shown = ItemStack.EMPTY;
    private transient int supported = -1;

    @Override
    protected void resolve(UnaryOperator<vazkii.patchouli.api.IVariable> lookup) {
        output = variable(lookup, output);
    }

    @Override
    protected void prepare(IComponentRenderContext context) {
        ResourceLocation id = output == null ? null : ResourceLocation.tryParse(output);
        Holder<Potion> potion = id == null ? null : BuiltInRegistries.POTION.getHolder(id).orElse(null);
        shown = potion == null ? ItemStack.EMPTY : PotionContents.createItemStack(Items.POTION, potion);
        supported = -1;
        var level = Minecraft.getInstance().level;
        if (potion == null || level == null || !ServerCatalog.ready()) return;
        int n = 0;
        for (RecipeHolder<InfusionRecipe> holder : level.getRecipeManager().getAllRecipesFor(ModRecipeTypes.INFUSION.get())) {
            InfusionRecipe r = holder.value();
            if (r.expectedOutput().potion() == null || !r.expectedOutput().potion().is(potion)) continue;
            PlanIndex.Entry entry = ServerCatalog.entry(holder.id());
            if (entry != null && (entry.status() == PlanIndex.Status.SUPPORTED || entry.status() == PlanIndex.Status.METADATA_ONLY)) n++;
        }
        supported = n;
    }

    @Override
    protected void draw(GuiGraphics g, IComponentRenderContext context, float partialTick, int mouseX, int mouseY) {
        int top = header(g, context, Component.translatable("book.immersive_brewing.card.route"), y);
        if (!shown.isEmpty()) {
            context.renderItemStack(g, x, top, mouseX, mouseY, shown);
            text(g, context, shown.getHoverName(), x + 20, top + 4, PAGE_WIDTH - 20, context.getTextColor());
            top += 20;
        }
        if (supported <= 0) top = muted(g, context, Component.translatable("book.immersive_brewing.card.route.unknown"), top);
        else top = line(g, context, Component.translatable("book.immersive_brewing.card.route.supported", supported), top);
        provenance(g, context, supported >= 0, top + 2);
    }
}
