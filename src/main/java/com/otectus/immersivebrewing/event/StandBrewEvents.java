package com.otectus.immersivebrewing.event;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.potion.BrewingMetadata;
import com.otectus.immersivebrewing.potion.PotionContentsService;
import com.otectus.immersivebrewing.potion.QualityInheritance;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.brewing.PotionBrewEvent;

import java.util.Objects;
import java.util.Optional;

/**
 * Graded potions brewed further in an ordinary brewing stand (spec 12.3).
 */
@EventBusSubscriber(modid = ImmersiveBrewing.MOD_ID, bus = EventBusSubscriber.Bus.GAME)
public final class StandBrewEvents {
    private static final ThreadLocal<ItemStack[]> BEFORE = new ThreadLocal<>();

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
            boolean sameContents = Objects.equals(PotionContentsService.potionKey(in), PotionContentsService.potionKey(out));
            BrewingMetadata.write(out, QualityInheritance.passThrough(meta.get(), sameContents));
        }
    }

    private StandBrewEvents() {}
}
