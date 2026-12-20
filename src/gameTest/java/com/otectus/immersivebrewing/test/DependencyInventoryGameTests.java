package com.otectus.immersivebrewing.test;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.otectus.immersivebrewing.ImmersiveBrewing;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.fml.ModList;
import net.neoforged.neoforgespi.language.IModInfo;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * What this server really loaded: every mod with its version and file, written to the file named by
 * {@code -Dimmersive_brewing.inventoryOut} (build.gradle sets it per GameTest directory).
 */
@GameTestHolder(ImmersiveBrewing.MOD_ID)
@PrefixGameTestTemplate(false)
public final class DependencyInventoryGameTests {

    @GameTest(template = "empty")
    public static void theLoadedLibrariesAreTheSelectedOnes(GameTestHelper h) {
        JsonObject out = new JsonObject();
        JsonArray mods = new JsonArray();
        for (IModInfo info : ModList.get().getMods()) {
            JsonObject mod = new JsonObject();
            mod.addProperty("modId", info.getModId());
            mod.addProperty("version", info.getVersion().toString());
            mod.addProperty("file", info.getOwningFile().getFile().getFilePath().getFileName().toString());
            mods.add(mod);
        }
        out.add("mods", mods);
        out.addProperty("side", "gametest-server");
        String target = System.getProperty("immersive_brewing.inventoryOut");
        if (target != null) {
            try {
                Path path = Path.of(target);
                Files.createDirectories(path.getParent());
                Files.writeString(path, new GsonBuilder().setPrettyPrinting().create().toJson(out), StandardCharsets.UTF_8);
            } catch (IOException e) {
                throw new AssertionError("could not write the mod inventory to " + target, e);
            }
        }
        String ownVersion = ModList.get().getModContainerById(ImmersiveBrewing.MOD_ID)
                .map(c -> c.getModInfo().getVersion().toString()).orElse("?");
        ImmersiveBrewing.LOGGER.info("[inventory] Immersive Brewing {} loaded", ownVersion);
        h.assertTrue(ModList.get().isLoaded(ImmersiveBrewing.MOD_ID), "Immersive Brewing not loaded");
        h.assertTrue(ModList.get().isLoaded("patchouli"), "Patchouli not loaded");
        h.assertTrue(ModList.get().isLoaded("geckolib"), "GeckoLib not loaded");
        h.succeed();
    }

    private DependencyInventoryGameTests() {}
}
