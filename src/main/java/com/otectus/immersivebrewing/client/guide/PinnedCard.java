package com.otectus.immersivebrewing.client.guide;

import com.otectus.immersivebrewing.client.ClientGuide;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import vazkii.patchouli.api.IComponentRenderContext;

import java.util.ArrayList;
import java.util.List;

/** The pinned checklist (the route the player pinned in the recipe search): its output and what it costs. */
public class PinnedCard extends NotebookCard {
    private transient ClientGuide.Pinned pinned;
    private transient List<ItemStack> costs = List.of();

    @Override
    protected void prepare(IComponentRenderContext context) {
        pinned = ClientGuide.pinned();
        List<ItemStack> out = new ArrayList<>();
        if (pinned != null) for (ClientGuide.PinCost cost : pinned.costs()) out.add(cost.item().copyWithCount(Math.max(1, Math.min(64, cost.count()))));
        costs = out;
    }

    @Override
    protected void draw(GuiGraphics g, IComponentRenderContext context, float partialTick, int mouseX, int mouseY) {
        int top = header(g, context, Component.translatable("book.immersive_brewing.card.pinned"), y);
        if (pinned == null) {
            muted(g, context, Component.translatable("book.immersive_brewing.card.pinned.none"), top);
            return;
        }
        ItemStack output = pinned.output().copy();
        context.renderItemStack(g, x, top, mouseX, mouseY, output);
        text(g, context, Component.literal(pinned.servings() + " × ").append(output.getHoverName()), x + 20, top + 4, PAGE_WIDTH - 20,
                context.getTextColor());
        items(g, context, costs, top + 20, mouseX, mouseY);
    }
}
