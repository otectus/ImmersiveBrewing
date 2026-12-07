package com.otectus.immersivebrewing;

import com.otectus.immersivebrewing.data.BrewProfile;
import com.otectus.immersivebrewing.data.BrewingDefinitions;
import com.otectus.immersivebrewing.data.ConfigReagentMappings;
import com.otectus.immersivebrewing.data.ProfileSelector;
import com.otectus.immersivebrewing.data.ReagentProfile;
import com.otectus.immersivebrewing.data.Selector;
import com.otectus.immersivebrewing.integration.PotionMods;
import com.otectus.immersivebrewing.minigame.preparation.PreparationMode;
import com.otectus.immersivebrewing.workshop.ReactionFamily;
import com.otectus.immersivebrewing.workshop.ReactionFamilyDefinition;
import com.otectus.immersivebrewing.workshop.WorkshopProfile;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Pure domain tests for {@link ConfigReagentMappings}: short operator config syntax, tag & item selectors, custom
 * family references, material/profile reuse, exact diagnostics, and datapack/config precedence & overrides.
 */
class ConfigReagentPrecedenceTest {
    private static final ResourceLocation CUSTOM_FAMILY_ID = ResourceLocation.fromNamespaceAndPath("example_alchemy", "gentle_eddies");
    private static final Map<ResourceLocation, ReactionFamilyDefinition> FAMILIES = Map.of(
            ReactionFamily.GENERIC.id(), ReactionFamilyDefinition.GENERIC,
            ReactionFamily.LIGHT_FOAM.id(), ReactionFamilyDefinition.ofPreset(ReactionFamily.LIGHT_FOAM),
            ReactionFamily.DENSE_SEDIMENT.id(), ReactionFamilyDefinition.ofPreset(ReactionFamily.DENSE_SEDIMENT),
            CUSTOM_FAMILY_ID, new ReactionFamilyDefinition(
                    CUSTOM_FAMILY_ID, ReactionFamily.SUSPENDED_BUBBLES, ReactionFamily.FLOATING_MOTES,
                    0x55CCBB, "Gentle Eddies", "Fold lightly.",
                    0.40, 0.58, true, 0.20,
                    new ReactionFamilyDefinition.Agitation(0.36, 1.0, 0.0, 0.0, 0.5, -1, 0.65),
                    null, new ReactionFamilyDefinition.Settling(0.30, 3.0), true, false)
    );

    @Test
    void emptyMappingsProduceNoOverridesOrErrors() {
        ConfigReagentMappings.Compiled compiled = ConfigReagentMappings.compile(
                List.of(),
                id -> true,
                FAMILIES,
                List.of(),
                List.of());
        assertTrue(compiled.reagents().isEmpty());
        assertTrue(compiled.brews().isEmpty());
        assertTrue(compiled.workshop().isEmpty());
        assertTrue(compiled.errors().isEmpty());
        assertTrue(compiled.warnings().isEmpty());
    }

    @Test
    void parsesShortMappingsWithBuiltInAndCustomFamiliesMaterialPresetsAndExistingProfile() {
        ResourceLocation sugarProfileId = ResourceLocation.fromNamespaceAndPath("immersive_brewing", "sugar");
        ReagentProfile sugarBase = new ReagentProfile(
                sugarProfileId, 0,
                new Selector(Set.of(ResourceLocation.fromNamespaceAndPath("minecraft", "sugar")), Set.of(), Set.of(), Set.of()),
                new ReagentProfile.Preparation(PreparationMode.CRYSTALLINE, 220, 0.62, 0.80, 0.72, 0.88),
                new ReagentProfile.Reaction(ResourceLocation.fromNamespaceAndPath("immersive_brewing", "light_foam"), 0.08, 1.25));

        List<String> lines = List.of(
                "mod_a:shard = light_foam, crystalline",
                "#mod_a:herbs = example_alchemy:gentle_eddies, sugar, cooling=0.04, sensitivity=0.9, priority=1500, override=true"
        );

        ConfigReagentMappings.Compiled compiled = ConfigReagentMappings.compile(
                lines,
                id -> id.equals(ResourceLocation.fromNamespaceAndPath("mod_a", "shard")),
                FAMILIES,
                List.of(sugarBase),
                List.of());

        assertTrue(compiled.errors().isEmpty(), "unexpected errors: " + compiled.errors());
        assertEquals(2, compiled.reagents().size());

        ReagentProfile shard = compiled.reagents().get(0);
        assertEquals(PreparationMode.CRYSTALLINE, shard.preparation().mode());
        assertFalse(shard.operatorOverride());
        assertEquals("serverconfig:reagents.mappings[0]", shard.provenance());
        assertTrue(shard.selector().ids().contains(ResourceLocation.fromNamespaceAndPath("mod_a", "shard")));

        ReagentProfile herb = compiled.reagents().get(1);
        assertTrue(herb.operatorOverride());
        assertEquals(1500, herb.priority());
        assertEquals(0.04, herb.reaction().additionCooling(), 1e-9);
        assertEquals(0.9, herb.reaction().sensitivity(), 1e-9);
        assertEquals(0.62, herb.preparation().endpointLow(), 1e-9);
        assertEquals(0.80, herb.preparation().endpointHigh(), 1e-9);
        assertTrue(herb.selector().tags().contains(ResourceLocation.fromNamespaceAndPath("mod_a", "herbs")));

        // Verify matching workshop brewing profiles point at the intended reaction families.
        WorkshopProfile w0 = compiled.workshop().stream()
                .filter(w -> w.kind() == WorkshopProfile.Kind.BREWING && shard.reaction().profile().equals(w.target()))
                .findFirst().orElseThrow();
        assertEquals(ReactionFamily.LIGHT_FOAM.id(), w0.brewing().familyId());

        WorkshopProfile w1 = compiled.workshop().stream()
                .filter(w -> w.kind() == WorkshopProfile.Kind.BREWING && herb.reaction().profile().equals(w.target()))
                .findFirst().orElseThrow();
        assertEquals(CUSTOM_FAMILY_ID, w1.brewing().familyId());
    }

