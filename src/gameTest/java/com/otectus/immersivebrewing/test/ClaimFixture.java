package com.otectus.immersivebrewing.test;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * A stand-in for a claim or protection mod, for GameTests only: it refuses Forge's block-use hook for one player at one
 * position, in either of the two ways real protection mods do it (cancelling the event, or leaving it running with
 * {@code useBlock = DENY}), optionally only from the n-th hook call on. It counts the server-side hook calls per player, so
 * a test sees exactly how often Brewing and the library asked. Never shipped.
 */
final class ClaimFixture {
    enum Mode { CANCEL, DENY_BLOCK }

    private record Claim(BlockPos pos, Mode mode, int allowFirst, AtomicInteger seen) {}

    private static final Map<UUID, Claim> CLAIMS = new ConcurrentHashMap<>();
    private static final Map<UUID, AtomicInteger> CALLS = new ConcurrentHashMap<>();

    static {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, ClaimFixture::onUse);
    }

    private static void onUse(PlayerInteractEvent.RightClickBlock event) {
        if (event.getLevel().isClientSide()) return;
        UUID id = event.getEntity().getUUID();
        CALLS.computeIfAbsent(id, k -> new AtomicInteger()).incrementAndGet();
        Claim claim = CLAIMS.get(id);
        if (claim == null || !claim.pos().equals(event.getPos())) return;
        if (claim.seen().incrementAndGet() <= claim.allowFirst()) return;
        if (claim.mode() == Mode.CANCEL) event.setCanceled(true);
        else event.setUseBlock(Event.Result.DENY);
    }

    /** Refuses every block use of {@code player} at {@code pos} from now on. */
    static void claim(Player player, BlockPos pos, Mode mode) {
        claimAfter(player, pos, mode, 0);
    }

    /** Lets the first {@code allowFirst} uses through, then refuses (a decision that changes between two askers). */
    static void claimAfter(Player player, BlockPos pos, Mode mode, int allowFirst) {
        CLAIMS.put(player.getUUID(), new Claim(pos.immutable(), mode, allowFirst, new AtomicInteger()));
    }

    static void release(Player player) {
        CLAIMS.remove(player.getUUID());
    }

    /** Server-side block-use hook calls seen for this player so far. */
    static int calls(Player player) {
        AtomicInteger n = CALLS.get(player.getUUID());
        return n == null ? 0 : n.get();
    }

    private ClaimFixture() {}
}
