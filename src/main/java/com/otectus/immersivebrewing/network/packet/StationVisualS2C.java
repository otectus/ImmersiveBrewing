package com.otectus.immersivebrewing.network.packet;
import com.otectus.immersivebrewing.ImmersiveBrewing;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import com.otectus.immersivebrewing.blockentity.StationBlockEntity;
import com.otectus.immersivebrewing.blockentity.StationVisual;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import java.util.function.Consumer;

/** Compact observer update, with no inventory or ledger payload. Handler installed only on the client. */
public record StationVisualS2C(BlockPos pos, StationVisual visual) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<StationVisualS2C> TYPE = new CustomPacketPayload.Type<>(ImmersiveBrewing.id("station_visual_s2_c"));
    public static final StreamCodec<FriendlyByteBuf, StationVisualS2C> STREAM_CODEC = StreamCodec.ofMember(StationVisualS2C::encode, StationVisualS2C::decode);
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static volatile Consumer<StationVisualS2C> clientHandler = packet -> {};
    public void encode(FriendlyByteBuf b) { b.writeBlockPos(pos); visual.write(b); }
    public static StationVisualS2C decode(FriendlyByteBuf b) { return new StationVisualS2C(b.readBlockPos(), StationVisual.read(b)); }
    public void handle(IPayloadContext context) { clientHandler.accept(this); }
}
