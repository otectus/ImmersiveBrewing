package com.otectus.immersivebrewing.network.packet;
import com.otectus.immersivebrewing.ImmersiveBrewing;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import com.otectus.immersivebrewing.session.SessionManager;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;

import java.util.UUID;

/**
 * The controller opened ({@code paused}) or closed the help overlay: the session's clock stands still while it is open.
 * A resume says when play continues on the client: it simulates {@code step} after {@code countIn} more ticks.
 */
public record PauseSessionC2S(UUID sessionId, boolean paused, int step, int countIn) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<PauseSessionC2S> TYPE = new CustomPacketPayload.Type<>(ImmersiveBrewing.id("pause_session_c2_s"));
    public static final StreamCodec<FriendlyByteBuf, PauseSessionC2S> STREAM_CODEC = StreamCodec.ofMember(PauseSessionC2S::encode, PauseSessionC2S::decode);
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public void encode(FriendlyByteBuf buf) {
        buf.writeUUID(sessionId);
        buf.writeBoolean(paused);
        buf.writeVarInt(step);
        buf.writeVarInt(countIn);
    }

    public static PauseSessionC2S decode(FriendlyByteBuf buf) {
        return new PauseSessionC2S(buf.readUUID(), buf.readBoolean(), buf.readVarInt(), buf.readVarInt());
    }

    public void handle(IPayloadContext ctx) {
        ServerPlayer player = ctx.player() instanceof ServerPlayer sp ? sp : null;
        if (player != null) SessionManager.pause(player, sessionId, paused, step, countIn);
    }
}
