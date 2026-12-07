package com.otectus.immersivebrewing.network.packet;
import com.otectus.immersivebrewing.ImmersiveBrewing;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.minecraft.server.level.ServerPlayer;

import com.otectus.immersivebrewing.session.SessionManager;
import net.minecraft.network.FriendlyByteBuf;
import java.util.UUID;

/** Announces the existing local resume count-in; the simulation remains paused until the ordinary resume request. */
public record ResumePresentationC2S(UUID sessionId) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<ResumePresentationC2S> TYPE = new CustomPacketPayload.Type<>(ImmersiveBrewing.id("resume_presentation_c2_s"));
    public static final StreamCodec<FriendlyByteBuf, ResumePresentationC2S> STREAM_CODEC = StreamCodec.ofMember(ResumePresentationC2S::encode, ResumePresentationC2S::decode);
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public void encode(FriendlyByteBuf b) { b.writeUUID(sessionId); }
    public static ResumePresentationC2S decode(FriendlyByteBuf b) { return new ResumePresentationC2S(b.readUUID()); }
    public void handle(IPayloadContext context) {
        ServerPlayer player = context.player() instanceof ServerPlayer sp ? sp : null;
        if (player != null) SessionManager.resumePresentation(player, sessionId);
    }
}
