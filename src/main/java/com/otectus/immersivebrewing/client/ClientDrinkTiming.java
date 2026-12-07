package com.otectus.immersivebrewing.client;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.potion.BrewingMetadata;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/** Observes the composed event duration once; animation never applies quality a second time. */
@EventBusSubscriber(modid = ImmersiveBrewing.MOD_ID, bus = EventBusSubscriber.Bus.GAME, value = Dist.CLIENT)
public final class ClientDrinkTiming {
    private static ItemStack source=ItemStack.EMPTY;
    private static int duration;
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void start(LivingEntityUseItemEvent.Start event) {
        if(event.getEntity()!=Minecraft.getInstance().player)return;
        source=event.getItem().copy(); duration=event.getDuration();
    }
    public static int duration(ItemStack stack, LivingEntity entity) {
        return stack.is(Items.POTION)&&BrewingMetadata.read(stack).isPresent()&&duration>0&&ItemStack.isSameItemSameComponents(source,stack)
                ?duration:stack.getUseDuration(entity);
    }
    private ClientDrinkTiming() {}
}
