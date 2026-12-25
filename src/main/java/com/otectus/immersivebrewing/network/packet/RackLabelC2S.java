package com.otectus.immersivebrewing.network.packet;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.blockentity.ApothecaryRackBlockEntity;
import com.otectus.immersivebrewing.menu.ApothecaryRackMenu;
import com.otectus.immersivebrewing.potion.BrewingMetadata;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Short shelf label (Protocol 10 §3.6). Position, open menu ID, distance, slot and text are all checked on the server. */
public record RackLabelC2S(BlockPos pos, int menuId, int slot, String label) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<RackLabelC2S> TYPE =
            new CustomPacketPayload.Type<>(ImmersiveBrewing.id("rack_label_c2_s"));
    public static final StreamCodec<FriendlyByteBuf, RackLabelC2S> STREAM_CODEC =
            StreamCodec.ofMember(RackLabelC2S::encode, RackLabelC2S::decode);
    private static final int MAX_WIRE = 64;

    public RackLabelC2S {
        if (menuId < 0) throw new IllegalArgumentException("rack label menuId < 0");
        if (label == null || label.length() > MAX_WIRE) throw new IllegalArgumentException("rack label wire length");
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeBlockPos(pos);
        buf.writeVarInt(menuId);
        buf.writeByte(slot);
        buf.writeUtf(label, MAX_WIRE);
    }

    public static RackLabelC2S decode(FriendlyByteBuf buf) {
        return new RackLabelC2S(buf.readBlockPos(), buf.readVarInt(), buf.readUnsignedByte(), buf.readUtf(MAX_WIRE));
    }

    public void handle(IPayloadContext ctx) {
        if (ctx.player() instanceof ServerPlayer player) apply(player);
    }

    public boolean apply(ServerPlayer player) {
        if (slot < 0 || slot >= ApothecaryRackBlockEntity.SLOTS || !BrewingMetadata.Text.valid(label, ApothecaryRackBlockEntity.MAX_LABEL)) return false;
        if (!(player.containerMenu instanceof ApothecaryRackMenu menu)
                || menu.containerId != menuId
                || !menu.pos().equals(pos)
                || !menu.stillValid(player)) return false;
        ApothecaryRackBlockEntity rack = menu.rack();
        return rack != null && rack.setLabel(slot, label);
    }
}
