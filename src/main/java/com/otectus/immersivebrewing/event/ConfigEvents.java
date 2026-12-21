package com.otectus.immersivebrewing.event;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.config.CommonConfig;
import com.otectus.immersivebrewing.config.ServerConfig;
import com.otectus.immersivebrewing.data.BrewingDataLoader;
import com.otectus.immersivebrewing.network.ModNetwork;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.config.ModConfigEvent;
import net.minecraftforge.server.ServerLifecycleHooks;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Config events, which Forge posts on the mod bus (spec 23.1, 1.5.0 §4.6).
 * <ul>
 * <li>Common config values freeze on first load and log a pending restart on later reloads without changing active
 * conditions or accessory access.</li>
 * <li>Server config loads and reloads queue a single coalesced task on the owning server thread, skip no-op loads,
 * preflight candidates atomically, and broadcast only committed epoch updates to connected players.</li>
 * <li>Remote client callbacks are never invoked from Forge's server config watcher; clients consume the server's
 * committed {@code EffectivePolicy} snapshot instead.</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = ImmersiveBrewing.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class ConfigEvents {
    private static final AtomicBoolean QUEUED = new AtomicBoolean(false);
    private static volatile boolean pendingLiveReload;

    @SubscribeEvent
    public static void onConfigLoad(ModConfigEvent.Loading event) {
        if (CommonConfig.is(event.getConfig())) {
            CommonConfig.freezeFromSpec();
            return;
        }
        handleServerConfigChange(event, false);
    }

    @SubscribeEvent
    public static void onConfigReload(ModConfigEvent.Reloading event) {
        if (CommonConfig.is(event.getConfig())) {
            CommonConfig.checkPendingRestart();
            return;
        }
        handleServerConfigChange(event, true);
    }

    private static void handleServerConfigChange(ModConfigEvent event, boolean liveReload) {
        if (!ServerConfig.is(event.getConfig())) return;
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) {
            // Do not publish a remote server policy from a client-side config watcher.
            return;
        }
        if (liveReload) pendingLiveReload = true;
        if (!QUEUED.compareAndSet(false, true)) return;
        server.execute(() -> {
            QUEUED.set(false);
            boolean isLive = pendingLiveReload;
            pendingLiveReload = false;
            if (BrewingDataLoader.applyServerConfig(server, isLive, true)) {
                ModNetwork.syncAllPlayers(server, null);
            }
        });
    }

    private ConfigEvents() {}
}
