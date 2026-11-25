package com.otectus.immersivebrewing.integration.diegesis;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.interaction.WorkshopPresence;
import com.otectus.immersivebrewing.workshop.WorkshopKind;
import com.pockyl.diegesis.api.state.SlotRef;
import com.pockyl.diegesis.api.state.TankContents;
import com.pockyl.diegesis.api.station.StationContext;
import com.pockyl.diegesis.api.station.StationLogic;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * What Diegesis asks the server about a Brewing station session. It is a presentation session only:
 * <ul>
 * <li>{@link #onOpen}: the session must belong to a working view Brewing opened (its presence at that station); anything else
 * is closed again once the library finishes opening it.</li>
 * <li>{@link #onClose}: the library ended the session (Escape on its screen, its own reach or life checks, a logout): the
 * player's Brewing working view ends too, which releases only that player's part leases. The batch follows its own rules:
 * closing a view never seals or cancels it.</li>
 * <li>Every library mutation is refused: no slot, tank, pour, output, control, button or custom action reaches Brewing through
 * the library. Brewing's own intent channel carries every action.</li>
 * <li>{@link #tick} does nothing: {@code StationBlockEntity.workshopTick} is the only process tick, and attendance is
 * Brewing's (the library's user list is not a participant list).</li>
 * </ul>
 */
final class BrewingStationLogic implements StationLogic {
    private final WorkshopKind kind;

    BrewingStationLogic(WorkshopKind kind) {
        this.kind = kind;
    }

    @Override
    public void onOpen(StationContext station, Player player) {
        if (!(player instanceof ServerPlayer sp)) return;
        BlockPos pos = station.pos().immutable();
        WorkshopPresence.Presence presence = WorkshopPresence.of(sp.getUUID());
        if (presence != null && presence.pos().equals(pos) && presence.kind() == kind && presence.dimension() == sp.level().dimension()) return;
        // Not a view Brewing opened: leave it as soon as the library has finished opening it.
        sp.server.tell(new TickTask(sp.server.getTickCount(), () -> {
            try {
                DiegesisHost.closeSession(sp, pos);
            } catch (RuntimeException e) {
                ImmersiveBrewing.LOGGER.error("Immersive Brewing: could not end an unexpected Diegesis session at {}", pos, e);
            }
        }));
    }

    @Override
    public void onClose(StationContext station, Player player) {
        if (player instanceof ServerPlayer sp) DiegesisHost.closedByLibrary(sp, station.pos());
    }

    @Override
    public boolean mayPlace(StationContext station, Player player, SlotRef slot, ItemStack stack) {
        return false;
    }

    @Override
    public boolean mayTake(StationContext station, Player player, SlotRef slot) {
        return false;
    }

    @Override
    public ItemStack takeOutput(StationContext station, Player player, String output) {
        return ItemStack.EMPTY;
    }

    @Override
    public boolean mayPour(StationContext station, Player player, String from, String to, TankContents contents) {
        return false;
    }

    @Override
    public void onControlChanged(StationContext station, Player player, String control, float value) {
        // Not used: burners, valves and the diverter are Brewing parts (SET_CONTROL intents).
    }

    @Override
    public void onButton(StationContext station, Player player, String button) {
        // Not used.
    }

    @Override
    public void onCustomAction(StationContext station, Player player, String action, CompoundTag data) {
        // Not used: one gesture has one transport, Brewing's intent channel.
    }

    @Override
    public void tick(StationContext station) {
        // Deliberately empty: the station's own workshopTick is the sole process tick.
    }
}
