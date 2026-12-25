package com.otectus.immersivebrewing.network.packet;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.blockentity.ApothecaryRackBlockEntity;
import com.otectus.immersivebrewing.blockentity.BatchStaging;
import com.otectus.immersivebrewing.menu.ApothecaryRackMenu;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Checked preview or commit request for transferring items between an open Apothecary Rack and an explicit
 * Batch Carrier slot (Protocol 10 §3.6). Rejects {@link BatchStaging#NO_CARRIER}.
 */
public record RackTransferC2S(BlockPos pos, int menuId, int request, Direction direction, int carrierSlot, boolean commit)
        implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<RackTransferC2S> TYPE =
            new CustomPacketPayload.Type<>(ImmersiveBrewing.id("rack_transfer_c2s"));
    public static final StreamCodec<FriendlyByteBuf, RackTransferC2S> STREAM_CODEC =
            StreamCodec.ofMember(RackTransferC2S::encode, RackTransferC2S::decode);

    public enum Direction { PACK, RESTOCK }

    public RackTransferC2S {
        if (menuId < 0) throw new IllegalArgumentException("rack transfer requires open menu id");
        if (request < 0) throw new IllegalArgumentException("rack transfer request must be nonnegative");
        if (!validExplicitCarrier(carrierSlot)) {
            throw new IllegalArgumentException("rack transfer requires explicit carrier slot: " + carrierSlot);
        }
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static boolean validExplicitCarrier(int slot) {
        return (slot >= 0 && slot < 36)
                || slot == BatchStaging.OFFHAND_CARRIER
                || slot == BatchStaging.CURIOS_CARRIER;
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeBlockPos(pos);
        buf.writeVarInt(menuId);
        buf.writeVarInt(request);
        buf.writeEnum(direction);
        buf.writeVarInt(carrierSlot);
        buf.writeBoolean(commit);
    }

    public static RackTransferC2S decode(FriendlyByteBuf buf) {
        BlockPos pos = buf.readBlockPos();
        int menuId = buf.readVarInt();
        int request = buf.readVarInt();
        Direction direction = buf.readEnum(Direction.class);
        int carrierSlot = buf.readVarInt();
        boolean commit = buf.readBoolean();
        return new RackTransferC2S(pos, menuId, request, direction, carrierSlot, commit);
    }

    public void handle(IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer player)) return;
            if (!(player.containerMenu instanceof ApothecaryRackMenu menu)
                    || menu.containerId != menuId
                    || !menu.pos().equals(pos)
                    || !menu.stillValid(player)) {
                return;
            }
            ApothecaryRackBlockEntity rack = menu.rack();
            if (rack != null) {
                rack.handleRackTransfer(player, menu, this);
            }
        });
    }
}
