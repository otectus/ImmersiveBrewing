package com.otectus.immersivebrewing.integration.curios;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.config.CommonConfig;
import com.otectus.immersivebrewing.item.BatchCarrierItem;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.fml.ModList;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Optional, zero-dependency bridge to Curios belt/accessory slots (1.5.0 §3.4 P0-1).
 *
 * <p>Gated behind {@link CommonConfig#curiosEnabled()}, verifies all reflective methods once at initialization (logging
 * a single diagnostic if incompatible), and performs checked read-compare-write-readback on the captured
 * {@code (identifier, index)} slot. Any unavailable, mismatched, rejected, or ambiguous commit fails closed before
 * publishing the other half of a transfer and never retries against a newly discovered carrier.
 */
public final class CuriosCarrierCompat {

    public enum CommitStatus { COMMITTED, REJECTED, AMBIGUOUS }

    @FunctionalInterface
    public interface SlotCommit {
        /**
         * Checked compare-write-readback on the captured Curios slot.
         * Returns {@link CommitStatus#COMMITTED} only when the live slot matched {@code expectedOriginal}, accepted
         * {@code updated}, and read back equal to {@code updated}.
         */
        CommitStatus commit(Player player, ItemStack expectedOriginal, ItemStack updated);
    }

    public record EquippedCarrier(String identifier, int index, ItemStack stack, SlotCommit commit) {
        public CommitStatus tryCommit(Player player, ItemStack expectedOriginal, ItemStack updated) {
            if (player == null || expectedOriginal == null || updated == null || commit == null) {
                return CommitStatus.REJECTED;
            }
            if (!CommonConfig.curiosEnabled()) return CommitStatus.REJECTED;
            return commit.commit(player, expectedOriginal.copy(), updated.copy());
        }
    }

    public static volatile @Nullable Function<Player, EquippedCarrier> testOverride;

    private static volatile boolean initialized;
    private static volatile boolean diagnosticLogged;
    @Nullable private static Method getCuriosInventory;
    @Nullable private static Method findCuriosByTag;
    @Nullable private static Method findFirstCurio;
    @Nullable private static Method setEquippedCurio;
    @Nullable private static Method slotResultStack;
    @Nullable private static Method slotResultContext;
    @Nullable private static Method slotContextIdentifier;
    @Nullable private static Method slotContextIndex;

    /** True when Curios carrier access is permitted by common config AND the reflective bridge is verified usable. */
    public static boolean available() {
        if (!CommonConfig.curiosEnabled()) return false;
        if (testOverride != null) return true;
        return ModList.get() != null && ModList.get().isLoaded("curios") && ensureHandles();
    }

    @Nullable
    public static EquippedCarrier findEquippedCarrier(Player player) {
        if (player == null || !CommonConfig.curiosEnabled()) return null;
        var override = testOverride;
        if (override != null) return override.apply(player);
        if (ModList.get() == null || !ModList.get().isLoaded("curios")) return null;
        if (!ensureHandles()) return null;
        try {
            Object handler = resolveHandler(player);
            if (handler == null) return null;

            // Prefer belt slot first, then fall back to any Curios slot holding a BatchCarrierItem.
            Object match = null;
            Object beltListRaw = findCuriosByTag.invoke(handler, (Object) new String[] { "belt" });
            if (beltListRaw instanceof List<?> list) {
                for (Object sr : list) {
                    ItemStack candidate = (ItemStack) slotResultStack.invoke(sr);
                    if (candidate.getItem() instanceof BatchCarrierItem) {
                        match = sr;
                        break;
                    }
                }
            }
            if (match == null) {
                Predicate<ItemStack> pred = s -> s.getItem() instanceof BatchCarrierItem;
                Object optResult = findFirstCurio.invoke(handler, pred);
                if (optResult instanceof Optional<?> opt && opt.isPresent()) {
                    match = opt.get();
                }
            }
            if (match == null) return null;

            ItemStack stack = (ItemStack) slotResultStack.invoke(match);
            Object ctx = slotResultContext.invoke(match);
            String identifier = (String) slotContextIdentifier.invoke(ctx);
            int index = (Integer) slotContextIndex.invoke(ctx);
            if (identifier == null || index < 0) return null;

            return new EquippedCarrier(identifier, index, stack.copy(),
                    (targetPlayer, expectedOriginal, updated) -> commitSlot(targetPlayer, identifier, index, expectedOriginal, updated));
        } catch (ReflectiveOperationException | RuntimeException e) {
            logIncompatibleOnce("lookup failed: " + e.getClass().getSimpleName() + ": " + e.getMessage());
            return null;
        }
    }

