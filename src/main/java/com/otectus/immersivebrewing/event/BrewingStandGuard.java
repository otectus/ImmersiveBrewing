package com.otectus.immersivebrewing.event;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.config.BrewingMode;
import com.otectus.immersivebrewing.config.ServerConfig;
import com.otectus.immersivebrewing.recipe.CoverageIndex;
import com.otectus.immersivebrewing.network.ModNetwork;
import com.otectus.immersivebrewing.recipe.PlanIndex;
import com.otectus.immersivebrewing.recipe.adapter.RegistryQuery;
import net.minecraft.core.NonNullList;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.BrewingStandMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.alchemy.PotionBrewing;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.brewing.PlayerBrewedPotionEvent;
import net.neoforged.neoforge.event.brewing.PotionBrewEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

/**
 * Replacement mode at the ordinary brewing stand (spec 14).
 */
@EventBusSubscriber(modid = ImmersiveBrewing.MOD_ID, bus = EventBusSubscriber.Bus.GAME)
public final class BrewingStandGuard {

    /** Stand slot layout: bottles 0..2, ingredient 3. */
    public static boolean blocks(NonNullList<ItemStack> items) {
        return blocks(RegistryQuery.activeBrewing(), items);
    }

    public static boolean blocks(PotionBrewing potionBrewing, NonNullList<ItemStack> items) {
        if (ServerConfig.brewingMode() != BrewingMode.REPLACE_COVERED) return false;
        if (items.size() < 4 || items.get(3).isEmpty()) return false;
        return RegistryQuery.withBrewing(potionBrewing, () -> coverage().coversStand(items.get(3), items.get(0), items.get(1), items.get(2)));
    }

    private static CoverageIndex coverage() {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server != null) PlanIndex.get(server.getRecipeManager());
        return CoverageIndex.server();
    }

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.tickCount % 20 != 0) return;
        if (ServerConfig.brewingMode() != BrewingMode.REPLACE_COVERED || !(player.containerMenu instanceof BrewingStandMenu menu)) return;
        NonNullList<ItemStack> items = NonNullList.withSize(4, ItemStack.EMPTY);
        for (int i = 0; i < 4 && i < menu.slots.size(); i++) items.set(i, menu.slots.get(i).getItem());
        if (blocks(player.level().potionBrewing(), items)) {
            ModNetwork.notice(player, Component.translatable("notice.immersive_brewing.stand_covered"), true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onBrew(PotionBrewEvent.Pre event) {
        if (ServerConfig.brewingMode() != BrewingMode.REPLACE_COVERED) return;
        if (event.getLength() < 4) return;
        if (CoverageIndex.server().coversStand(event.getItem(3), event.getItem(0), event.getItem(1), event.getItem(2))) {
            event.setCanceled(true);
        }
    }

    private BrewingStandGuard() {}
}
