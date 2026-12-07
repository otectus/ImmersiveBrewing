package com.otectus.immersivebrewing.client.guide;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import vazkii.patchouli.api.IComponentRenderContext;
import vazkii.patchouli.api.ICustomComponent;
import vazkii.patchouli.api.IVariable;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.UnaryOperator;

/**
 * The base of the Notebook's live cards (Patchouli custom components, built from page JSON with Gson). Fields read from JSON
 * are plain; everything computed at runtime is {@code transient}, and never a reference to a live world object that would be
 * serialized. Cards read only what the client already has: the server catalog it was sent ({@code ServerCatalog}), the synced
 * server config, the synced brewing definitions, the player's own guide data ({@code ClientGuide}) and the key bindings.
 * Reading a card never queries the server, searches recipes, stages, moves or awards anything; anything costly is computed
 * once when the page is displayed ({@link #prepare}), not in {@link #render}.
 *
 * <p>A card that can not draw (a resource pack's broken page) logs once and shows a short explanation, so the rest of the
 * entry stays readable.</p>
 */
public abstract class NotebookCard implements ICustomComponent {
    public static final int PAGE_WIDTH = 116;
    public static final int PAGE_HEIGHT = 156;
    public static final int MUTED = 0xFF6F6253;
    private static final Set<String> REPORTED = new HashSet<>();

    protected transient int x;
    protected transient int y;
    protected transient int page;
    private transient boolean failed;

    @Override
    public void build(int componentX, int componentY, int pageNum) {
        x = componentX;
        y = componentY;
        page = pageNum;
    }

    @Override
    public void onVariablesAvailable(UnaryOperator<IVariable> lookup, HolderLookup.Provider registries) {
        resolve(lookup);
    }

    /** Resolves {@code #variables} of the template in the card's string fields. */
    protected void resolve(UnaryOperator<IVariable> lookup) {}

    protected static String variable(UnaryOperator<IVariable> lookup, @Nullable String value) {
        if (value == null || value.isEmpty()) return value;
        try {
            return lookup.apply(IVariable.wrap(value)).asString(value);
        } catch (RuntimeException e) {
            return value;
        }
    }

    @Override
    public void onDisplayed(IComponentRenderContext context) {
        try {
            prepare(context);
        } catch (RuntimeException e) {
            fail(e);
        }
    }

    /** Computes what the card shows (once per display: the page opened or the book reloaded). */
    protected void prepare(IComponentRenderContext context) {}

    @Override
    public final void render(GuiGraphics graphics, IComponentRenderContext context, float partialTick, int mouseX, int mouseY) {
        if (failed) {
            text(graphics, context, Component.translatable("book.immersive_brewing.card.unavailable"), x, y, PAGE_WIDTH, context.getTextColor());
            return;
        }
        try {
            draw(graphics, context, partialTick, mouseX, mouseY);
        } catch (RuntimeException e) {
            fail(e);
        }
    }

    private void fail(RuntimeException e) {
        failed = true;
        if (REPORTED.add(getClass().getSimpleName())) {
            ImmersiveBrewing.LOGGER.error("Immersive Brewing: Notebook card {} could not be drawn; an explanation is shown instead",
                    getClass().getSimpleName(), e);
        }
    }

    protected abstract void draw(GuiGraphics graphics, IComponentRenderContext context, float partialTick, int mouseX, int mouseY);

    protected static Font font() {
        return Minecraft.getInstance().font;
    }

    /** Wrapped text in the book's font; returns the y below it. */
    protected static int text(GuiGraphics graphics, IComponentRenderContext context, Component text, int left, int top, int width, int color) {
        List<FormattedCharSequence> lines = font().split(text.copy().withStyle(context.getFont()), width);
        for (FormattedCharSequence line : lines) {
            graphics.drawString(font(), line, left, top, color, false);
            top += 9;
        }
        return top;
    }

    protected int line(GuiGraphics graphics, IComponentRenderContext context, Component text, int top) {
        return text(graphics, context, text, x, top, PAGE_WIDTH, context.getTextColor());
    }

    protected int muted(GuiGraphics graphics, IComponentRenderContext context, Component text, int top) {
        return text(graphics, context, text, x, top, PAGE_WIDTH, MUTED);
    }

    /** A bold header in the book's header colour; returns the y below it. */
    protected int header(GuiGraphics graphics, IComponentRenderContext context, Component text, int top) {
        return text(graphics, context, text.copy().withStyle(ChatFormatting.BOLD), x, top, PAGE_WIDTH, context.getHeaderColor()) + 2;
    }

    /** "Live: this server's data" or "Example": where what the card shows comes from. */
    protected int provenance(GuiGraphics graphics, IComponentRenderContext context, boolean live, int top) {
        Component label = Component.translatable(live ? "book.immersive_brewing.card.live" : "book.immersive_brewing.card.example")
                .withStyle(ChatFormatting.ITALIC);
        return muted(graphics, context, label, top);
    }

    /** A row of item icons (display copies, never inventory), with their names as hover text. */
    protected int items(GuiGraphics graphics, IComponentRenderContext context, List<ItemStack> stacks, int top, int mouseX, int mouseY) {
        int left = x;
        for (ItemStack stack : stacks) {
            if (left + 16 > x + PAGE_WIDTH) {
                left = x;
                top += 18;
            }
            context.renderItemStack(graphics, left, top, mouseX, mouseY, stack);
            left += 18;
        }
        return stacks.isEmpty() ? top : top + 18;
    }

    protected static Component yesNo(boolean value) {
        return Component.translatable(value ? "book.immersive_brewing.card.yes" : "book.immersive_brewing.card.no");
    }
}
