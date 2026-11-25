package com.otectus.immersivebrewing.client.guide;

import com.otectus.immersivebrewing.data.BrewingDefinitions;
import com.otectus.immersivebrewing.data.ReagentProfile;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import vazkii.patchouli.api.IComponentRenderContext;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.UnaryOperator;

/**
 * One material family ({@code "family": "crystalline"}): how the bowl treats it, its overwork signs, and the reagents that
 * prepare this way on this server (from the synced reagent profiles; the examples follow the real data, so a pack that moves
 * a reagent to another family moves it here too).
 */
public class FamilyCard extends NotebookCard {
    String family;
    private transient List<ItemStack> examples = List.of();
    private transient int generation = Integer.MIN_VALUE;

    @Override
    protected void resolve(UnaryOperator<vazkii.patchouli.api.IVariable> lookup) {
        family = variable(lookup, family);
    }

    @Override
    protected void prepare(IComponentRenderContext context) {
        BrewingDefinitions defs = BrewingDefinitions.client();
        if (defs == null || defs.generation() == generation) return;
        generation = defs.generation();
        Set<Item> found = new LinkedHashSet<>();
        for (ReagentProfile profile : defs.reagentProfiles()) {
            if (profile.preparation() == null || !profile.preparation().mode().serialized().equals(family)) continue;
            for (ResourceLocation id : profile.selector().ids()) {
                Item item = BuiltInRegistries.ITEM.getOptional(id).orElse(Items.AIR);
                if (item != Items.AIR) found.add(item);
                if (found.size() >= 12) break;
            }
        }
        List<ItemStack> out = new ArrayList<>();
        for (Item item : found) out.add(new ItemStack(item));
        examples = out;
    }

    @Override
    protected void draw(GuiGraphics g, IComponentRenderContext context, float partialTick, int mouseX, int mouseY) {
        String f = family == null ? "" : family.toLowerCase(Locale.ROOT);
        int top = header(g, context, Component.translatable("book.immersive_brewing.family." + f + ".name"), y);
        top = line(g, context, Component.translatable("book.immersive_brewing.family." + f + ".how"), top) + 3;
        top = muted(g, context, Component.translatable("book.immersive_brewing.family." + f + ".over"), top) + 4;
        if (examples.isEmpty()) {
            muted(g, context, Component.translatable("book.immersive_brewing.card.family.examples.none"), top);
            return;
        }
        top = muted(g, context, Component.translatable("book.immersive_brewing.card.family.examples", examples.size()), top);
        items(g, context, examples, top, mouseX, mouseY);
    }
}
