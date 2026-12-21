package com.otectus.immersivebrewing.network.packet;

import com.otectus.immersivebrewing.network.ModNetwork;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Rate-limited client request for a fresh paired definitions + policy + catalog sync after an incomplete assembly
 * timeout (1.5.0 Protocol 10, discriminator 33, §3.6, §4.6).
 */
public record RequestDefinitionsC2S(long lastAcceptedEpoch) {
    public RequestDefinitionsC2S {
        if (lastAcceptedEpoch < 0L) {
            throw new IllegalArgumentException("lastAcceptedEpoch must be non-negative: " + lastAcceptedEpoch);
        }
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeVarLong(lastAcceptedEpoch);
    }

    public static RequestDefinitionsC2S decode(FriendlyByteBuf buf) {
        long epoch = buf.readVarLong();
        if (epoch < 0L) throw new IllegalArgumentException("lastAcceptedEpoch negative: " + epoch);
        return new RequestDefinitionsC2S(epoch);
    }

    public void handle(Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer player = ctx.get().getSender();
        if (player != null) {
            ModNetwork.handleDefinitionsRequest(player, lastAcceptedEpoch);
        }
    }
}
