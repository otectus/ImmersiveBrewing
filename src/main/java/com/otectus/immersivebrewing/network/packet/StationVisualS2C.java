package com.otectus.immersivebrewing.network.packet;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.blockentity.StationVisual;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.function.Consumer;

/** Compact observer update prefixed with dimension ID and station stateRevision (Protocol 10 §3.6), with no inventory or ledger payload. */
public record StationVisualS2C(ResourceLocation dimension, BlockPos pos, StationVisual visual, long stateRevision)
        implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<StationVisualS2C> TYPE =
            new CustomPacketPayload.Type<>(ImmersiveBrewing.id("station_visual_s2_c"));
    public static final StreamCodec<FriendlyByteBuf, StationVisualS2C> STREAM_CODEC =
            StreamCodec.ofMember(StationVisualS2C::encode, StationVisualS2C::decode);
    public static final int MAX_DIMENSION_LENGTH = 256;
    public static volatile Consumer<StationVisualS2C> clientHandler = packet -> {};

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public void encode(FriendlyByteBuf b) {
        b.writeUtf(dimension.toString(), MAX_DIMENSION_LENGTH);
        b.writeBlockPos(pos);
        visual.write(b);
        b.writeVarLong(stateRevision);
    }

    public static StationVisualS2C decode(FriendlyByteBuf b) {
        ResourceLocation dim = ResourceLocation.tryParse(b.readUtf(MAX_DIMENSION_LENGTH));
        if (dim == null) throw new IllegalArgumentException("invalid station visual dimension");
        return new StationVisualS2C(dim, b.readBlockPos(), StationVisual.read(b), b.readVarLong());
    }

    public void handle(IPayloadContext context) {
        clientHandler.accept(this);
    }
}
