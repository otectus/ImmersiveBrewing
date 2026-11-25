package com.otectus.immersivebrewing.client.guide;

import com.otectus.immersivebrewing.config.ServerConfig;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import vazkii.patchouli.api.IComponentRenderContext;

import java.util.Locale;

/** The quality formula, the grades and this server's duration and drinking-time settings. */
public class QualityCard extends NotebookCard {
    @Override
    protected void draw(GuiGraphics g, IComponentRenderContext context, float partialTick, int mouseX, int mouseY) {
        int top = header(g, context, Component.translatable("book.immersive_brewing.card.quality"), y);
        top = line(g, context, Component.translatable("book.immersive_brewing.card.quality.formula"), top) + 2;
        top = line(g, context, Component.translatable("book.immersive_brewing.card.quality.grades"), top) + 2;
        boolean live = ServerConfig.SPEC.isLoaded();
        double min = ServerConfig.get(ServerConfig.QUALITY_DURATION_MIN), max = ServerConfig.get(ServerConfig.QUALITY_DURATION_MAX);
        top = line(g, context, Component.translatable("book.immersive_brewing.card.quality.duration",
                String.format(Locale.ROOT, "%.2f", min), String.format(Locale.ROOT, "%.2f", max)), top);
        top = line(g, context, Component.translatable("book.immersive_brewing.card.quality.drink",
                yesNo(ServerConfig.get(ServerConfig.QUALITY_AFFECTS_DRINK_TIME))), top) + 2;
        provenance(g, context, live, top);
    }
}
