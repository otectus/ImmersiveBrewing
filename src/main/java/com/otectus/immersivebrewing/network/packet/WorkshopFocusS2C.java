package com.otectus.immersivebrewing.network.packet;
import com.otectus.immersivebrewing.ImmersiveBrewing;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;

import java.util.function.Consumer;

/**
 * The server accepted (or ended) a player's working view at a station: the client opens or closes its focus surface.
 * Sent only after the ordinary block use passed every interaction and protection check on the server. {@code epoch}
 * numbers the view: the client stamps it on every intent, so nothing sent from an earlier view is applied to this one.
 */
public record WorkshopFocusS2C(BlockPos pos, int kind, boolean open, String reason, int epoch) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<WorkshopFocusS2C> TYPE = new CustomPacketPayload.Type<>(ImmersiveBrewing.id("workshop_focus_s2_c"));
    public static final StreamCodec<FriendlyByteBuf, WorkshopFocusS2C> STREAM_CODEC = StreamCodec.ofMember(WorkshopFocusS2C::encode, WorkshopFocusS2C::decode);
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

    /** Installed by client setup; common code never loads client classes. */
    public static volatile Consumer<WorkshopFocusS2C> clientHandler = message -> {};

    public void encode(FriendlyByteBuf buf) {
        buf.writeBlockPos(pos);
        buf.writeByte(kind);
        buf.writeBoolean(open);
        buf.writeUtf(reason, 256);
        buf.writeVarInt(epoch);
    }

    public static WorkshopFocusS2C decode(FriendlyByteBuf buf) {
        return new WorkshopFocusS2C(buf.readBlockPos(), buf.readUnsignedByte(), buf.readBoolean(), buf.readUtf(256), buf.readVarInt());
    }

    public void handle(IPayloadContext ctx) {
        clientHandler.accept(this);
    }
}
