package com.otectus.immersivebrewing.network.packet;
import com.otectus.immersivebrewing.ImmersiveBrewing;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import com.otectus.immersivebrewing.client.ClientPacketHandler;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;


/** The player's own bounded notebook data: favourites, preferred batch size, last result, tutorial progress. */
public record GuideSyncS2C(CompoundTag guide) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<GuideSyncS2C> TYPE = new CustomPacketPayload.Type<>(ImmersiveBrewing.id("guide_sync_s2_c"));
    public static final StreamCodec<FriendlyByteBuf, GuideSyncS2C> STREAM_CODEC = StreamCodec.ofMember(GuideSyncS2C::encode, GuideSyncS2C::decode);
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public void encode(FriendlyByteBuf buf) {
        buf.writeNbt(guide);
    }

    public static GuideSyncS2C decode(FriendlyByteBuf buf) {
        return new GuideSyncS2C(SessionStartS2C.orEmpty(buf.readNbt()));
    }

    public void handle(IPayloadContext ctx) {
        ClientPacketHandler.guide(this);
    }
}
