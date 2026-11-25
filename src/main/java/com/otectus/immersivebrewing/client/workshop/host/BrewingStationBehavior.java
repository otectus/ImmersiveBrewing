package com.otectus.immersivebrewing.client.workshop.host;

import com.otectus.immersivebrewing.workshop.WorkshopKind;
import com.pockyl.diegesis.api.client.StationBehavior;
import com.pockyl.diegesis.api.client.StationView;
import com.pockyl.diegesis.api.event.SceneEvent;
import com.pockyl.diegesis.api.state.StationState;
import net.minecraft.world.item.ItemStack;

/**
 * The client behaviour of a Brewing station's Diegesis session (ADR-6): lifecycle only. The session's opening, scene
 * readiness and end are reported to {@link DiegesisClientHost}; the station's own screen ({@code WorkshopScreen}) takes every
 * input, so the library's scene events, item clicks, scrolls and shift-clicks are never turned into work here (the scenes
 * declare no nodes, slots or controls, and one gesture has one transport: Brewing's intents). Nothing in this class mutates
 * an item, sends a packet, plays a sound or advances a simulation; {@link #frame} and {@link #tick} are pure.
 */
final class BrewingStationBehavior implements StationBehavior {
    private final WorkshopKind kind;

    BrewingStationBehavior(StationView view, WorkshopKind kind) {
        this.kind = kind;
    }

    WorkshopKind kind() {
        return kind;
    }

    @Override
    public void onSceneReady(StationView view) {
        DiegesisClientHost.sceneReady(view);
    }

    @Override
    public void onOpen(StationView view) {
        DiegesisClientHost.opened(view, kind);
    }

    @Override
    public void onClose(StationView view) {
        DiegesisClientHost.closed(view);
    }

    @Override
    public void onStateChanged(StationView view, StationState.Changes changes) {
        // Empty schema: there is no library state to follow. Brewing's snapshots are the presentation source.
    }

    @Override
    public void onEvent(StationView view, SceneEvent event) {
        // No nodes: no strokes, grabs, pours or clicks of the library's own reach Brewing.
    }

    @Override
    public boolean onItemClick(StationView view, String node, ItemStack stack, int button, boolean shift) {
        return true;
    }

    @Override
    public boolean onScroll(StationView view, String node, double amount) {
        return true;
    }

    @Override
    public boolean onInventoryShiftClick(StationView view, int slot, ItemStack stack) {
        return true;
    }
}
