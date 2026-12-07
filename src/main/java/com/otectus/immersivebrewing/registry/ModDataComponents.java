package com.otectus.immersivebrewing.registry;

import com.mojang.serialization.Codec;
import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.item.CarrierContents;
import com.otectus.immersivebrewing.item.KitData;
import com.otectus.immersivebrewing.item.RecoveryBatchItem;
import com.otectus.immersivebrewing.potion.BrewingMetadata;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Item data components replacing 1.20.1 stack NBT tags.
 */
public final class ModDataComponents {
    public static final DeferredRegister.DataComponents DATA_COMPONENTS =
            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, ImmersiveBrewing.MOD_ID);

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<BrewingMetadata>> BREWING_METADATA =
            DATA_COMPONENTS.registerComponentType("brewing_metadata", builder -> builder
                    .persistent(BrewingMetadata.CODEC)
                    .networkSynchronized(BrewingMetadata.STREAM_CODEC));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<KitData>> PREPARED_KIT =
            DATA_COMPONENTS.registerComponentType("prepared_kit", builder -> builder
                    .persistent(KitData.CODEC)
                    .networkSynchronized(KitData.STREAM_CODEC));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<CarrierContents.Slots>> CARRIER_CONTENTS =
            DATA_COMPONENTS.registerComponentType("carrier_contents", builder -> builder
                    .persistent(CarrierContents.Slots.CODEC)
                    .networkSynchronized(CarrierContents.Slots.STREAM_CODEC));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<CarrierContents.Meta>> CARRIER_META =
            DATA_COMPONENTS.registerComponentType("carrier_meta", builder -> builder
                    .persistent(CarrierContents.Meta.CODEC)
                    .networkSynchronized(CarrierContents.Meta.STREAM_CODEC));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Boolean>> CARRIER_STRAPPED =
            DATA_COMPONENTS.registerComponentType("strapped", builder -> builder
                    .persistent(Codec.BOOL)
                    .networkSynchronized(ByteBufCodecs.BOOL));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<RecoveryBatchItem.Data>> RECOVERY_BATCH =
            DATA_COMPONENTS.registerComponentType("recovery_batch", builder -> builder
                    .persistent(RecoveryBatchItem.Data.CODEC)
                    .networkSynchronized(RecoveryBatchItem.Data.STREAM_CODEC));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> FUEL_CHARGES =
            DATA_COMPONENTS.registerComponentType("fuel_charges", builder -> builder
                    .persistent(Codec.INT)
                    .networkSynchronized(ByteBufCodecs.VAR_INT));

    private ModDataComponents() {}
}
