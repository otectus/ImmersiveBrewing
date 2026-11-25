package com.otectus.immersivebrewing.client.guide;

import com.otectus.immersivebrewing.client.ClientGuide;
import com.otectus.immersivebrewing.guide.PlayerGuide;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import vazkii.patchouli.api.IComponentRenderContext;

import java.util.List;

/**
 * The player's favourite routes (kept by the server, synced to this client): their outputs as display copies and how many of
 * the sixteen places are used. Selecting or practising one happens in the workspace, where the server re-resolves the exact
 * route against what is staged.
 */
public class FavoritesCard extends NotebookCard {
    private transient List<ItemStack> outputs = List.of();
    private transient int count;

    @Override
    protected void prepare(IComponentRenderContext context) {
        List<ClientGuide.Favorite> favorites = ClientGuide.favorites();
        count = favorites.size();
        outputs = favorites.stream().map(f -> f.output().copy()).filter(s -> !s.isEmpty()).limit(18).toList();
    }

    @Override
    protected void draw(GuiGraphics g, IComponentRenderContext context, float partialTick, int mouseX, int mouseY) {
        int top = header(g, context, Component.translatable("book.immersive_brewing.card.favorites"), y);
        if (count == 0) {
            muted(g, context, Component.translatable("book.immersive_brewing.card.favorites.none"), top);
            return;
        }
        top = line(g, context, Component.translatable("book.immersive_brewing.card.favorites.count", count, PlayerGuide.MAX_FAVORITES), top) + 2;
        items(g, context, outputs, top, mouseX, mouseY);
    }
}
