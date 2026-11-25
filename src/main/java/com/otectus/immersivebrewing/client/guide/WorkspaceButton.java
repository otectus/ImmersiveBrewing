package com.otectus.immersivebrewing.client.guide;

import com.otectus.immersivebrewing.client.screen.NotebookScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import vazkii.patchouli.api.IComponentRenderContext;

import java.util.function.UnaryOperator;

/**
 * "Open in the workspace": opens the Notebook's operational screen at one of its pages ({@code "workspace": "recipes"}), with its
 * live search, favourites, journal actions, compatibility report or practice. The workspace's productive actions (select at
 * a station, repeat a setup, practise) keep their own server checks; this button only navigates.
 */
public class WorkspaceButton extends NotebookCard {
    String workspace;

    @Override
    protected void resolve(UnaryOperator<vazkii.patchouli.api.IVariable> lookup) {
        workspace = variable(lookup, workspace);
    }

    @Override
    public void onDisplayed(IComponentRenderContext context) {
        String target = workspace;
        Button button = Button.builder(Component.translatable("book.immersive_brewing.workspace"),
                        b -> Minecraft.getInstance().setScreen(NotebookScreen.at(target)))
                .bounds(x, y, PAGE_WIDTH, 20)
                .tooltip(Tooltip.create(Component.translatable("book.immersive_brewing.workspace.tooltip")))
                .build();
        context.addWidget(button, this.page);
    }

    @Override
    protected void draw(GuiGraphics graphics, IComponentRenderContext context, float partialTick, int mouseX, int mouseY) {}
}
