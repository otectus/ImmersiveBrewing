package com.otectus.immersivebrewing.client.presentation;

import com.otectus.immersivebrewing.client.presentation.anim.BrewerPoses;
import com.otectus.immersivebrewing.client.presentation.geo.BrewingRigs;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

/**
 * Client wiring of the presentation libraries (ADR-7): the GeckoLib rigs (resource reload, forgetting a world) and the
 * brewer's body poses on playerAnimator (the per-player layer factory, the tick that picks clips, accepted effects), the latter
 * only when playerAnimator runs ({@link OptionalLibraries}). Reached only from {@code ClientSetup}.
 */
public final class Presentation {
    public static void init(IEventBus modBus) {
        modBus.addListener(Presentation::onClientSetup);
        modBus.addListener(Presentation::onReloadListeners);
        if (OptionalLibraries.bodyPoses()) MinecraftForge.EVENT_BUS.addListener(BrewerPoses::onClientTick);
        MinecraftForge.EVENT_BUS.addListener(Presentation::onLogout);
    }

    private static void onClientSetup(FMLClientSetupEvent event) {
        if (OptionalLibraries.bodyPoses()) event.enqueueWork(BrewerPoses::register);
    }

    private static void onReloadListeners(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((barrier, manager, prep, apply, prepExec, applyExec) ->
                barrier.wait(null).thenRunAsync(() -> {
                    BrewingRigs.reload();
                    if (OptionalLibraries.bodyPoses()) BrewerPoses.reload();
                }, applyExec));
    }

    /** An accepted station effect (client thread): the body pose of the player it names. */
    public static void effect(com.otectus.immersivebrewing.network.packet.StationEffectEvent event) {
        if (OptionalLibraries.bodyPoses()) BrewerPoses.onEffect(event);
    }

    private static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        if (OptionalLibraries.bodyPoses()) BrewerPoses.reset();
        BrewingRigs.forget();
    }

    private Presentation() {}
}
