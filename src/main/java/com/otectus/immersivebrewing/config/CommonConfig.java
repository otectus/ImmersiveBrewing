package com.otectus.immersivebrewing.config;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.fml.config.ModConfig;

/**
 * Integration switches (1.5.0 §4.2). COMMON (not per world) because recipe conditions read them while datapacks load,
 * before any SERVER config exists. Values are frozen at startup for clean restart semantics: editing the common TOML
 * while running logs a pending-restart notice without mutating active recipe conditions or Curios access.
 */
public final class CommonConfig {
    public static final ForgeConfigSpec SPEC;

    public static final ForgeConfigSpec.BooleanValue SMITHING_INTEGRATION;
    public static final ForgeConfigSpec.BooleanValue TANNING_INTEGRATION;
    public static final ForgeConfigSpec.BooleanValue ENCHANTING_INTEGRATION;
    public static final ForgeConfigSpec.BooleanValue CURIOS_INTEGRATION;

    private record Frozen(boolean smithing, boolean tanning, boolean enchanting, boolean curios) {}

    private static volatile Frozen frozen;
    private static volatile boolean restartPending;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();
        b.comment("Optional sister-mod and accessory integrations. Each applies only when the mod is installed; restart after edits.")
                .push("integrations");
        SMITHING_INTEGRATION = b.comment("Immersive Smithing: the iron brewing paddle is smithed (its crafting recipe stays as the fallback when off or absent).")
                .define("smithing", true);
        TANNING_INTEGRATION = b.comment("Immersive Tanning: offer the leather carrying-strap recipe for the Batch Carrier.")
                .define("tanning", true);
        ENCHANTING_INTEGRATION = b.comment("Brewing paddles accept Unbreaking and Mending at enchanting tables (Immersive Enchanting supplies its ritual there).")
                .define("enchanting", true);
        CURIOS_INTEGRATION = b.comment("Curios API: allow equipping and staging a Batch Carrier in an accessory slot on matching installations.")
                .define("curios", true);
        b.pop();
        SPEC = b.build();
    }

    public static boolean get(ForgeConfigSpec.BooleanValue value) {
        if (!SPEC.isLoaded()) return value.getDefault();
        Boolean current = value.get();
        return current != null ? current : value.getDefault();
    }

    /** Captures startup values on first load so live file edits never shift common integration flags mid-process. */
    public static void freezeFromSpec() {
        if (frozen != null) return;
        frozen = new Frozen(
                get(SMITHING_INTEGRATION),
                get(TANNING_INTEGRATION),
                get(ENCHANTING_INTEGRATION),
                get(CURIOS_INTEGRATION));
        restartPending = false;
    }

    /** Checks whether a live reload altered frozen startup switches and logs once without changing active behavior. */
    public static void checkPendingRestart() {
        Frozen base = frozen;
        if (base == null) {
            freezeFromSpec();
            return;
        }
        boolean changed = get(SMITHING_INTEGRATION) != base.smithing()
                || get(TANNING_INTEGRATION) != base.tanning()
                || get(ENCHANTING_INTEGRATION) != base.enchanting()
                || get(CURIOS_INTEGRATION) != base.curios();
        if (changed && !restartPending) {
            restartPending = true;
            ImmersiveBrewing.LOGGER.info(
                    "Immersive Brewing: immersive_brewing-common.toml changed while running; restart Minecraft to apply updated [integrations] settings");
        }
    }

    public static boolean pendingRestart() {
        return restartPending;
    }

    public static boolean smithingEnabled() {
        Frozen f = frozen;
        return f != null ? f.smithing() : get(SMITHING_INTEGRATION);
    }

    public static boolean tanningEnabled() {
        Frozen f = frozen;
        return f != null ? f.tanning() : get(TANNING_INTEGRATION);
    }

    public static boolean enchantingEnabled() {
        Frozen f = frozen;
        return f != null ? f.enchanting() : get(ENCHANTING_INTEGRATION);
    }

    public static boolean curiosEnabled() {
        Frozen f = frozen;
        return f != null ? f.curios() : get(CURIOS_INTEGRATION);
    }

    public static boolean is(ModConfig config) {
        return config.getSpec() == SPEC;
    }

    /** Test-only helper to clear the startup freeze between isolated unit tests. */
    public static void resetFreezeForTest() {
        frozen = null;
        restartPending = false;
    }

    private CommonConfig() {}
}
