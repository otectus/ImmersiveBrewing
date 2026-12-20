package com.otectus.immersivebrewing.recipe;

import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.otectus.immersivebrewing.data.Json;
import com.otectus.immersivebrewing.potion.PotionContentsService;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionContents;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;
import java.util.Objects;

/**
 * A potion container identity in a plan: item, optional potion id, and how strictly a real stack must match
 * (spec 16.2 {@code "match"}). An output spec may say {@code "potion": "same"} to keep the input's potion.
 */
public record PotionSpec(Item item, @Nullable Holder<Potion> potion, Match match, boolean samePotion) {

    public static final StreamCodec<RegistryFriendlyByteBuf, PotionSpec> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public PotionSpec decode(RegistryFriendlyByteBuf buf) {
            return read(buf);
        }

        @Override
        public void encode(RegistryFriendlyByteBuf buf, PotionSpec spec) {
            spec.write(buf);
        }
    };

    public enum Match {
        /** Item, potion and every other component must equal the canonical form; display name/lore may differ. */
        CANONICAL,
        /** Item and potion id only; foreign components are allowed and travel to the adapter. */
        POTION,
        /** Item only, any potion (container conversions). */
        ITEM;

        static Match parse(String value) {
            for (Match m : values()) if (m.name().toLowerCase(Locale.ROOT).equals(value)) return m;
            throw new JsonParseException("match: '" + value + "' is not one of canonical, potion, item");
        }
    }

    public static PotionSpec parse(JsonObject json, String field, boolean output) {
        ResourceLocation itemId = Json.id(json, "item");
        Item item = BuiltInRegistries.ITEM.getOptional(itemId).orElse(null);
        if (item == null || item == Items.AIR) throw new JsonParseException(field + ".item: unknown item " + itemId);
        Holder<Potion> potion = null;
        boolean same = false;
        if (json.has("potion")) {
            String value = Json.string(json, "potion");
            if (output && value.equals("same")) {
                same = true;
            } else {
                ResourceLocation potionId = Json.id(value, field + ".potion");
                potion = BuiltInRegistries.POTION.getHolder(potionId)
                        .orElseThrow(() -> new JsonParseException(field + ".potion: unknown potion " + potionId));
            }
        }
        Match match = Match.parse(Json.optString(json, "match", potion != null ? "canonical" : "item"));
        if (match == Match.POTION && potion == null && !same) {
            throw new JsonParseException(field + ": match 'potion' needs a potion");
        }
        return new PotionSpec(item, potion, match, same);
    }

    /** The canonical example stack for this spec (for an output with "same", the given input's potion). */
    public ItemStack stack(@Nullable Holder<Potion> input) {
        Holder<Potion> p = samePotion ? input : potion;
        return p != null ? PotionContents.createItemStack(item, p) : new ItemStack(item);
    }

    public boolean matches(ItemStack stack) {
        if (stack.isEmpty() || stack.getItem() != item) return false;
        if (match == Match.ITEM) return true;
        Holder<Potion> actual = PotionContentsService.potionHolder(stack).orElse(null);
        if (potion == null) {
            if (actual != null) return false;
        } else if (actual == null || !actual.is(potion)) {
            return false;
        }
        if (match == Match.POTION) return true;
        return ItemStack.isSameItemSameComponents(PotionContentsService.canonicalWithoutDisplay(stack), stack(null));
    }

    /** Whether an actual output satisfies this expected-output spec, given the step's input. */
    public boolean accepts(ItemStack output, ItemStack input) {
        if (output.isEmpty() || output.getItem() != item) return false;
        if (match == Match.ITEM) return true;
        Holder<Potion> expected = samePotion ? PotionContentsService.potionHolder(input).orElse(null) : potion;
        Holder<Potion> actual = PotionContentsService.potionHolder(output).orElse(null);
        if (expected == null ? actual != null : (actual == null || !actual.is(expected))) return false;
        if (match == Match.POTION) return true;
        if (!PotionContentsService.isCanonical(output)) return false;
        if (samePotion) return PotionContentsService.sameContentsIgnoringDisplay(output, input);
        return ItemStack.isSameItemSameComponents(PotionContentsService.canonicalWithoutDisplay(output), stack(null));
    }

    public void write(RegistryFriendlyByteBuf buf) {
        ByteBufCodecs.registry(Registries.ITEM).encode(buf, item);
        buf.writeBoolean(potion != null);
        if (potion != null) {
            ResourceLocation key = potion.unwrapKey().map(k -> k.location())
                    .orElseGet(() -> Objects.requireNonNull(BuiltInRegistries.POTION.getKey(potion.value())));
            buf.writeResourceLocation(key);
        }
        buf.writeEnum(match);
        buf.writeBoolean(samePotion);
    }

    public static PotionSpec read(RegistryFriendlyByteBuf buf) {
        Item item = ByteBufCodecs.registry(Registries.ITEM).decode(buf);
        Holder<Potion> potion = buf.readBoolean()
                ? BuiltInRegistries.POTION.getHolder(buf.readResourceLocation()).orElse(null)
                : null;
        return new PotionSpec(item, potion, buf.readEnum(Match.class), buf.readBoolean());
    }
}
