package com.otectus.immersivebrewing.network.packet;
import com.otectus.immersivebrewing.ImmersiveBrewing;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import com.otectus.immersivebrewing.client.ClientPacketHandler;
import net.minecraft.network.FriendlyByteBuf;


/**
 * One chunk of the active brewing dataset (spec 16.6, 21.3: definitions sync in bounded chunks). The client reassembles
 * chunks of one generation and activates the copy when the last arrives.
 */
public record DefinitionsSyncS2C(int generation, int index, int count, byte[] data) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<DefinitionsSyncS2C> TYPE = new CustomPacketPayload.Type<>(ImmersiveBrewing.id("definitions_sync_s2_c"));
    public static final StreamCodec<FriendlyByteBuf, DefinitionsSyncS2C> STREAM_CODEC = StreamCodec.ofMember(DefinitionsSyncS2C::encode, DefinitionsSyncS2C::decode);
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static final int CHUNK = 256 * 1024;
    public static final int MAX_CHUNKS = 16;

    public void encode(FriendlyByteBuf buf) {
        buf.writeVarInt(generation);
        buf.writeVarInt(index);
        buf.writeVarInt(count);
        buf.writeByteArray(data);
    }

    public static DefinitionsSyncS2C decode(FriendlyByteBuf buf) {
        return new DefinitionsSyncS2C(buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readByteArray(CHUNK));
    }

    public void handle(IPayloadContext ctx) {
        ClientPacketHandler.definitions(this);
    }
}
