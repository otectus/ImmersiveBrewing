package com.otectus.immersivebrewing.data;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.mojang.serialization.JsonOps;
import com.otectus.immersivebrewing.api.BrewingAdapter;
import com.otectus.immersivebrewing.item.BatchCarrierItem;
import com.otectus.immersivebrewing.item.RecoveryBatchItem;
import com.otectus.immersivebrewing.recipe.PotionSpec;
import com.otectus.immersivebrewing.registry.ModTags;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BundleItem;
import net.minecraft.world.item.DebugStickItem;
import net.minecraft.world.item.GameMasterBlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.KnowledgeBookItem;
import net.minecraft.world.item.PotionItem;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.item.TippedArrowItem;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.block.BarrierBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CommandBlock;
import net.minecraft.world.level.block.JigsawBlock;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.StructureBlock;
import net.neoforged.neoforge.capabilities.Capabilities;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Explicit server/datapack Kettle output rule ({@code data/<ns>/immersive_brewing/kettle_outputs/<name>.json}, schema 1)
 * paired with opt-in {@link com.otectus.immersivebrewing.recipe.adapter.DatapackOutputAdapter} so pack authors can brew
 * deterministic non-potion item outputs without mutating {@code InfusionRecipe} schema v1 or allowing wildcard/arbitrary
 * NBT item manufacturing.
 *
 * <p>Each reserved Kettle serving slot holds one bottle ({@code slotLimit == 1}) and produces exactly one output item;
 * any optional byproduct {@code remainder} is pooled into the Kettle's by-product basket and preflighted via
 * {@link com.otectus.immersivebrewing.blockentity.OutputPlacement}.
 */
