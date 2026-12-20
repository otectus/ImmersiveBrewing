package com.otectus.immersivebrewing.event;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.config.ServerConfig;
import com.otectus.immersivebrewing.data.BrewingDataLoader;
import com.otectus.immersivebrewing.potion.EffectPolicies;
import com.otectus.immersivebrewing.recipe.PlanIndex;
import net.minecraft.server.MinecraftServer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

/**
 * Config events on the mod bus (spec 23.1).
 */
@EventBusSubscriber(modid = ImmersiveBrewing.MOD_ID, bus = EventBusSubscriber.Bus.MOD)
public final class ConfigEvents {
    @SubscribeEvent
    public static void onConfigLoad(ModConfigEvent.Loading event) {
        handleServerConfigChange(event);
    }

    @SubscribeEvent
    public static void onConfigReload(ModConfigEvent.Reloading event) {
        handleServerConfigChange(event);
    }

    private static void handleServerConfigChange(ModConfigEvent event) {
        if (!ServerConfig.is(event.getConfig())) return;
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) {
            EffectPolicies.invalidate();
            PlanIndex.invalidate();
            com.otectus.immersivebrewing.data.BrewingDefinitions.clientChanged.run();
            return;
        }
        server.execute(() -> {
            BrewingDataLoader.applyServerConfig();
            EffectPolicies.invalidate();
            PlanIndex.invalidate();
            for (var player : server.getPlayerList().getPlayers()) com.otectus.immersivebrewing.network.ModNetwork.syncDefinitions(
                    player, com.otectus.immersivebrewing.data.BrewingDefinitions.server());
        });
    }

    private ConfigEvents() {}
}
