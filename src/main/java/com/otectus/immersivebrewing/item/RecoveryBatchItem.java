package com.otectus.immersivebrewing.item;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.otectus.immersivebrewing.batch.JobLedger;
import com.otectus.immersivebrewing.batch.LedgerCodec;
import com.otectus.immersivebrewing.registry.ModDataComponents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Optional;

/**
 * A broken station's open job, packaged whole (spec 20.4): the ledger with its bottles, reagents, fuel and simulation
 * state.
 */
public class RecoveryBatchItem extends Item {
    public static final String KEY = "immersive_brewing_recovery";

    public record Data(int schema, ResourceLocation station, CompoundTag ledger, Component summary) {
        public static final Codec<Data> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.INT.optionalFieldOf("schema", 1).forGetter(Data::schema),
                ResourceLocation.CODEC.fieldOf("station").forGetter(Data::station),
                CompoundTag.CODEC.fieldOf("ledger").forGetter(d -> d.ledger.copy()),
                ComponentSerialization.CODEC.fieldOf("summary").forGetter(Data::summary)
        ).apply(instance, Data::new));

        public static final StreamCodec<RegistryFriendlyByteBuf, Data> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Data::schema,
                ResourceLocation.STREAM_CODEC, Data::station,
                ByteBufCodecs.COMPOUND_TAG, d -> d.ledger.copy(),
                ComponentSerialization.TRUSTED_STREAM_CODEC, Data::summary,
                Data::new
        );

        public Data {
            ledger = ledger.copy();
        }

        @Override
        public CompoundTag ledger() {
            return ledger.copy();
        }
    }

    public RecoveryBatchItem(Properties properties) {
        super(properties);
    }

    public static ItemStack create(ItemStack item, ResourceLocation station, JobLedger ledger, Component summary) {
        return create(item, station, ledger, summary, LedgerCodec.defaultRegistries());
    }

    public static ItemStack create(ItemStack item, ResourceLocation station, JobLedger ledger, Component summary,
                                   HolderLookup.Provider registries) {
        if (ledger.oversizedRaw()) {
            throw new IllegalStateException("cannot extract oversized opaque ledger into Recovery Batch item");
        }
        CompoundTag saved = LedgerCodec.save(ledger, registries);
        item.set(ModDataComponents.RECOVERY_BATCH.get(),
                new Data(1, station, saved, summary));
        return item;
    }

    /** Whether {@code operation} is valid for a station with id {@code stationId}. */
    public static boolean operationMatchesStation(ResourceLocation stationId, com.otectus.immersivebrewing.batch.Operation operation) {
        if (stationId == null || operation == null) return false;
        String path = stationId.getPath();
        return switch (operation) {
            case BREW, FINISH -> "brewers_kettle".equals(path);
            case PREPARE -> "apothecary_mortar".equals(path);
            case PURIFY, RECLAIM -> "alembic".equals(path);
        };
    }

    @Nullable
    public static ResourceLocation station(ItemStack stack) {
        Data data = stack.get(ModDataComponents.RECOVERY_BATCH.get());
        return data == null ? null : data.station();
    }

    public static Optional<JobLedger> ledger(ItemStack stack, HolderLookup.Provider registries) {
        Data data = stack.get(ModDataComponents.RECOVERY_BATCH.get());
        if (data == null || data.ledger().isEmpty()) return Optional.empty();
        return Optional.of(LedgerCodec.load(data.ledger(), registries));
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        Data data = stack.get(ModDataComponents.RECOVERY_BATCH.get());
        if (data == null) {
            tooltip.add(Component.translatable("tooltip.immersive_brewing.recovery.empty").withStyle(ChatFormatting.RED));
            return;
        }
        if (!data.summary().getString().isEmpty()) {
            tooltip.add(data.summary().copy().withStyle(ChatFormatting.GRAY));
        }
        tooltip.add(Component.translatable("tooltip.immersive_brewing.recovery.install").withStyle(ChatFormatting.DARK_GRAY));
    }

    @Override
    public boolean canFitInsideContainerItems() {
        return false;
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return stack.has(ModDataComponents.RECOVERY_BATCH.get());
    }
}
