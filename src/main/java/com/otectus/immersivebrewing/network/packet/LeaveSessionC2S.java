package com.otectus.immersivebrewing.network.packet;
import com.otectus.immersivebrewing.ImmersiveBrewing;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import com.otectus.immersivebrewing.session.SessionManager;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;

import java.util.UUID;

/** The controller closed or sealed the game screen (Escape or the Seal button): seal, or release during the count-in. */
public record LeaveSessionC2S(UUID sessionId) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<LeaveSessionC2S> TYPE = new CustomPacketPayload.Type<>(ImmersiveBrewing.id("leave_session_c2_s"));
    public static final StreamCodec<FriendlyByteBuf, LeaveSessionC2S> STREAM_CODEC = StreamCodec.ofMember(LeaveSessionC2S::encode, LeaveSessionC2S::decode);
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public void encode(FriendlyByteBuf buf) {
        buf.writeUUID(sessionId);
    }

    public static LeaveSessionC2S decode(FriendlyByteBuf buf) {
        return new LeaveSessionC2S(buf.readUUID());
    }

    public void handle(IPayloadContext ctx) {
        ServerPlayer player = ctx.player() instanceof ServerPlayer sp ? sp : null;
        if (player != null) SessionManager.leave(player, sessionId, "session.immersive_brewing.end.closed");
    }
}
