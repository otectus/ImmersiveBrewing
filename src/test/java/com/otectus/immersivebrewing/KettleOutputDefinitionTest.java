package com.otectus.immersivebrewing;

import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.otectus.immersivebrewing.data.KettleOutputDefinition;
import com.otectus.immersivebrewing.recipe.PotionSpec;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Pure JVM schema validation tests for {@link KettleOutputDefinition#parseRaw}: verifies bounded counts, quality modes,
 * explicit remainder configuration, and default-denial of wildcard inputs and arbitrary NBT/tag/component payloads.
 */
class KettleOutputDefinitionTest {
    private static final ResourceLocation TEST_ID = ResourceLocation.fromNamespaceAndPath("pack", "xp_bottle");

    private static KettleOutputDefinition.RawSpec parse(String json, List<String> warnings) {
        return KettleOutputDefinition.parseRaw(TEST_ID, JsonParser.parseString(json).getAsJsonObject(), warnings);
    }

    @Test
    void parsesValidNeutralAndMetadataOnlyDefinitions() {
        List<String> warnings = new ArrayList<>();
        KettleOutputDefinition.RawSpec neutral = parse("""
                {
                  "schema_version": 1,
                  "conditions": [],
                  "neoforge:conditions": [],
                  "input": {
                    "item": "minecraft:potion",
                    "potion": "minecraft:awkward",
                    "match": "canonical"
                  },
                  "reagent": { "item": "minecraft:prismarine_crystals" },
                  "result": { "item": "minecraft:experience_bottle" }
                }
                """, warnings);
        assertTrue(warnings.isEmpty(), () -> "unexpected warnings for conditions / neoforge:conditions: " + warnings);
        assertEquals(0, neutral.priority());
        assertEquals(PotionSpec.Match.CANONICAL, neutral.inputMatch());
        assertEquals(ResourceLocation.fromNamespaceAndPath("minecraft", "experience_bottle"), neutral.resultItemId());
        assertEquals(KettleOutputDefinition.QualityMode.NEUTRAL, neutral.qualityMode());
        assertNull(neutral.remainderItemId());
        assertEquals(0, neutral.remainderCount());
        assertEquals(3, neutral.batchPolicy().servingsPerReagent());
        assertEquals(6, neutral.batchPolicy().maxServings());
        assertEquals(1, neutral.batchPolicy().reagentsPerApplication());

        KettleOutputDefinition.RawSpec custom = parse("""
                {
                  "schema_version": 1,
                  "priority": 15,
                  "input": {
                    "item": "minecraft:potion",
                    "potion": "minecraft:thick",
                    "match": "potion"
                  },
                  "reagent": [{ "item": "minecraft:honeycomb" }, { "tag": "c:gems/amethyst" }],
                  "result": {
                    "item": "minecraft:honey_bottle",
                    "count": 1,
                    "custom_model_data": 4201
                  },
                  "remainder": {
                    "item": "immersive_brewing:spent_alchemical_salt",
                    "count": 2
                  },
                  "batch": {
                    "servings_per_reagent": 2,
                    "max_servings": 4,
                    "reagents_per_application": 2
                  },
                  "quality_mode": "metadata_only",
                  "extra_pack_comment": "ignored"
                }
                """, warnings);
        assertEquals(15, custom.priority());
        assertEquals(PotionSpec.Match.POTION, custom.inputMatch());
        assertEquals(4201, custom.resultCustomModelData());
        assertEquals(ResourceLocation.fromNamespaceAndPath("immersive_brewing", "spent_alchemical_salt"), custom.remainderItemId());
        assertEquals(2, custom.remainderCount());
        assertEquals(2, custom.batchPolicy().servingsPerReagent());
        assertEquals(4, custom.batchPolicy().maxServings());
        assertEquals(2, custom.batchPolicy().reagentsPerApplication());
        assertEquals(KettleOutputDefinition.QualityMode.METADATA_ONLY, custom.qualityMode());
        assertEquals(1, warnings.size(), "unknown root field produces a non-fatal warning");
    }

    @Test
    void rejectsWildcardInputOversizedCountsFutureSchemaAndArbitraryMetadata() {
        // Wildcard input.match = "item" is denied
        assertThrows(JsonParseException.class, () -> parse("""
                {
                  "schema_version": 1,
                  "input": { "item": "minecraft:potion", "match": "item" },
                  "reagent": { "item": "minecraft:prismarine_crystals" },
                  "result": { "item": "minecraft:experience_bottle" }
                }
                """, new ArrayList<>()));

        // input.match = "potion" requires input.potion
        assertThrows(JsonParseException.class, () -> parse("""
                {
                  "schema_version": 1,
                  "input": { "item": "minecraft:potion", "match": "potion" },
                  "reagent": { "item": "minecraft:prismarine_crystals" },
                  "result": { "item": "minecraft:experience_bottle" }
                }
                """, new ArrayList<>()));

        // result.count > 1 is denied (Kettle serving slots hold 1 item per serving)
        assertThrows(JsonParseException.class, () -> parse("""
                {
                  "schema_version": 1,
                  "input": { "item": "minecraft:potion", "potion": "minecraft:awkward" },
                  "reagent": { "item": "minecraft:prismarine_crystals" },
                  "result": { "item": "minecraft:experience_bottle", "count": 2 }
                }
                """, new ArrayList<>()));

        // remainder.count > 4 is denied
        assertThrows(JsonParseException.class, () -> parse("""
                {
                  "schema_version": 1,
                  "input": { "item": "minecraft:potion", "potion": "minecraft:awkward" },
                  "reagent": { "item": "minecraft:prismarine_crystals" },
                  "result": { "item": "minecraft:experience_bottle" },
                  "remainder": { "item": "immersive_brewing:spent_alchemical_salt", "count": 5 }
                }
                """, new ArrayList<>()));

        // Arbitrary nbt / tag / components on result, input, or remainder are denied
        for (String field : List.of("nbt", "tag", "components")) {
            assertThrows(JsonParseException.class, () -> parse("""
                    {
                      "schema_version": 1,
                      "input": { "item": "minecraft:potion", "potion": "minecraft:awkward" },
                      "reagent": { "item": "minecraft:prismarine_crystals" },
                      "result": { "item": "minecraft:experience_bottle", "%s": "{}" }
                    }
                    """.formatted(field), new ArrayList<>()), "result." + field + " must be rejected");
            assertThrows(JsonParseException.class, () -> parse("""
                    {
                      "schema_version": 1,
                      "input": { "item": "minecraft:potion", "potion": "minecraft:awkward", "%s": "{}" },
                      "reagent": { "item": "minecraft:prismarine_crystals" },
                      "result": { "item": "minecraft:experience_bottle" }
                    }
                    """.formatted(field), new ArrayList<>()), "input." + field + " must be rejected");
            assertThrows(JsonParseException.class, () -> parse("""
                    {
                      "schema_version": 1,
                      "input": { "item": "minecraft:potion", "potion": "minecraft:awkward" },
                      "reagent": { "item": "minecraft:prismarine_crystals" },
                      "result": { "item": "minecraft:experience_bottle" },
                      "remainder": { "item": "immersive_brewing:spent_alchemical_salt", "%s": "{}" }
                    }
                    """.formatted(field), new ArrayList<>()), "remainder." + field + " must be rejected");
        }

        // Future schema_version > 1 is rejected cleanly
        assertThrows(JsonParseException.class, () -> parse("""
                {
                  "schema_version": 2,
                  "input": { "item": "minecraft:potion", "potion": "minecraft:awkward" },
                  "reagent": { "item": "minecraft:prismarine_crystals" },
                  "result": { "item": "minecraft:experience_bottle" }
                }
                """, new ArrayList<>()));
    }
}
