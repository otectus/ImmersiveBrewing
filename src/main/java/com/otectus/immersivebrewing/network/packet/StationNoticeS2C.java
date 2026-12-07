package com.otectus.immersivebrewing.network.packet;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.client.ClientPacketHandler;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * A station message (status, instruction or refusal). The client keeps it readable above the hotbar instead of the
 * action bar (family audit: never action-bar only); {@code failure} marks problems the player must act on.
 */
public record StationNoticeS2C(Component message, boolean failure) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<StationNoticeS2C> TYPE =
            new CustomPacketPayload.Type<>(ImmersiveBrewing.id("station_notice_s2c"));
    public static final StreamCodec<RegistryFriendlyByteBuf, StationNoticeS2C> STREAM_CODEC =
            StreamCodec.ofMember(StationNoticeS2C::encode, StationNoticeS2C::decode);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public void encode(RegistryFriendlyByteBuf buf) {
        ComponentSerialization.TRUSTED_STREAM_CODEC.encode(buf, message);
        buf.writeBoolean(failure);
    }

    public static StationNoticeS2C decode(RegistryFriendlyByteBuf buf) {
        return new StationNoticeS2C(ComponentSerialization.TRUSTED_STREAM_CODEC.decode(buf), buf.readBoolean());
    }

    public void handle(IPayloadContext ctx) {
        ClientPacketHandler.notice(this);
    }
}
