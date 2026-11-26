package com.otectus.immersivebrewing.test;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.integration.diegesis.DiegesisPresence;
import net.minecraftforge.event.RegisterGameTestsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * The GameTests that need Diegesis, registered only when it is loaded: it is optional (ADR-6), and a run without it
 * ({@code -PnoDiegesis}) neither loads nor runs them. They name the library's types, and Forge reads every declared method of a
 * {@code @GameTestHolder} class, so they carry no holder annotation of their own: their {@code @GameTest}s name the template
 * namespace instead, and the test names are the same as before.
 */
@Mod.EventBusSubscriber(modid = ImmersiveBrewing.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class DiegesisGameTests {

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        if (!DiegesisPresence.loaded()) {
            ImmersiveBrewing.LOGGER.info("[gametest] Diegesis is not loaded: its GameTests (library boundary, admission, sessions) are not registered");
            return;
        }
        event.register(LibraryIntegrationGameTests.class);
        event.register(DiegesisAdmissionGameTests.class);
        event.register(DiegesisSessionGameTests.class);
    }

    private DiegesisGameTests() {}
}
