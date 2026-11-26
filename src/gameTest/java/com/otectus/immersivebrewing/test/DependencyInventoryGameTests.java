package com.otectus.immersivebrewing.test;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.otectus.immersivebrewing.ImmersiveBrewing;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.forgespi.language.IModInfo;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * What this server really loaded (handoff 5): every mod with its version and file, written to the file named by
 * {@code -Dimmersive_brewing.inventoryOut} (build.gradle sets it per GameTest directory), and a failure unless the Diegesis
 * the loader chose is the one the run selected ({@code -Dimmersive_brewing.expectDiegesis}), or there is none in a run that
 * left it out ({@code none}, {@code -PnoDiegesis}: it is optional). A Gradle property alone proves nothing about the launched
 * game; tools/run_dependency_matrix.py reads this file back.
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
        String loaded = ModList.get().getModContainerById("diegesis").map(c -> c.getModInfo().getVersion().toString()).orElse(null);
        out.addProperty("diegesis", loaded);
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
        ImmersiveBrewing.LOGGER.info("[inventory] Diegesis {} loaded with Immersive Brewing {}", loaded == null ? "not" : loaded,
                ModList.get().getModContainerById(ImmersiveBrewing.MOD_ID).map(c -> c.getModInfo().getVersion().toString()).orElse("?"));
        String expected = System.getProperty("immersive_brewing.expectDiegesis");
        if ("none".equals(expected)) {
            h.assertTrue(loaded == null, "the run left Diegesis out but the loader chose " + loaded);
        } else if (expected != null) {
            h.assertTrue(expected.equals(loaded), "the run selected Diegesis " + expected + " but the loader chose " + loaded);
        }
        h.succeed();
    }

    private DependencyInventoryGameTests() {}
}
