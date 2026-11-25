package com.otectus.immersivebrewing.client.guide;

import com.otectus.immersivebrewing.client.ServerCatalog;
import com.otectus.immersivebrewing.recipe.PlanIndex;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import vazkii.patchouli.api.IComponentRenderContext;

/**
 * The server's recipe catalog as this client received it: how many routes are supported, metadata-only, excluded and
 * unsupported. Counts come from the cached report ({@code ServerCatalog}); nothing is searched or requested from here.
 */
public class CatalogCard extends NotebookCard {
    protected transient int[] counts = new int[PlanIndex.Status.values().length];
    protected transient int generation = Integer.MIN_VALUE;

    protected void count() {
        if (generation == ServerCatalog.generation()) return;
        counts = new int[PlanIndex.Status.values().length];
        for (PlanIndex.Entry entry : ServerCatalog.entries()) counts[entry.status().ordinal()]++;
        generation = ServerCatalog.generation();
    }

    @Override
    protected void draw(GuiGraphics g, IComponentRenderContext context, float partialTick, int mouseX, int mouseY) {
        int top = header(g, context, Component.translatable(title()), y);
        if (!ServerCatalog.ready()) {
            muted(g, context, Component.translatable("book.immersive_brewing.card.catalog.syncing"), top);
            return;
        }
        count();
        top = line(g, context, Component.translatable("book.immersive_brewing.card.catalog.counts", counts[PlanIndex.Status.SUPPORTED.ordinal()],
                counts[PlanIndex.Status.METADATA_ONLY.ordinal()], counts[PlanIndex.Status.EXCLUDED.ordinal()],
                counts[PlanIndex.Status.UNSUPPORTED.ordinal()]), top) + 2;
        if (ServerCatalog.arrowConflict()) {
            top = line(g, context, Component.translatable("book.immersive_brewing.card.catalog.arrow").withStyle(ChatFormatting.DARK_RED), top) + 2;
        }
        provenance(g, context, true, top);
    }

    protected String title() {
        return "book.immersive_brewing.card.catalog";
    }
}
