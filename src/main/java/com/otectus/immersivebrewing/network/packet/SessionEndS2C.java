package com.otectus.immersivebrewing.network.packet;
import com.otectus.immersivebrewing.ImmersiveBrewing;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import com.otectus.immersivebrewing.client.ClientPacketHandler;
import net.minecraft.network.FriendlyByteBuf;

import java.util.UUID;

/** A session ended without a result: sealed (resumable), released during the count-in, or held for recovery. */
public record SessionEndS2C(UUID sessionId, String reason, boolean sealed) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<SessionEndS2C> TYPE = new CustomPacketPayload.Type<>(ImmersiveBrewing.id("session_end_s2_c"));
    public static final StreamCodec<FriendlyByteBuf, SessionEndS2C> STREAM_CODEC = StreamCodec.ofMember(SessionEndS2C::encode, SessionEndS2C::decode);
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public void encode(FriendlyByteBuf buf) {
        buf.writeUUID(sessionId);
        buf.writeUtf(reason, 128);
        buf.writeBoolean(sealed);
    }

    public static SessionEndS2C decode(FriendlyByteBuf buf) {
        return new SessionEndS2C(buf.readUUID(), buf.readUtf(128), buf.readBoolean());
    }

    public void handle(IPayloadContext ctx) {
        ClientPacketHandler.sessionEnd(this);
    }
}
