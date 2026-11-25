package com.otectus.immersivebrewing.client.guide;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import vazkii.patchouli.api.IComponentRenderContext;

import java.util.function.UnaryOperator;

/**
 * "Watch the demonstration": a real button (keyboard focus, Enter or Space, narration) that opens the lesson in Ponder.
 * Opening a lesson changes nothing in the world and sends nothing to the server. Without Ponder the button is disabled and
 * its tooltip says why. Page JSON: {@code "lesson": "first_brew", "entry": "immersive_brewing:start/first_batch"}.
 */
public class WatchButton extends NotebookCard {
    String lesson;
    @Nullable
    String entry;

    @Override
    protected void resolve(UnaryOperator<vazkii.patchouli.api.IVariable> lookup) {
        lesson = variable(lookup, lesson);
        entry = variable(lookup, entry);
    }

    @Override
    public void onDisplayed(IComponentRenderContext context) {
        Lessons target = Lessons.byId(lesson);
        Component label = Component.translatable("book.immersive_brewing.watch",
                Component.translatable("lesson.immersive_brewing." + (target != null ? target.id() : "first_brew")));
        boolean available = target != null && LessonLauncher.available();
        Button button = Button.builder(label, b -> {
                    if (target != null) NotebookNavigator.watch(target);
                })
                .bounds(x, y, PAGE_WIDTH, 20)
                .tooltip(Tooltip.create(Component.translatable(available ? "book.immersive_brewing.watch.tooltip"
                        : "book.immersive_brewing.watch.unavailable")))
                .build();
        button.active = available;
        context.addWidget(button, page);
    }

    @Override
    protected void draw(GuiGraphics graphics, IComponentRenderContext context, float partialTick, int mouseX, int mouseY) {
        if (Lessons.byId(lesson) == null) {
            text(graphics, context, Component.translatable("book.immersive_brewing.watch.missing", String.valueOf(lesson))
                    .withStyle(ChatFormatting.DARK_RED), x, y + 22, PAGE_WIDTH, context.getTextColor());
        }
    }
}
