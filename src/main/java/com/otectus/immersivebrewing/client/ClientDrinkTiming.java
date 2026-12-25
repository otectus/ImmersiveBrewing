package com.otectus.immersivebrewing.client;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.potion.BrewingMetadata;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.entity.living.LivingEntityUseItemEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import org.jetbrains.annotations.Nullable;

/** Observes the composed event duration once; animation never applies quality a second time. */
@Mod.EventBusSubscriber(modid=ImmersiveBrewing.MOD_ID,value=Dist.CLIENT)
public final class ClientDrinkTiming {
    @Nullable
    private static ItemStack source;
    private static int duration;
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void start(LivingEntityUseItemEvent.Start event) {
        if(event.getEntity()!=Minecraft.getInstance().player)return;
        source=event.getItem().copy(); duration=event.getDuration();
    }
    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        source = null;
        duration = 0;
    }
    public static int duration(ItemStack stack) {
        return source!=null&&stack.is(Items.POTION)&&BrewingMetadata.read(stack).isPresent()&&duration>0&&ItemStack.isSameItemSameTags(source,stack)
                ?duration:stack.getUseDuration();
    }
    public static float adjustEatRatio(float ratio, ItemStack stack) {
        return computeAdjustedEatRatio(ratio, stack.getUseDuration(), duration(stack));
    }
    public static float computeAdjustedEatRatio(float ratio, int baseUseDuration, int composedDuration) {
        if (!Float.isFinite(ratio) || baseUseDuration <= 0 || composedDuration <= 0 || composedDuration == baseUseDuration) {
            return ratio;
        }
        return Mth.clamp(ratio * ((float) baseUseDuration / (float) composedDuration), 0.0F, 1.0F);
    }
    private ClientDrinkTiming() {}
}
