package com.otectus.immersivebrewing.client.compat.ponder;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.client.guide.LessonLauncher;
import com.otectus.immersivebrewing.client.guide.Lessons;
import com.otectus.immersivebrewing.client.presentation.PresentationClock;
import net.createmod.catnip.gui.ScreenOpener;
import net.createmod.ponder.api.level.PonderLevel;
import net.createmod.ponder.foundation.PonderIndex;
import net.createmod.ponder.foundation.PonderScene;
import net.createmod.ponder.foundation.PonderTag;
import net.createmod.ponder.foundation.ui.PonderUI;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.List;
import java.util.OptionalDouble;

/**
 * The demonstrations (Ponder): everything that touches Ponder lives in this package, and this class is its only entry point,
 * called once from client setup and only when Ponder runs ({@code OptionalLibraries.ponder()}). It registers the plugin,
 * installs the Notebook's lesson launcher ({@code PonderUI.of(item, tag)}) and gives Ponder's levels their own presentation
 * time (the scene's clock, which follows pause, seek and replay), so rigs, liquids and poses in a demonstration never use the
 * world's clock.
 */
public final class BrewingPonder {
    private static boolean initialized;

    public static void init() {
        if (initialized) return;
        initialized = true;
        PonderIndex.addPlugin(new BrewingPonderPlugin());
        LessonLauncher.install(BrewingPonder::open);
        PresentationClock.register(BrewingPonder::sceneTime);
        if (Minecraft.getInstance().getResourceManager() instanceof net.minecraft.server.packs.resources.ReloadableResourceManager manager) {
            manager.registerReloadListener((net.minecraft.server.packs.resources.ResourceManagerReloadListener) r -> BrewerActor.reload());
        }
    }

    private static void open(Lessons lesson) {
        ResourceLocation component = BrewingPonderPlugin.components(lesson).get(0);
        PonderTag tag = PonderIndex.getTagAccess().getRegisteredTag(BrewingPonderPlugin.tag(lesson));
        if (tag == null || !PonderIndex.getSceneAccess().doScenesExistForId(component)) {
            ImmersiveBrewing.LOGGER.warn("Immersive Brewing: demonstration {} is not registered", lesson.id());
            return;
        }
        ScreenOpener.transitionTo(PonderUI.of(new ItemStack(BrewingPonderPlugin.item(component)), tag));
    }

    static OptionalDouble sceneTime(Level level) {
        if (!(level instanceof PonderLevel ponder) || ponder.scene == null) return OptionalDouble.empty();
        return OptionalDouble.of(ponder.scene.getCurrentTime() + PonderUI.getPartialTicks());
    }

    /** Test seam: every lesson compiled as Ponder compiles it when opened; problems are listed. */
    public static List<String> compileAll() {
        List<String> problems = new ArrayList<>();
        for (Lessons lesson : Lessons.values()) {
            try {
                List<PonderScene> scenes = PonderIndex.getSceneAccess().compile(BrewingPonderPlugin.components(lesson).get(0));
                if (scenes.stream().noneMatch(s -> s.getId().equals(ImmersiveBrewing.id(lesson.id())))) problems.add(lesson.id() + ": no scene");
            } catch (RuntimeException e) {
                ImmersiveBrewing.LOGGER.error("Immersive Brewing: demonstration {} could not be compiled", lesson.id(), e);
                problems.add(lesson.id() + ": " + e);
            }
        }
        return problems;
    }

    private BrewingPonder() {}
}