    @Test
    void precedenceFollowsExistingLayersUnlessOperatorOverrideIsSet() {
        ResourceLocation item = ResourceLocation.fromNamespaceAndPath("apothecary", "test_herb");
        ResourceLocation tag = ResourceLocation.fromNamespaceAndPath("apothecary", "herbs");

        ReagentProfile shippedTag = new ReagentProfile(
                ResourceLocation.fromNamespaceAndPath("immersive_brewing", "compat/apothecary/herb_tag"),
                0,
                new Selector(Set.of(), Set.of(tag), Set.of(), Set.of()),
                null,
                ReagentProfile.Reaction.DEFAULT);
        ReagentProfile shippedItem = new ReagentProfile(
                ResourceLocation.fromNamespaceAndPath("immersive_brewing", "compat/apothecary/test_herb"),
                0,
                new Selector(Set.of(item), Set.of(), Set.of(), Set.of()),
                null,
                ReagentProfile.Reaction.DEFAULT);

        // Non-override item mapping (priority 1000) beats shipped item (priority 0) & tag mappings.
        ConfigReagentMappings.Compiled nonOverride = ConfigReagentMappings.compile(
                List.of("apothecary:test_herb = dense_sediment, soft"),
                id -> id.equals(item),
                FAMILIES,
                List.of(shippedTag, shippedItem),
                List.of());
        assertTrue(nonOverride.errors().isEmpty());

        List<ReagentProfile> merged = List.of(shippedTag, shippedItem, nonOverride.reagents().get(0));
        ProfileSelector.Choice<ReagentProfile> choice = ProfileSelector.choose(
                merged, ReagentProfile::id, ReagentProfile::selector, ReagentProfile::priority,
                item, t -> t.equals(tag), null);
        assertNotNull(choice);
        assertEquals("serverconfig:reagents.mappings[0]", choice.value().provenance());

        // Non-override tag mapping still loses to an exact-item shipped assignment (layer ID > TAG).
        ConfigReagentMappings.Compiled tagOnly = ConfigReagentMappings.compile(
                List.of("#apothecary:herbs = light_foam"),
                id -> true,
                FAMILIES,
                List.of(shippedItem),
                List.of());
        ProfileSelector.Choice<ReagentProfile> idBeatsTag = ProfileSelector.choose(
                List.of(shippedItem, tagOnly.reagents().get(0)), ReagentProfile::id, ReagentProfile::selector, ReagentProfile::priority,
                item, t -> t.equals(tag), null);
        assertEquals(shippedItem.id(), idBeatsTag.id());

        // Setting override=true wins explicitly in override pre-pass even if tag/recipe/shipped id existed.
        ConfigReagentMappings.Compiled forced = ConfigReagentMappings.compile(
                List.of("#apothecary:herbs = light_foam, override=true"),
                id -> true,
                FAMILIES,
                List.of(shippedItem),
                List.of());
        assertTrue(forced.reagents().get(0).operatorOverride());
    }

    @Test
    void malformedEntriesDiagnoseExactMappingIndexAndCompatModClassificationMatchesPaths() {
        ConfigReagentMappings.Compiled bad = ConfigReagentMappings.compile(
                List.of(
                        "missing_equals",
                        "minecraft:unknown_fake_item = light_foam",
                        "minecraft:sugar = nonexistent:family",
                        "minecraft:sugar = light_foam, unknown_material"
                ),
                id -> id.equals(ResourceLocation.fromNamespaceAndPath("minecraft", "sugar")),
                FAMILIES,
                List.of(),
                List.of());
        assertEquals(4, bad.errors().size());
        assertTrue(bad.errors().get(0).contains("reagents.mappings[0]"));
        assertTrue(bad.errors().get(1).contains("reagents.mappings[1]"));
        assertTrue(bad.errors().get(2).contains("reagents.mappings[2]"));
        assertTrue(bad.errors().get(3).contains("reagents.mappings[3]"));

        assertEquals("apothecary", PotionMods.compatModOf(ResourceLocation.fromNamespaceAndPath("immersive_brewing", "compat/apothecary/foo")));
        assertEquals("apotheosis", PotionMods.compatModOf(ResourceLocation.fromNamespaceAndPath("immersive_brewing", "compat/apotheosis/bar")));
        assertNull(PotionMods.compatModOf(ResourceLocation.fromNamespaceAndPath("user_pack", "custom_reagent")));
        assertNull(PotionMods.compatModOf(ResourceLocation.fromNamespaceAndPath("immersive_brewing", "nether_wart")));
    }
}
