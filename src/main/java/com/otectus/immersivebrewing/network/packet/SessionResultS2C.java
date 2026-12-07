package com.otectus.immersivebrewing.network.packet;
import com.otectus.immersivebrewing.ImmersiveBrewing;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import com.otectus.immersivebrewing.client.ClientPacketHandler;
import com.otectus.immersivebrewing.session.SessionKind;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;

import java.util.UUID;

/** The committed result: scores, the terms behind them, the output and the improvement tip (presentation only). */
public record SessionResultS2C(UUID sessionId, SessionKind kind, CompoundTag result) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<SessionResultS2C> TYPE = new CustomPacketPayload.Type<>(ImmersiveBrewing.id("session_result_s2_c"));
    public static final StreamCodec<FriendlyByteBuf, SessionResultS2C> STREAM_CODEC = StreamCodec.ofMember(SessionResultS2C::encode, SessionResultS2C::decode);
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public void encode(FriendlyByteBuf buf) {
        buf.writeUUID(sessionId);
        buf.writeEnum(kind);
        buf.writeNbt(result);
    }

    public static SessionResultS2C decode(FriendlyByteBuf buf) {
        return new SessionResultS2C(buf.readUUID(), buf.readEnum(SessionKind.class), SessionStartS2C.orEmpty(buf.readNbt()));
    }

    public void handle(IPayloadContext ctx) {
        ClientPacketHandler.result(this);
    }
}
