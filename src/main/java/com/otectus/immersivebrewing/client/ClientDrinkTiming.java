package com.otectus.immersivebrewing.client;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.potion.BrewingMetadata;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import org.jetbrains.annotations.Nullable;

/** Observes the composed event duration once; animation never applies quality a second time. */
@EventBusSubscriber(modid = ImmersiveBrewing.MOD_ID, bus = EventBusSubscriber.Bus.GAME, value = Dist.CLIENT)
public final class ClientDrinkTiming {
    @Nullable
    private static ItemStack source;
    private static int duration;

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void start(LivingEntityUseItemEvent.Start event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || event.getEntity() != mc.player) return;
        source = event.getItem().copy();
        duration = event.getDuration();
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        source = null;
        duration = 0;
    }

    public static int duration(ItemStack stack, LivingEntity entity) {
        return source != null
                && stack.is(Items.POTION)
                && BrewingMetadata.read(stack).isPresent()
                && duration > 0
                && ItemStack.isSameItemSameComponents(source, stack)
                ? duration
                : stack.getUseDuration(entity);
    }

    public static int duration(ItemStack stack) {
        Minecraft mc = Minecraft.getInstance();
        LivingEntity player = mc != null ? mc.player : null;
        if (player == null) {
            return source != null && duration > 0 ? duration : 32;
        }
        return duration(stack, player);
    }

    public static float adjustEatRatio(float ratio, ItemStack stack, LivingEntity entity) {
        return computeAdjustedEatRatio(ratio, stack.getUseDuration(entity), duration(stack, entity));
    }

    public static float adjustEatRatio(float ratio, ItemStack stack) {
        Minecraft mc = Minecraft.getInstance();
        LivingEntity player = mc != null ? mc.player : null;
        return player != null ? adjustEatRatio(ratio, stack, player) : ratio;
    }

    public static float computeAdjustedEatRatio(float ratio, int baseUseDuration, int composedDuration) {
        if (!Float.isFinite(ratio) || baseUseDuration <= 0 || composedDuration <= 0 || composedDuration == baseUseDuration) {
            return ratio;
        }
        return Mth.clamp(ratio * ((float) baseUseDuration / (float) composedDuration), 0.0F, 1.0F);
    }

    private ClientDrinkTiming() {}
}
