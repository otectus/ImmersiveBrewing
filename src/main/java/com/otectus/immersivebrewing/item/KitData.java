package com.otectus.immersivebrewing.item;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.otectus.immersivebrewing.potion.QualityMath;
import com.otectus.immersivebrewing.registry.ModDataComponents;
import com.otectus.immersivebrewing.registry.ModItems;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import java.util.Objects;
import java.util.Optional;

/**
 * A prepared reagent kit's data (spec 6): the exact source reagent it consumed, how many serving groups it covers, the
 * preparation profile and the fixed extraction score. One registered item carries every kit; identical kits stack, and a
 * kit can never be unpacked, re-ground or count for extra servings.
 */
public record KitData(int schema, ItemStack source, int groups, ResourceLocation profile, int extraction) {
    public static final String KEY = "immersive_brewing_kit";
    public static final int SCHEMA = 1;

    public static final Codec<KitData> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.INT.optionalFieldOf("schema", SCHEMA).forGetter(KitData::schema),
            ItemStack.SINGLE_ITEM_CODEC.fieldOf("source").forGetter(k -> k.source.copyWithCount(1)),
            Codec.INT.fieldOf("groups").forGetter(KitData::groups),
            ResourceLocation.CODEC.fieldOf("profile").forGetter(KitData::profile),
            Codec.INT.fieldOf("extraction").forGetter(KitData::extraction)
    ).apply(instance, KitData::new));

    public static final StreamCodec<RegistryFriendlyByteBuf, KitData> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, KitData::schema,
            ItemStack.STREAM_CODEC, k -> k.source.copyWithCount(1),
            ByteBufCodecs.VAR_INT, KitData::groups,
            ResourceLocation.STREAM_CODEC, KitData::profile,
            ByteBufCodecs.VAR_INT, KitData::extraction,
            KitData::new
    );

    public KitData(ItemStack source, int groups, ResourceLocation profile, int extraction) {
        this(SCHEMA, source, groups, profile, extraction);
    }

    public KitData {
        source = source.copyWithCount(1);
        groups = Math.max(1, Math.min(4, groups));
        extraction = QualityMath.clampScore(extraction);
    }

    @Override
    public ItemStack source() {
        return source.copy();
    }

    public ItemStack toStack(int count) {
        ItemStack stack = new ItemStack(ModItems.PREPARED_REAGENT_KIT.get(), count);
        stack.set(ModDataComponents.PREPARED_KIT.get(), this);
        return stack;
    }

    public static Optional<KitData> read(ItemStack stack) {
        if (!stack.is(ModItems.PREPARED_REAGENT_KIT.get())) return Optional.empty();
        KitData data = stack.get(ModDataComponents.PREPARED_KIT.get());
        if (data == null || data.schema() != SCHEMA || data.source.isEmpty()) return Optional.empty();
        return Optional.of(data);
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) return true;
        if (!(obj instanceof KitData other)) return false;
        return schema == other.schema
                && groups == other.groups
                && extraction == other.extraction
                && Objects.equals(profile, other.profile)
                && ItemStack.isSameItemSameComponents(source, other.source);
    }

    @Override
    public int hashCode() {
        return Objects.hash(schema, ItemStack.hashItemAndComponents(source), groups, profile, extraction);
    }
}
