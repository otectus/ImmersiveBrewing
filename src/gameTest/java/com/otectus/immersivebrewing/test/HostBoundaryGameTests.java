package com.otectus.immersivebrewing.test;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.blockentity.BrewersKettleBlockEntity;
import com.otectus.immersivebrewing.integration.diegesis.DiegesisHost;
import com.otectus.immersivebrewing.integration.diegesis.DiegesisPresence;
import com.otectus.immersivebrewing.integration.diegesis.HostPreference;
import com.otectus.immersivebrewing.interaction.EffectActor;
import com.otectus.immersivebrewing.interaction.WorkshopPresence;
import com.otectus.immersivebrewing.network.ModNetwork;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

/**
 * The library-free half of the presentation host boundary (ADR-6), run with or without Diegesis. Diegesis is optional: a server
 * without it keeps every player on the native host whatever their client asks for, and its boundary ({@code DiegesisHost})
 * never reaches the library, while every working view still opens and closes; with it a player's preference is kept until
 * they log out. Also protocol 7 and effect actors (1.3.0), which do not depend on the library either.
 */
@GameTestHolder(ImmersiveBrewing.MOD_ID)
@PrefixGameTestTemplate(false)
public final class HostBoundaryGameTests {

    @GameTest(template = "empty")
    public static void theHostPreferenceFollowsTheServersLibrary(GameTestHelper h) {
        boolean library = ModList.get().isLoaded("diegesis");
        h.assertTrue(DiegesisPresence.loaded() == library, "DiegesisPresence disagrees with the loader about Diegesis");
        UUID someone = UUID.randomUUID();
        h.assertTrue(HostPreference.of(someone) == HostPreference.Host.NATIVE, "an unknown client must get the native host");
        HostPreference.set(someone, HostPreference.Host.DIEGESIS);
        h.assertTrue(HostPreference.of(someone) == (library ? HostPreference.Host.DIEGESIS : HostPreference.Host.NATIVE),
                library ? "the preference was not kept" : "a server without Diegesis must keep the native host");
        HostPreference.forget(someone);
        h.assertTrue(HostPreference.of(someone) == HostPreference.Host.NATIVE, "a logout must forget the preference");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void aViewOpensAndClosesWhicheverHostItsClientAsksFor(GameTestHelper h) {
        BrewersKettleBlockEntity kettle = TestSupport.kettle(h);
        FakePlayer player = TestSupport.player(h, "AnyHost");
        HostPreference.set(player.getUUID(), HostPreference.Host.DIEGESIS);
        try {
            TestSupport.openView(player, kettle);
            h.assertTrue(WorkshopPresence.at(player, kettle.getBlockPos()), "the working view did not open");
            // The boundary's own entry points: without the library they return at once; with it there is no session to end.
            DiegesisHost.viewClosed(player, kettle.getBlockPos());
            h.assertTrue(WorkshopPresence.at(player, kettle.getBlockPos()), "the boundary ended a view it does not own");
            WorkshopPresence.leave(player, "");
            h.assertFalse(WorkshopPresence.at(player, kettle.getBlockPos()), "the working view did not close");
        } finally {
            HostPreference.forget(player.getUUID());
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void protocolSevenAndEffectActors(GameTestHelper h) {
        h.assertTrue("7".equals(ModNetwork.VERSION), "the 1.3.0 wire changes need protocol 7");
        UUID actor = UUID.randomUUID();
        h.assertTrue(EffectActor.current().equals(EffectActor.NONE), "an actor leaked outside an action");
        UUID seen = EffectActor.as(actor, EffectActor::current);
        h.assertTrue(actor.equals(seen), "the actor was not current during the action");
        h.assertTrue(EffectActor.current().equals(EffectActor.NONE), "the actor outlived the action");
        UUID nested = EffectActor.as(actor, () -> EffectActor.as(null, EffectActor::current));
        h.assertTrue(EffectActor.NONE.equals(nested), "a nested tick-driven effect must not borrow an actor");
        h.succeed();
    }

    private HostBoundaryGameTests() {}
}
