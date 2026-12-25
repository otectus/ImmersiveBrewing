package com.otectus.immersivebrewing.event;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.config.BrewingMode;
import com.otectus.immersivebrewing.config.ServerConfig;
import com.otectus.immersivebrewing.network.ModNetwork;
import com.otectus.immersivebrewing.recipe.CoverageIndex;
import com.otectus.immersivebrewing.recipe.PlanIndex;
import com.otectus.immersivebrewing.recipe.adapter.RegistryQuery;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.BrewingStandMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.alchemy.PotionBrewing;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.brewing.PotionBrewEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Replacement mode at the ordinary brewing stand (spec 14, 1.5.0 §3.5). In {@link BrewingMode#REPLACE_COVERED} a stand
 * whose ingredient and bottles form only covered transformations is stopped before it spends blaze powder or time
 * (through {@code BrewingStandBlockEntityMixin}); {@link PotionBrewEvent.Pre} cancellation is the backstop. A cycle
 * mixing covered and uncovered bottles passes through whole. Stand notices throttle repeats until contents change or
 * five seconds (100 ticks) elapse.
 */
@EventBusSubscriber(modid = ImmersiveBrewing.MOD_ID, bus = EventBusSubscriber.Bus.GAME)
public final class BrewingStandGuard {
    private static final int NOTICE_REPEAT_TICKS = 100;

    private record NoticeState(long contentsHash, long sentTick) {}

    private static final Map<UUID, NoticeState> LAST_NOTICE = new HashMap<>();

    public static void forget(UUID playerId) {
        if (playerId != null) LAST_NOTICE.remove(playerId);
    }

    public static void clear() {
        LAST_NOTICE.clear();
    }

    /** Stand slot layout: bottles 0..2, ingredient 3. */
    public static boolean blocks(NonNullList<ItemStack> items) {
        return blocks(RegistryQuery.activeBrewing(), items);
    }

    public static boolean blocks(PotionBrewing potionBrewing, NonNullList<ItemStack> items) {
        if (ServerConfig.brewingMode() != BrewingMode.REPLACE_COVERED) return false;
        if (items.size() < 4 || items.get(3).isEmpty()) return false;
        return RegistryQuery.withBrewing(potionBrewing, () -> coverage().coversStand(items.get(3), items.get(0), items.get(1), items.get(2)));
    }

    private static CoverageIndex coverage() {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server != null) PlanIndex.get(server.getRecipeManager());
        return CoverageIndex.server();
    }

    private static long hashSlots(NonNullList<ItemStack> items, HolderLookup.Provider registries) {
        long h = 17L;
        for (int i = 0; i < 4 && i < items.size(); i++) {
            ItemStack s = items.get(i);
            h = 31L * h + (s.isEmpty() ? 0 : s.save(registries).hashCode());
        }
        return h;
    }

    /**
     * Explains a refused stand to whoever has it open using the identical {@link #blocks} verdict, throttled until the
     * stand's four input/ingredient slots change or five seconds (100 ticks) elapse (§3.5).
     */
    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        if (ServerConfig.brewingMode() != BrewingMode.REPLACE_COVERED || !(player.containerMenu instanceof BrewingStandMenu menu)) {
            LAST_NOTICE.remove(player.getUUID());
            return;
        }
        if (player.tickCount % 5 != 0) return;
        NonNullList<ItemStack> items = NonNullList.withSize(4, ItemStack.EMPTY);
        for (int i = 0; i < 4 && i < menu.slots.size(); i++) items.set(i, menu.slots.get(i).getItem());
        if (!blocks(player.level().potionBrewing(), items)) {
            LAST_NOTICE.remove(player.getUUID());
            return;
        }
        long hash = hashSlots(items, player.registryAccess());
        long now = player.server == null ? player.tickCount : player.server.getTickCount();
        NoticeState prev = LAST_NOTICE.get(player.getUUID());
        if (prev == null || prev.contentsHash() != hash || (now - prev.sentTick()) >= NOTICE_REPEAT_TICKS) {
            LAST_NOTICE.put(player.getUUID(), new NoticeState(hash, now));
            ModNetwork.notice(player, Component.translatable("notice.immersive_brewing.stand_covered"), true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onBrew(PotionBrewEvent.Pre event) {
        if (ServerConfig.brewingMode() != BrewingMode.REPLACE_COVERED) return;
        if (event.getLength() < 4) return;
        NonNullList<ItemStack> items = NonNullList.withSize(4, ItemStack.EMPTY);
        for (int i = 0; i < 4; i++) items.set(i, event.getItem(i));
        if (blocks(items)) {
            event.setCanceled(true);
        }
    }

    private BrewingStandGuard() {}
}
