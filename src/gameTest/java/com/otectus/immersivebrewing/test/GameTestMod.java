package com.otectus.immersivebrewing.test;

import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.brewing.RegisterBrewingRecipesEvent;

/**
 * Entry point of the test-only GameTest mod; the tests register through {@code @GameTestHolder}. It also adds the gated
 * brewing recipes some tests switch on, since NeoForge builds each server's brewing registry from an event.
 */
@Mod("immersive_brewing_gametest")
public final class GameTestMod {
    public GameTestMod() {
        NeoForge.EVENT_BUS.addListener((RegisterBrewingRecipesEvent event) -> Extensibility141GameTests.registerTestRecipes(event.getBuilder()));
    }
}