public record KettleOutputDefinition(
        ResourceLocation id,
        int priority,
        PotionSpec input,
        Ingredient reagent,
        Item resultItem,
        @Nullable Holder<Potion> resultPotion,
        int resultCustomModelData,
        BrewingAdapter.BatchPolicy batchPolicy,
        @Nullable Item remainderItem,
        int remainderCount,
        QualityMode qualityMode) {

    public static final int SCHEMA = 1;
    public static final int MAX_REMAINDER_COUNT = 4;
    public static final int MAX_REAGENTS_PER_APP = 8;
    public static final int MAX_CUSTOM_MODEL_DATA = 16_777_215;

    private static final Set<String> KNOWN_ROOT = Set.of(
            "schema_version", "conditions", "forge:conditions", "neoforge:conditions", "priority",
            "input", "reagent", "result", "batch", "remainder", "quality_mode");
    private static final Set<String> KNOWN_INPUT = Set.of("item", "potion", "match");
    private static final Set<String> KNOWN_RESULT = Set.of("item", "count", "potion", "custom_model_data");
    private static final Set<String> KNOWN_REMAINDER = Set.of("item", "count");
    private static final Set<String> KNOWN_BATCH = Set.of("servings_per_reagent", "max_servings", "reagents_per_application");

    public enum QualityMode {
        /** Ordinary item output: no {@code BrewingMetadata} component is written so stacks merge cleanly with vanilla items. */
        NEUTRAL,
        /** Custom tonic/item output: records {@code BrewingMetadata} for display/inspection without scaling effects. */
        METADATA_ONLY;

        public static QualityMode parse(String value) {
            return switch (value.trim().toLowerCase(Locale.ROOT)) {
                case "neutral" -> NEUTRAL;
                case "metadata_only" -> METADATA_ONLY;
                default -> throw new JsonParseException("quality_mode: '" + value + "' is not one of neutral, metadata_only");
            };
        }
    }

    /** Pure JSON-parsed intermediate spec before registry resolution. */
    public record RawSpec(
            ResourceLocation id,
            int priority,
            ResourceLocation inputItemId,
            @Nullable ResourceLocation inputPotionId,
            PotionSpec.Match inputMatch,
            JsonElement reagentJson,
            ResourceLocation resultItemId,
            @Nullable ResourceLocation resultPotionId,
            int resultCustomModelData,
            BrewingAdapter.BatchPolicy batchPolicy,
            @Nullable ResourceLocation remainderItemId,
            int remainderCount,
            QualityMode qualityMode) {}

    public static RawSpec parseRaw(ResourceLocation id, JsonObject json, List<String> warnings) {
        int schema = Json.integer(json, "schema_version", SCHEMA, 1, 1000);
        if (schema > SCHEMA) {
            throw new JsonParseException("schema_version: " + schema + " is newer than this version understands (" + SCHEMA + ")");
        }
        int priority = Json.integer(json, "priority", 0, -1000, 1000);

        JsonObject inputObj = Json.object(json, "input");
        Json.reject(inputObj, "nbt", "arbitrary input NBT is not supported");
        Json.reject(inputObj, "tag", "arbitrary input tags are not supported");
        Json.reject(inputObj, "components", "arbitrary input components are not supported");
        ResourceLocation inputItemId = Json.id(inputObj, "item");
        ResourceLocation inputPotionId = inputObj.has("potion") ? Json.id(inputObj, "potion") : null;
        String matchRaw = Json.optString(inputObj, "match", "canonical").trim().toLowerCase(Locale.ROOT);
        PotionSpec.Match inputMatch = switch (matchRaw) {
            case "canonical" -> PotionSpec.Match.CANONICAL;
            case "potion" -> {
                if (inputPotionId == null) {
                    throw new JsonParseException("input.match: 'potion' requires input.potion");
                }
                yield PotionSpec.Match.POTION;
            }
            case "item" -> throw new JsonParseException(
                    "input.match: wildcard 'item' matching is not permitted for kettle_outputs; use 'canonical' or 'potion'");
            default -> throw new JsonParseException("input.match: '" + matchRaw + "' is not one of canonical, potion");
        };
        for (String u : Json.unknown(inputObj, KNOWN_INPUT)) warnings.add("input." + u + ": unknown field ignored");

        if (!json.has("reagent")) throw new JsonParseException("reagent: expected an ingredient object or array");
        JsonElement reagentJson = json.get("reagent");
        if (!reagentJson.isJsonObject() && !reagentJson.isJsonArray()) {
            throw new JsonParseException("reagent: expected an ingredient object or array");
        }

        JsonObject resultObj = Json.object(json, "result");
        denyArbitraryMetadata(resultObj, "result");
        ResourceLocation resultItemId = Json.id(resultObj, "item");
        int resultCount = Json.integer(resultObj, "count", 1, 1, 1);
        if (resultCount != 1) {
            throw new JsonParseException("result.count: Kettle serving slots hold 1 item per serving");
        }
        ResourceLocation resultPotionId = resultObj.has("potion") ? Json.id(resultObj, "potion") : null;
        int customModelData = Json.integer(resultObj, "custom_model_data", 0, 0, MAX_CUSTOM_MODEL_DATA);
        for (String u : Json.unknown(resultObj, KNOWN_RESULT)) warnings.add("result." + u + ": unknown field ignored");

        JsonObject batchObj = Json.optObject(json, "batch");
        int servingsPerReagent = Json.integer(batchObj, "servings_per_reagent", 3, 1, 6);
        int maxServings = Json.integer(batchObj, "max_servings", 6, 1, 6);
        int reagentsPerApp = Json.integer(batchObj, "reagents_per_application", 1, 1, MAX_REAGENTS_PER_APP);
        for (String u : Json.unknown(batchObj, KNOWN_BATCH)) warnings.add("batch." + u + ": unknown field ignored");
        BrewingAdapter.BatchPolicy batchPolicy = new BrewingAdapter.BatchPolicy(servingsPerReagent, maxServings, reagentsPerApp, true);

        ResourceLocation remainderItemId = null;
        int remainderCount = 0;
        if (json.has("remainder")) {
            JsonObject remObj = Json.object(json, "remainder");
            denyArbitraryMetadata(remObj, "remainder");
            remainderItemId = Json.id(remObj, "item");
            remainderCount = Json.integer(remObj, "count", 1, 1, MAX_REMAINDER_COUNT);
            for (String u : Json.unknown(remObj, KNOWN_REMAINDER)) warnings.add("remainder." + u + ": unknown field ignored");
        }

        QualityMode qualityMode = QualityMode.parse(Json.optString(json, "quality_mode", "neutral"));
        for (String u : Json.unknown(json, KNOWN_ROOT)) warnings.add(u + ": unknown field ignored");

        return new RawSpec(id, priority, inputItemId, inputPotionId, inputMatch, reagentJson,
                resultItemId, resultPotionId, customModelData, batchPolicy, remainderItemId, remainderCount, qualityMode);
    }

    private static void denyArbitraryMetadata(JsonObject obj, String prefix) {
        Json.reject(obj, "nbt", "arbitrary item NBT is denied; use canonical registry items");
        Json.reject(obj, "tag", "arbitrary item tags are denied; use canonical registry items");
        Json.reject(obj, "components", "arbitrary item components are denied; use canonical registry items");
    }

    @Nullable
    public static KettleOutputDefinition resolve(RawSpec raw, List<String> errors) {
        String file = "data/" + raw.id().getNamespace() + "/immersive_brewing/kettle_outputs/" + raw.id().getPath() + ".json";
        if (!BuiltInRegistries.ITEM.containsKey(raw.inputItemId())) {
            errors.add(file + ": input.item: unknown registry id " + raw.inputItemId());
            return null;
        }
        Item inputItem = BuiltInRegistries.ITEM.getOptional(raw.inputItemId()).orElse(null);
        if (inputItem == null || inputItem == Items.AIR) {
            errors.add(file + ": input.item: invalid item " + raw.inputItemId());
            return null;
        }
        Holder<Potion> inputPotion = null;
        if (raw.inputPotionId() != null) {
            inputPotion = BuiltInRegistries.POTION.getHolder(raw.inputPotionId()).orElse(null);
            if (inputPotion == null) {
                errors.add(file + ": input.potion: unknown potion id " + raw.inputPotionId());
                return null;
            }
        }

        if (!BuiltInRegistries.ITEM.containsKey(raw.resultItemId())) {
            errors.add(file + ": result.item: unknown registry id " + raw.resultItemId());
            return null;
        }
        Item resultItem = BuiltInRegistries.ITEM.getOptional(raw.resultItemId()).orElse(null);
        if (resultItem == null || !isSafeOutputItem(resultItem)) {
            errors.add(file + ": result.item: rejected privileged, container, or unsafe item " + raw.resultItemId());
            return null;
        }
        Holder<Potion> resultPotion = null;
        if (raw.resultPotionId() != null) {
            if (!(resultItem instanceof PotionItem) && !(resultItem instanceof TippedArrowItem)) {
                errors.add(file + ": result.potion: only potion or tipped-arrow items may declare result.potion");
                return null;
            }
            resultPotion = BuiltInRegistries.POTION.getHolder(raw.resultPotionId()).orElse(null);
            if (resultPotion == null) {
                errors.add(file + ": result.potion: unknown potion id " + raw.resultPotionId());
                return null;
            }
        }

        Item remainderItem = null;
        if (raw.remainderItemId() != null) {
            if (!BuiltInRegistries.ITEM.containsKey(raw.remainderItemId())) {
                errors.add(file + ": remainder.item: unknown registry id " + raw.remainderItemId());
                return null;
            }
            remainderItem = BuiltInRegistries.ITEM.getOptional(raw.remainderItemId()).orElse(null);
            if (remainderItem == null || !isSafeOutputItem(remainderItem)) {
                errors.add(file + ": remainder.item: rejected privileged, container, or unsafe item " + raw.remainderItemId());
                return null;
            }
        }

        Ingredient reagent;
        try {
            reagent = Ingredient.CODEC_NONEMPTY.parse(JsonOps.INSTANCE, raw.reagentJson())
                    .getOrThrow(JsonParseException::new);
        } catch (RuntimeException e) {
            errors.add(file + ": reagent: " + e.getMessage());
            return null;
        }
        if (reagent.isEmpty()) {
            errors.add(file + ": reagent: ingredient matches no items");
            return null;
        }

        PotionSpec inputSpec = new PotionSpec(inputItem, inputPotion, raw.inputMatch(), false);
        KettleOutputDefinition resolved = new KettleOutputDefinition(
                raw.id(), raw.priority(), inputSpec, reagent,
                resultItem, resultPotion, raw.resultCustomModelData(),
                raw.batchPolicy(), remainderItem, raw.remainderCount(), raw.qualityMode());
        ItemStack probe = resolved.buildResultStack();
        if (!isSafeOutputStack(probe)) {
            errors.add(file + ": result: constructed stack failed container/exclusion safety checks");
            return null;
        }
        if (remainderItem != null && !isSafeOutputStack(resolved.buildRemainderStack())) {
            errors.add(file + ": remainder: constructed stack failed container/exclusion safety checks");
            return null;
        }
        return resolved;
    }

    /** Default-deny check rejecting air, spawn eggs, operator blocks/tools, bundles, shulker boxes, and carriers. */
    public static boolean isSafeOutputItem(@Nullable Item item) {
        if (item == null || item == Items.AIR) return false;
        if (item instanceof SpawnEggItem
                || item instanceof GameMasterBlockItem
                || item instanceof DebugStickItem
                || item instanceof KnowledgeBookItem
                || item instanceof BundleItem
                || item instanceof BatchCarrierItem
                || item instanceof RecoveryBatchItem) {
            return false;
        }
        if (!item.canFitInsideContainerItems()) return false;
        if (item instanceof BlockItem blockItem) {
            Block b = blockItem.getBlock();
            if (b instanceof CommandBlock
                    || b instanceof StructureBlock
                    || b instanceof JigsawBlock
                    || b instanceof BarrierBlock
                    || b instanceof LightBlock
                    || b instanceof ShulkerBoxBlock) {
                return false;
            }
        }
        return true;
    }

    /** Runtime stack-level verification including tag exclusions and item-handler capabilities. */
    public static boolean isSafeOutputStack(ItemStack stack) {
        if (stack == null || stack.isEmpty() || !isSafeOutputItem(stack.getItem())) return false;
        if (stack.getCount() < 1 || stack.getCount() > stack.getMaxStackSize()) return false;
        try {
            if (stack.is(ModTags.CARRIER_EXCLUDED)) return false;
        } catch (RuntimeException ignored) {
            // Tags may not yet be bound during early reload phases; item-class checks above still apply.
        }
        try {
            if (stack.getCapability(Capabilities.ItemHandler.ITEM) != null) return false;
        } catch (RuntimeException ignored) {
            // Capability dispatcher unavailable in pure headless contexts.
        }
        return true;
    }

    public ItemStack buildResultStack() {
        ItemStack stack = resultPotion != null
                ? PotionContents.createItemStack(resultItem, resultPotion)
                : new ItemStack(resultItem, 1);
        if (resultCustomModelData > 0) {
            stack.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(resultCustomModelData));
        }
        return stack;
    }

    public ItemStack buildRemainderStack() {
        if (remainderItem == null || remainderCount <= 0) return ItemStack.EMPTY;
        int clamped = Math.min(remainderCount, remainderItem.getDefaultMaxStackSize());
        return clamped <= 0 ? ItemStack.EMPTY : new ItemStack(remainderItem, clamped);
    }

    public List<ItemStack> checkRuntimeWarnings(List<String> out) {
        List<ItemStack> candidates = new ArrayList<>();
        ItemStack[] matched = reagent.getItems();
        if (matched.length > 16) {
            out.add("kettle_outputs " + id + ": reagent expands to " + matched.length + " items (> 16); recipes using it will be unsupported");
        }
        for (ItemStack s : matched) {
            if (!s.isEmpty()) candidates.add(s);
        }
        return candidates;
    }
}
