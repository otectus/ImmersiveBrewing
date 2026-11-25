package com.otectus.immersivebrewing.client.compat.ponder;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.client.guide.Lessons;
import com.otectus.immersivebrewing.client.presentation.geo.BrewingRigs;
import net.createmod.ponder.api.level.PonderLevel;
import net.createmod.ponder.api.registration.PonderPlugin;
import net.createmod.ponder.api.registration.PonderSceneRegistrationHelper;
import net.createmod.ponder.api.registration.PonderTagRegistrationHelper;
import net.createmod.ponder.api.registration.SharedTextRegistrationHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The Brewing demonstrations as one Ponder plugin (standalone Ponder; Create is not needed): a scene per lesson
 * ({@link Lessons}), listed under the items it teaches, five topic tags in Ponder's index, and a hidden tag per lesson that the
 * Notebook's Watch buttons open precisely ({@code PonderUI.of(item, tag)}, Ponder's public way to start at a tagged scene).
 * Registered once at client setup (Ponder keeps plugins for the session; a resource reload does not register it again). All
 * text is in the lang files ({@code immersive_brewing.ponder.*}).
 */
final class BrewingPonderPlugin implements PonderPlugin {
    enum Topic {
        BREWING("brewers_kettle"), PREPARATION("apothecary_mortar"), DISTILLATION("alembic"), STORAGE("apothecary_rack"),
        WORKSHOP("brewers_notebook");

        final String icon;

        Topic(String icon) {
            this.icon = icon;
        }

        ResourceLocation id() {
            return ImmersiveBrewing.id(name().toLowerCase(Locale.ROOT));
        }
    }

    @Override
    public String getModId() {
        return ImmersiveBrewing.MOD_ID;
    }

    static Topic topic(Lessons lesson) {
        return switch (lesson) {
            case PREPARED_REAGENTS, PREPARATION_MATERIALS -> Topic.PREPARATION;
            case PURIFICATION, RECLAMATION -> Topic.DISTILLATION;
            case RACK_AND_CARRIER -> Topic.STORAGE;
            case QUALITY_IN_PRACTICE, COOPERATIVE_BREWING, SEAL_AND_RECOVER, BLOCKED_OUTPUT, STAND_MODES, AUTOMATION,
                 OPTIONAL_INTEGRATIONS, ACCESS_AND_CONTROLS -> Topic.WORKSHOP;
            default -> Topic.BREWING;
        };
    }

    static ResourceLocation tag(Lessons lesson) {
        return ImmersiveBrewing.id("lesson/" + lesson.id());
    }

    static String structure(Lessons lesson) {
        return switch (lesson) {
            case PREPARED_REAGENTS, QUALITY_IN_PRACTICE -> "workshop";
            case PREPARATION_MATERIALS -> "mortar";
            case PURIFICATION, RECLAMATION, BLOCKED_OUTPUT -> "alembic";
            case RACK_AND_CARRIER -> "rack";
            case COOPERATIVE_BREWING -> "cooperation";
            case STAND_MODES -> "stands";
            case AUTOMATION -> "automation";
            default -> "kettle";
        };
    }

    @Override
    public void registerScenes(PonderSceneRegistrationHelper<ResourceLocation> helper) {
        for (Lessons lesson : Lessons.values()) {
            helper.forComponents(components(lesson)).addStoryBoard(ImmersiveBrewing.id(structure(lesson)), LessonScenes.scene(lesson),
                    topic(lesson).id(), tag(lesson));
        }
    }

    @Override
    public void registerTags(PonderTagRegistrationHelper<ResourceLocation> helper) {
        for (Topic topic : Topic.values()) {
            helper.registerTag(topic.id()).addToIndex().item(item(ImmersiveBrewing.id(topic.icon)), true, false)
                    .title(topic.name()).description(topic.name()).register();
        }
        for (Lessons lesson : Lessons.values()) {
            helper.registerTag(tag(lesson)).item(item(components(lesson).get(0)), true, false).title(lesson.id()).description(lesson.id()).register();
        }
        for (Lessons lesson : Lessons.values()) {
            var builder = helper.addToTag(topic(lesson).id());
            for (ResourceLocation component : components(lesson)) builder.add(component);
        }
    }

    @Override
    public void registerSharedText(SharedTextRegistrationHelper helper) {
        // Captions live in the lang files (immersive_brewing.ponder.shared.<lesson>.<n>); see tools/notebook/outline.py.
    }

    /** A replay or a closed scene: what the demonstration level kept goes with it. */
    @Override
    public void onPonderLevelRestore(PonderLevel level) {
        BrewingRigs.forgetPreviews();
    }

    /** The items a lesson is listed under; the first is the one the Notebook opens it from. */
    static List<ResourceLocation> components(Lessons lesson) {
        List<ResourceLocation> out = new ArrayList<>();
        for (String item : lesson.items) out.add(ImmersiveBrewing.id(item));
        return out;
    }

    static Item item(ResourceLocation id) {
        Item item = ForgeRegistries.ITEMS.getValue(id);
        return item != null ? item : ForgeRegistries.ITEMS.getValue(ImmersiveBrewing.id("brewers_notebook"));
    }
}
