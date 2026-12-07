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
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeInput;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;

import java.util.Set;

/**
 * {@code type: immersive_brewing:reclamation} (spec 9.2, 16.1): safe salvage.
 */
public final class ReclamationRecipe implements Recipe<RecipeInput> {
    private static final Set<String> KNOWN = Set.of("type", "schema_version", "input", "group_size", "result", "container",
            "fuel_charges", "duration_ticks", "conditions", "neoforge:conditions", "group");

    private final PotionMatcher input;
    private final int groupSize;
    private final ItemStack result;
    private final Item container;
    private final int fuelCharges;
    private final int durationTicks;

    public ReclamationRecipe(PotionMatcher input, int groupSize, ItemStack result, Item container, int fuelCharges, int durationTicks) {
        this.input = input;
        this.groupSize = groupSize;
        this.result = result;
        this.container = container;
        this.fuelCharges = fuelCharges;
        this.durationTicks = durationTicks;
    }

    public PotionMatcher input() {
        return input;
    }

    public int groupSize() {
        return groupSize;
    }

    public ItemStack result() {
        return result.copy();
    }

    public Item container() {
        return container;
    }

    public int fuelCharges() {
        return fuelCharges;
    }

    public int durationTicks() {
        return durationTicks;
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
        return result.copy();
    }

    @Override
    public boolean isSpecial() {
        return true;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return ModRecipeSerializers.RECLAMATION.get();
    }

    @Override
    public RecipeType<?> getType() {
        return ModRecipeTypes.RECLAMATION.get();
    }

    public static final class Serializer implements RecipeSerializer<ReclamationRecipe> {
        private static final MapCodec<ReclamationRecipe> CODEC = MapCodec.assumeMapUnsafe(Codec.PASSTHROUGH.flatXmap(
                dyn -> {
                    try {
                        JsonElement el = dyn.convert(JsonOps.INSTANCE).getValue();
                        return DataResult.success(fromJson(Json.object(el, "root")));
                    } catch (RuntimeException e) {
                        return DataResult.error(e::getMessage);
                    }
                },
                recipe -> DataResult.error(() -> "ReclamationRecipe encoding is not supported")
        ));

        private static final StreamCodec<RegistryFriendlyByteBuf, ReclamationRecipe> STREAM_CODEC = StreamCodec.of(
                Serializer::toNetwork, Serializer::fromNetwork);

        @Override
        public MapCodec<ReclamationRecipe> codec() {
            return CODEC;
        }

        @Override
        public StreamCodec<RegistryFriendlyByteBuf, ReclamationRecipe> streamCodec() {
            return STREAM_CODEC;
        }

        public static ReclamationRecipe fromJson(JsonObject json) {
            int schema = Json.integer(json, "schema_version", 1, 1, 1000);
            if (schema > 1) throw new JsonParseException("schema_version: " + schema + " is newer than this version understands (1)");
            PotionMatcher input = PotionMatcher.parse(Json.object(json, "input"), "input");
            int group = Json.integer(json, "group_size", 3, 1, 6);
            JsonObject resultJson = Json.object(json, "result");
            Item resultItem = DistillationRecipe.item(resultJson, "result");
            int count = Json.integer(resultJson, "count", 1, 1, 4);
            Item container = DistillationRecipe.item(Json.object(json, "container"), "container");
            int fuel = Json.integer(json, "fuel_charges", 1, 0, 20);
            int duration = Json.integer(json, "duration_ticks", 200, 20, 1200);
            for (String f : Json.unknown(json, KNOWN)) com.otectus.immersivebrewing.ImmersiveBrewing.LOGGER.warn("Immersive Brewing: reclamation recipe: {}: unknown field ignored", f);
            return new ReclamationRecipe(input, group, new ItemStack(resultItem, count), container, fuel, duration);
        }

        public static ReclamationRecipe fromNetwork(RegistryFriendlyByteBuf buf) {
            return new ReclamationRecipe(PotionMatcher.read(buf), buf.readVarInt(),
                    ItemStack.OPTIONAL_STREAM_CODEC.decode(buf),
                    ByteBufCodecs.registry(Registries.ITEM).decode(buf),
                    buf.readVarInt(), buf.readVarInt());
        }

        public static void toNetwork(RegistryFriendlyByteBuf buf, ReclamationRecipe r) {
            r.input.write(buf);
            buf.writeVarInt(r.groupSize);
            ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, r.result);
            ByteBufCodecs.registry(Registries.ITEM).encode(buf, r.container);
            buf.writeVarInt(r.fuelCharges);
            buf.writeVarInt(r.durationTicks);
        }
    }
}
