package com.otectus.immersivebrewing.client.guide;

import com.otectus.immersivebrewing.client.ClientGuide;
import com.otectus.immersivebrewing.potion.Grade;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import vazkii.patchouli.api.IComponentRenderContext;

import java.util.List;

/**
 * The player's last batch from their journal (kept by the server, at most 32): output, servings, grade and the scores that
 * made it. Only this player's own history is shown. Inspecting, selecting and repeating happen in the workspace.
 */
public class JournalCard extends NotebookCard {
    private transient ClientGuide.History last;
    private transient int count;

    @Override
    protected void prepare(IComponentRenderContext context) {
        List<ClientGuide.History> history = ClientGuide.history();
        count = history.size();
        last = history.isEmpty() ? null : history.get(0);
    }

    @Override
    protected void draw(GuiGraphics g, IComponentRenderContext context, float partialTick, int mouseX, int mouseY) {
        int top = header(g, context, Component.translatable("book.immersive_brewing.card.journal"), y);
        if (last == null) {
            muted(g, context, Component.translatable("book.immersive_brewing.card.journal.none"), top);
            return;
        }
        ItemStack output = last.output().copy();
        context.renderItemStack(g, x, top, mouseX, mouseY, output);
        text(g, context, Component.literal(last.servings() + " × ").append(output.getHoverName()), x + 20, top + 4, PAGE_WIDTH - 20,
                context.getTextColor());
        top += 20;
        Grade grade = Grade.of(last.quality());
        top = line(g, context, Component.translatable("notebook.immersive_brewing.last.scores", last.quality() + " " + grade.symbol(),
                last.extraction(), last.control()), top) + 2;
        muted(g, context, Component.translatable("book.immersive_brewing.card.journal.recent", count), top);
    }
}
