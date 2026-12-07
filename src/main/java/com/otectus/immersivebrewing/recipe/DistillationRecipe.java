package com.otectus.immersivebrewing.recipe;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.MapCodec;
import com.otectus.immersivebrewing.data.Json;
import com.otectus.immersivebrewing.registry.ModRecipeSerializers;
import com.otectus.immersivebrewing.registry.ModRecipeTypes;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeInput;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;

import java.util.Set;

/**
 * {@code type: immersive_brewing:distillation} (spec 9.1, 16.1): an explicitly supported purification policy.
 */
public final class DistillationRecipe implements Recipe<RecipeInput> {
    private static final Set<String> KNOWN = Set.of("type", "schema_version", "input", "group_size", "yield", "fuel_charges",
            "quality_cap", "container", "conditions", "neoforge:conditions", "group");

    private final PotionMatcher input;
    private final int groupSize;
    private final int yield;
    private final int fuelCharges;
    private final int qualityCap;
    private final Item container;

    public DistillationRecipe(PotionMatcher input, int groupSize, int yield, int fuelCharges, int qualityCap, Item container) {
        this.input = input;
        this.groupSize = groupSize;
        this.yield = yield;
        this.fuelCharges = fuelCharges;
        this.qualityCap = qualityCap;
        this.container = container;
    }

    public PotionMatcher input() {
        return input;
    }

    public int groupSize() {
        return groupSize;
    }

    public int yield() {
        return yield;
    }

    public int fuelCharges() {
        return fuelCharges;
    }

    public int qualityCap() {
        return qualityCap;
    }

    public Item container() {
        return container;
    }

    @Override
    public boolean matches(RecipeInput c, Level level) {
        return false;
    }

    @Override
    public ItemStack assemble(RecipeInput c, HolderLookup.Provider registries) {
        return ItemStack.EMPTY;
    }

    @Override
    public boolean canCraftInDimensions(int w, int h) {
        return false;
    }

    @Override
    public ItemStack getResultItem(HolderLookup.Provider registries) {
        return ItemStack.EMPTY;
    }

    @Override
    public boolean isSpecial() {
        return true;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return ModRecipeSerializers.DISTILLATION.get();
    }

    @Override
    public RecipeType<?> getType() {
        return ModRecipeTypes.DISTILLATION.get();
    }

    static Item item(JsonObject json, String field) {
        ResourceLocation id = Json.id(json, "item");
        Item item = BuiltInRegistries.ITEM.getOptional(id).orElse(null);
        if (item == null || item == Items.AIR) throw new JsonParseException(field + ".item: unknown item " + id);
        return item;
    }

    public static final class Serializer implements RecipeSerializer<DistillationRecipe> {
        private static final MapCodec<DistillationRecipe> CODEC = MapCodec.assumeMapUnsafe(Codec.PASSTHROUGH.flatXmap(
                dyn -> {
                    try {
                        JsonElement el = dyn.convert(JsonOps.INSTANCE).getValue();
                        return DataResult.success(fromJson(Json.object(el, "root")));
                    } catch (RuntimeException e) {
                        return DataResult.error(e::getMessage);
                    }
                },
                recipe -> DataResult.error(() -> "DistillationRecipe encoding is not supported")
        ));

        private static final StreamCodec<RegistryFriendlyByteBuf, DistillationRecipe> STREAM_CODEC = StreamCodec.of(
                Serializer::toNetwork, Serializer::fromNetwork);

        @Override
        public MapCodec<DistillationRecipe> codec() {
            return CODEC;
        }

        @Override
        public StreamCodec<RegistryFriendlyByteBuf, DistillationRecipe> streamCodec() {
            return STREAM_CODEC;
        }

        public static DistillationRecipe fromJson(JsonObject json) {
            int schema = Json.integer(json, "schema_version", 1, 1, 1000);
            if (schema > 1) throw new JsonParseException("schema_version: " + schema + " is newer than this version understands (1)");
            PotionMatcher input = PotionMatcher.parse(Json.object(json, "input"), "input");
            int group = Json.integer(json, "group_size", 3, 2, 6);
            int yield = Json.integer(json, "yield", 2, 1, 6);
            if (yield >= group) throw new JsonParseException("yield: must be smaller than group_size (purification costs quantity)");
            int fuel = Json.integer(json, "fuel_charges", 1, 1, 20);
            int cap = Json.integer(json, "quality_cap", 70, 35, 89);
            Item container = item(Json.object(json, "container"), "container");
            for (String f : Json.unknown(json, KNOWN)) com.otectus.immersivebrewing.ImmersiveBrewing.LOGGER.warn("Immersive Brewing: distillation recipe: {}: unknown field ignored", f);
            return new DistillationRecipe(input, group, yield, fuel, cap, container);
        }

        public static DistillationRecipe fromNetwork(RegistryFriendlyByteBuf buf) {
            return new DistillationRecipe(PotionMatcher.read(buf), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(),
                    ByteBufCodecs.registry(Registries.ITEM).decode(buf));
        }

        public static void toNetwork(RegistryFriendlyByteBuf buf, DistillationRecipe r) {
            r.input.write(buf);
            buf.writeVarInt(r.groupSize);
            buf.writeVarInt(r.yield);
            buf.writeVarInt(r.fuelCharges);
            buf.writeVarInt(r.qualityCap);
            ByteBufCodecs.registry(Registries.ITEM).encode(buf, r.container);
        }
    }
}
