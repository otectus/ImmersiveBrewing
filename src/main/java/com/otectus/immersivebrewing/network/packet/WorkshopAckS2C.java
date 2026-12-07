package com.otectus.immersivebrewing.network.packet;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.Nullable;

import java.util.function.Consumer;

/**
 * The outcome of one acknowledged intent (handoff 7.3, 12.2), named by the envelope's sequence: a predicted transfer on
 * the sender's client flows on acceptance and returns to its source on anything else. Only the sender receives it;
 * observers reconstruct the same state from snapshots and effect events. A late or repeated acknowledgement for a
 * transfer that already settled changes nothing on the client.
 */
public record WorkshopAckS2C(BlockPos pos, int sequence, int outcome, @Nullable Component reason) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<WorkshopAckS2C> TYPE =
            new CustomPacketPayload.Type<>(ImmersiveBrewing.id("workshop_ack_s2c"));
    public static final StreamCodec<RegistryFriendlyByteBuf, WorkshopAckS2C> STREAM_CODEC =
            StreamCodec.ofMember(WorkshopAckS2C::encode, WorkshopAckS2C::decode);
    public static final int ACCEPTED = 0, REFUSED = 1, IGNORED = 2;
    public static volatile Consumer<WorkshopAckS2C> clientHandler = message -> {};

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public boolean accepted() {
        return outcome == ACCEPTED;
    }

    public void encode(RegistryFriendlyByteBuf buf) {
        buf.writeBlockPos(pos);
        buf.writeVarInt(sequence);
        buf.writeByte(outcome);
        buf.writeBoolean(reason != null);
        if (reason != null) ComponentSerialization.TRUSTED_STREAM_CODEC.encode(buf, reason);
    }

    public static WorkshopAckS2C decode(RegistryFriendlyByteBuf buf) {
        BlockPos pos = buf.readBlockPos();
        int sequence = buf.readVarInt();
        int outcome = buf.readUnsignedByte();
        Component reason = buf.readBoolean() ? ComponentSerialization.TRUSTED_STREAM_CODEC.decode(buf) : null;
        return new WorkshopAckS2C(pos, sequence, Math.min(IGNORED, outcome), reason);
    }

    public void handle(IPayloadContext ctx) {
        clientHandler.accept(this);
    }
}
