package com.otectus.immersivebrewing.event;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.potion.PotionContentsService;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;

/**
 * Drinking time (spec 11.2).
 */
@EventBusSubscriber(modid = ImmersiveBrewing.MOD_ID, bus = EventBusSubscriber.Bus.GAME)
public final class PotionUseEvents {

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onUseStart(LivingEntityUseItemEvent.Start event) {
        int duration = event.getDuration();
        if (duration <= 0) return;
        int ticks = PotionContentsService.effectiveUseTicks(event.getItem(), duration);
        if (ticks != duration) event.setDuration(ticks);
    }

    private PotionUseEvents() {}
}