    private static CommitStatus commitSlot(Player player, String identifier, int index,
                                           ItemStack expectedOriginal, ItemStack updated) {
        if (player == null || !player.isAlive() || player.isRemoved() || !CommonConfig.curiosEnabled() || !ensureHandles()) {
            return CommitStatus.REJECTED;
        }
        try {
            Object handler = resolveHandler(player);
            if (handler == null) return CommitStatus.REJECTED;
            ItemStack live = readSlot(handler, identifier, index);
            if (!ItemStack.matches(live, expectedOriginal)) {
                return CommitStatus.REJECTED;
            }
            setEquippedCurio.invoke(handler, identifier, index, updated.copy());
            ItemStack after = readSlot(handler, identifier, index);
            if (ItemStack.matches(after, updated)) {
                return CommitStatus.COMMITTED;
            }
            if (ItemStack.matches(after, expectedOriginal)) {
                return CommitStatus.REJECTED;
            }
            // Ambiguous partial state: attempt a single reconciliation back to expectedOriginal and fail closed.
            try {
                setEquippedCurio.invoke(handler, identifier, index, expectedOriginal.copy());
            } catch (ReflectiveOperationException | RuntimeException ignored) {
            }
            return CommitStatus.AMBIGUOUS;
        } catch (ReflectiveOperationException | RuntimeException e) {
            logIncompatibleOnce("commit failed on slot " + identifier + "[" + index + "]: " + e.getClass().getSimpleName());
            // Re-read to see if the slot remained unchanged or entered an ambiguous state.
            try {
                Object handler = resolveHandler(player);
                if (handler != null) {
                    ItemStack after = readSlot(handler, identifier, index);
                    if (ItemStack.matches(after, expectedOriginal)) return CommitStatus.REJECTED;
                    setEquippedCurio.invoke(handler, identifier, index, expectedOriginal.copy());
                }
            } catch (ReflectiveOperationException | RuntimeException ignored) {
            }
            return CommitStatus.AMBIGUOUS;
        }
    }

    @Nullable
    private static Object resolveHandler(Player player) throws ReflectiveOperationException {
        Object optRaw = getCuriosInventory.invoke(null, (LivingEntity) player);
        if (!(optRaw instanceof LazyOptional<?> lazy)) return null;
        Optional<?> resolved = lazy.resolve();
        return resolved.orElse(null);
    }

    private static ItemStack readSlot(Object handler, String identifier, int index) throws ReflectiveOperationException {
        Object raw = findCuriosByTag.invoke(handler, (Object) new String[] { identifier });
        if (raw instanceof List<?> list) {
            for (Object sr : list) {
                Object ctx = slotResultContext.invoke(sr);
                String id = (String) slotContextIdentifier.invoke(ctx);
                int idx = (Integer) slotContextIndex.invoke(ctx);
                if (identifier.equals(id) && idx == index) {
                    ItemStack s = (ItemStack) slotResultStack.invoke(sr);
                    return s == null ? ItemStack.EMPTY : s.copy();
                }
            }
        }
        return ItemStack.EMPTY;
    }

    private static void logIncompatibleOnce(String detail) {
        if (!diagnosticLogged) {
            diagnosticLogged = true;
            ImmersiveBrewing.LOGGER.warn("Immersive Brewing: Curios bridge disabled or incompatible ({}); hand carrier access remains active.", detail);
        }
    }

    private static boolean ensureHandles() {
        if (initialized) return getCuriosInventory != null;
        synchronized (CuriosCarrierCompat.class) {
            if (initialized) return getCuriosInventory != null;
            try {
                Class<?> api = Class.forName("top.theillusivec4.curios.api.CuriosApi");
                Class<?> handler = Class.forName("top.theillusivec4.curios.api.type.capability.ICuriosItemHandler");
                Class<?> slotResult = Class.forName("top.theillusivec4.curios.api.SlotResult");
                Class<?> slotContext = Class.forName("top.theillusivec4.curios.api.SlotContext");

                Method mGet = api.getMethod("getCuriosInventory", LivingEntity.class);
                Method mByTag = handler.getMethod("findCurios", String[].class);
                Method mFirst = handler.getMethod("findFirstCurio", Predicate.class);
                Method mSet = handler.getMethod("setEquippedCurio", String.class, int.class, ItemStack.class);
                Method mStack = slotResult.getMethod("stack");
                Method mCtx = slotResult.getMethod("slotContext");
                Method mId = slotContext.getMethod("identifier");
                Method mIdx = slotContext.getMethod("index");

                getCuriosInventory = mGet;
                findCuriosByTag = mByTag;
                findFirstCurio = mFirst;
                setEquippedCurio = mSet;
                slotResultStack = mStack;
                slotResultContext = mCtx;
                slotContextIdentifier = mId;
                slotContextIndex = mIdx;
            } catch (ReflectiveOperationException e) {
                getCuriosInventory = null;
                logIncompatibleOnce("missing reflective method: " + e.getMessage());
            }
            initialized = true;
            return getCuriosInventory != null;
        }
    }

    private CuriosCarrierCompat() {}
}
