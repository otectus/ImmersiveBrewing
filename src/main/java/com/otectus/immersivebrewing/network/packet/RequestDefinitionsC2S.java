package com.otectus.immersivebrewing.network.packet;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.network.ModNetwork;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Rate-limited client request for a fresh paired definitions + policy + catalog sync after an incomplete assembly
 * timeout (1.5.0 Protocol 10, §3.6, §4.6).
 */
public record RequestDefinitionsC2S(long lastAcceptedEpoch) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<RequestDefinitionsC2S> TYPE =
            new CustomPacketPayload.Type<>(ImmersiveBrewing.id("request_definitions_c2s"));
    public static final StreamCodec<FriendlyByteBuf, RequestDefinitionsC2S> STREAM_CODEC =
            StreamCodec.ofMember(RequestDefinitionsC2S::encode, RequestDefinitionsC2S::decode);

    public RequestDefinitionsC2S {
        if (lastAcceptedEpoch < 0L) {
            throw new IllegalArgumentException("lastAcceptedEpoch must be non-negative: " + lastAcceptedEpoch);
        }
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeVarLong(lastAcceptedEpoch);
    }

    public static RequestDefinitionsC2S decode(FriendlyByteBuf buf) {
        long epoch = buf.readVarLong();
        if (epoch < 0L) throw new IllegalArgumentException("lastAcceptedEpoch negative: " + epoch);
        return new RequestDefinitionsC2S(epoch);
    }

    public void handle(IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer player) {
                ModNetwork.handleDefinitionsRequest(player, lastAcceptedEpoch);
            }
        });
    }
}
