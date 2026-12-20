package com.otectus.immersivebrewing.registry;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.blockentity.ApothecaryRackBlockEntity;
import com.otectus.immersivebrewing.blockentity.StationBlockEntity;
import com.otectus.immersivebrewing.config.ServerConfig;
import com.otectus.immersivebrewing.item.CarrierItemHandler;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;

/** Registers block and item capabilities on NeoForge's capability event. */
public final class ModCapabilities {

    public static void register(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, ModBlockEntities.BREWERS_KETTLE.get(),
                (be, side) -> be.isRemoved() ? null : be.itemHandler(side));
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, ModBlockEntities.APOTHECARY_MORTAR.get(),
                (be, side) -> be.isRemoved() ? null : be.itemHandler(side));
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, ModBlockEntities.ALEMBIC.get(),
                (be, side) -> be.isRemoved() ? null : be.itemHandler(side));
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, ModBlockEntities.APOTHECARY_RACK.get(),
                (be, side) -> be.isRemoved() ? null : be.itemHandler());

        event.registerBlockEntity(Capabilities.FluidHandler.BLOCK, ModBlockEntities.BREWERS_KETTLE.get(),
                (be, side) -> be.isRemoved() ? null : be.fluidHandler(side));
        event.registerBlockEntity(Capabilities.FluidHandler.BLOCK, ModBlockEntities.ALEMBIC.get(),
                (be, side) -> be.isRemoved() ? null : be.fluidHandler(side));

        // Hidden while automation is off in both directions, so sorters and backpacks do not treat a carrier as a
        // container; a handler obtained while it was on still re-checks the switches on every insert and extract.
        event.registerItem(Capabilities.ItemHandler.ITEM,
                (stack, ctx) -> !stack.isEmpty()
                        && (ServerConfig.get(ServerConfig.ALLOW_AUTOMATION_INPUTS) || ServerConfig.get(ServerConfig.ALLOW_AUTOMATION_OUTPUTS))
                        ? new CarrierItemHandler(stack) : null,
                ModItems.BATCH_CARRIER.get());
    }

    private ModCapabilities() {}
}
