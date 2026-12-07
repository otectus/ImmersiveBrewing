package com.otectus.immersivebrewing.recipe;

import com.mojang.serialization.MapCodec;
import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.config.CommonConfig;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.conditions.ICondition;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import java.util.function.BooleanSupplier;

/**
 * Recipe conditions for the optional sister-mod paths, read while datapacks load (so they use the COMMON config).
 */
public final class ModConditions {
    public static final DeferredRegister<MapCodec<? extends ICondition>> CONDITIONS =
            DeferredRegister.create(NeoForgeRegistries.Keys.CONDITION_CODECS, ImmersiveBrewing.MOD_ID);

    public record Simple(MapCodec<Simple> codec, BooleanSupplier test) implements ICondition {
        @Override
        public boolean test(IContext context) {
            return test.getAsBoolean();
        }

        @Override
        public MapCodec<Simple> codec() {
            return codec;
        }
    }

    private static final MapCodec<Simple> SMITHING_FALLBACK_CODEC = MapCodec.unit(() -> new Simple(ModConditions.SMITHING_FALLBACK_CODEC, () -> !smithingActive()));
    private static final MapCodec<Simple> SMITHING_ACTIVE_CODEC = MapCodec.unit(() -> new Simple(ModConditions.SMITHING_ACTIVE_CODEC, ModConditions::smithingActive));
    private static final MapCodec<Simple> TANNING_ENABLED_CODEC = MapCodec.unit(() -> new Simple(ModConditions.TANNING_ENABLED_CODEC, ModConditions::tanningActive));

    public static final DeferredHolder<MapCodec<? extends ICondition>, MapCodec<Simple>> SMITHING_FALLBACK =
            CONDITIONS.register("smithing_fallback", () -> SMITHING_FALLBACK_CODEC);
    public static final DeferredHolder<MapCodec<? extends ICondition>, MapCodec<Simple>> SMITHING_ACTIVE =
            CONDITIONS.register("smithing_active", () -> SMITHING_ACTIVE_CODEC);
    public static final DeferredHolder<MapCodec<? extends ICondition>, MapCodec<Simple>> TANNING_ENABLED =
            CONDITIONS.register("tanning_enabled", () -> TANNING_ENABLED_CODEC);

    public static boolean smithingActive() {
        return ModList.get().isLoaded("immersive_smithing") && CommonConfig.get(CommonConfig.SMITHING_INTEGRATION);
    }

    public static boolean tanningActive() {
        return ModList.get().isLoaded("immersive_tanning") && CommonConfig.get(CommonConfig.TANNING_INTEGRATION);
    }

    private ModConditions() {}
}
