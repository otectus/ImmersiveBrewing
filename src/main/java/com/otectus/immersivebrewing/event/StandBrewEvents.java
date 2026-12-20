package com.otectus.immersivebrewing.event;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.potion.BrewingMetadata;
import com.otectus.immersivebrewing.potion.PotionContentsService;
import com.otectus.immersivebrewing.potion.QualityInheritance;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.PotionItem;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.brewing.PotionBrewEvent;

import java.util.Objects;
import java.util.Optional;

/**
 * Graded potions brewed further in an ordinary brewing stand (spec 12.3). Vanilla mixing builds fresh stacks and would
 * drop the metadata, which would also reset the purification count. Pre and Post fire synchronously inside one
 * {@code doBrew}, so the bottles seen in Pre are matched to the results in Post: a container-only conversion (different
 * valid container item, identical canonical contents) keeps the quality; any other change keeps lineage and
 * purification but can not exceed the baseline.
 */
@EventBusSubscriber(modid = ImmersiveBrewing.MOD_ID, bus = EventBusSubscriber.Bus.GAME)
public final class StandBrewEvents {
    private static final ThreadLocal<ItemStack[]> BEFORE = new ThreadLocal<>();

    public static boolean isContainerOnlyConversion(ItemStack in, ItemStack out) {
        if (in.isEmpty() || out.isEmpty() || in.getItem() == out.getItem()) return false;
        if (!(in.getItem() instanceof PotionItem) || !(out.getItem() instanceof PotionItem)) return false;
        // Vanilla mixing builds a fresh stack and drops a custom name (display), so cosmetic display data is not contents.
        return Objects.equals(PotionContentsService.potionKey(in), PotionContentsService.potionKey(out))
                && PotionContentsService.sameContentsIgnoringDisplay(in, out);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onPre(PotionBrewEvent.Pre event) {
        if (event.isCanceled()) {
            BEFORE.remove();
            return;
        }
        ItemStack[] before = new ItemStack[3];
        boolean any = false;
        for (int i = 0; i < 3 && i < event.getLength(); i++) {
            before[i] = event.getItem(i).copy();
            any |= BrewingMetadata.read(before[i]).isPresent();
        }
        if (any) BEFORE.set(before);
        else BEFORE.remove();
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onPost(PotionBrewEvent.Post event) {
        ItemStack[] before = BEFORE.get();
        BEFORE.remove();
        if (before == null) return;
        for (int i = 0; i < 3 && i < event.getLength(); i++) {
            ItemStack in = before[i];
            ItemStack out = event.getItem(i);
            if (in == null || in.isEmpty() || out.isEmpty() || BrewingMetadata.read(out).isPresent()) continue;
            Optional<BrewingMetadata> meta = BrewingMetadata.read(in);
            if (meta.isEmpty()) continue;
            boolean sameContents = isContainerOnlyConversion(in, out);
            BrewingMetadata.write(out, QualityInheritance.passThrough(meta.get(), sameContents));
        }
    }

    private StandBrewEvents() {}
}
