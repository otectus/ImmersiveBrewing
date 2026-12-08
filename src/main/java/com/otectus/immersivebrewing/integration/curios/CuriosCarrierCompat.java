package com.otectus.immersivebrewing.integration.curios;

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
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Optional, zero-dependency bridge to Curios belt/accessory slots so {@code BatchCarrierItem} works from an equipped
 * Curios slot when Curios is installed, without introducing a compile or runtime dependency when it is absent.
 */
public final class CuriosCarrierCompat {
    public record EquippedCarrier(ItemStack stack, Consumer<ItemStack> commit) {}

    public static volatile @Nullable Function<Player, EquippedCarrier> testOverride;

    private static volatile boolean initialized;
    @Nullable private static Method getCuriosInventory;
    @Nullable private static Method findCuriosByTag;
    @Nullable private static Method findFirstCurio;
    @Nullable private static Method setEquippedCurio;
    @Nullable private static Method slotResultStack;
    @Nullable private static Method slotResultContext;
    @Nullable private static Method slotContextIdentifier;
    @Nullable private static Method slotContextIndex;

    @Nullable
    public static EquippedCarrier findEquippedCarrier(Player player) {
        var override = testOverride;
        if (override != null && player != null) return override.apply(player);
        if (player == null || !ModList.get().isLoaded("curios")) return null;
        if (!ensureHandles()) return null;
        try {
            Object optRaw = getCuriosInventory.invoke(null, (LivingEntity) player);
            if (!(optRaw instanceof LazyOptional<?> lazy)) return null;
            Optional<?> resolved = lazy.resolve();
            if (resolved.isEmpty()) return null;
            Object handler = resolved.get();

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
            return new EquippedCarrier(stack.copy(), updated -> {
                try {
                    setEquippedCurio.invoke(handler, identifier, index, updated.copy());
                } catch (ReflectiveOperationException ignored) {
                }
            });
        } catch (ReflectiveOperationException ignored) {
            return null;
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

                getCuriosInventory = api.getMethod("getCuriosInventory", LivingEntity.class);
                findCuriosByTag = handler.getMethod("findCurios", String[].class);
                findFirstCurio = handler.getMethod("findFirstCurio", Predicate.class);
                setEquippedCurio = handler.getMethod("setEquippedCurio", String.class, int.class, ItemStack.class);
                slotResultStack = slotResult.getMethod("stack");
                slotResultContext = slotResult.getMethod("slotContext");
                slotContextIdentifier = slotContext.getMethod("identifier");
                slotContextIndex = slotContext.getMethod("index");
            } catch (ReflectiveOperationException e) {
                getCuriosInventory = null;
            }
            initialized = true;
            return getCuriosInventory != null;
        }
    }

    private CuriosCarrierCompat() {}
}
