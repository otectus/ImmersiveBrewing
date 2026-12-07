package com.otectus.immersivebrewing.event;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.config.ServerConfig;
import com.otectus.immersivebrewing.registry.ModItems;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.village.VillagerTradesEvent;

/**
 * Optional cleric trades (spec 23.4), off by default ({@code enableVillagerTrades}; read when the server starts).
 */
@EventBusSubscriber(modid = ImmersiveBrewing.MOD_ID, bus = EventBusSubscriber.Bus.GAME)
public final class ClericTrades {
    @SubscribeEvent
    public static void onTrades(VillagerTradesEvent event) {
        if (event.getType() != VillagerProfession.CLERIC || !ServerConfig.get(ServerConfig.ENABLE_VILLAGER_TRADES)) return;
        event.getTrades().get(1).add((trader, random) -> new MerchantOffer(new ItemCost(Items.EMERALD, 4),
                new ItemStack(ModItems.BREWERS_NOTEBOOK.get()), 4, 5, 0.05F));
        event.getTrades().get(2).add((trader, random) -> new MerchantOffer(new ItemCost(Items.EMERALD, 2),
                new ItemStack(Items.NETHER_WART, 3), 12, 5, 0.05F));
        event.getTrades().get(3).add((trader, random) -> new MerchantOffer(new ItemCost(Items.EMERALD, 5),
                PotionContents.createItemStack(Items.POTION, Potions.SWIFTNESS), 4, 10, 0.05F));
    }

    private ClericTrades() {}
}
