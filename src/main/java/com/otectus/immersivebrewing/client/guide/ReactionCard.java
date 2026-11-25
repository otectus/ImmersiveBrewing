package com.otectus.immersivebrewing.client.guide;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import vazkii.patchouli.api.IComponentRenderContext;

import java.util.Locale;
import java.util.function.UnaryOperator;

/**
 * One reaction family ({@code "family": "light_foam"}): the cue the surface shows, the treatment that helps and, where the
 * family names it, the paddle posture (batches started from 1.2 on). Words, not colours: every cue is described.
 */
public class ReactionCard extends NotebookCard {
    String family;

    @Override
    protected void resolve(UnaryOperator<vazkii.patchouli.api.IVariable> lookup) {
        family = variable(lookup, family);
    }

    @Override
    protected void draw(GuiGraphics g, IComponentRenderContext context, float partialTick, int mouseX, int mouseY) {
        String f = family == null ? "" : family.toLowerCase(Locale.ROOT);
        String base = "book.immersive_brewing.reaction." + f;
        int top = header(g, context, Component.translatable(base + ".name"), y);
        top = muted(g, context, Component.translatable("book.immersive_brewing.card.reaction.cue"), top);
        top = line(g, context, Component.translatable(base + ".cue"), top) + 3;
        top = muted(g, context, Component.translatable("book.immersive_brewing.card.reaction.treat"), top);
        top = line(g, context, Component.translatable(base + ".treat"), top) + 3;
        if (I18n.exists(base + ".posture")) {
            top = muted(g, context, Component.translatable("book.immersive_brewing.card.reaction.posture"), top);
            line(g, context, Component.translatable(base + ".posture"), top);
        }
    }
}
