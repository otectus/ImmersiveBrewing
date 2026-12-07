package com.otectus.immersivebrewing.network.packet;
import com.otectus.immersivebrewing.ImmersiveBrewing;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import com.otectus.immersivebrewing.item.BatchCarrierItem;
import com.otectus.immersivebrewing.network.ModNetwork;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;


/** Remappable equip intent. The server resolves the held carrier, selected slot and destination inventory atomically. */
public record EquipCarrierSelectedC2S(InteractionHand hand) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<EquipCarrierSelectedC2S> TYPE = new CustomPacketPayload.Type<>(ImmersiveBrewing.id("equip_carrier_selected_c2_s"));
    public static final StreamCodec<FriendlyByteBuf, EquipCarrierSelectedC2S> STREAM_CODEC = StreamCodec.ofMember(EquipCarrierSelectedC2S::encode, EquipCarrierSelectedC2S::decode);
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public void encode(FriendlyByteBuf buf) { buf.writeEnum(hand); }

    public static EquipCarrierSelectedC2S decode(FriendlyByteBuf buf) {
        return new EquipCarrierSelectedC2S(buf.readEnum(InteractionHand.class));
    }

    public void handle(IPayloadContext ctx) {
        ServerPlayer player = ctx.player() instanceof ServerPlayer sp ? sp : null;
        if (player == null) return;
        BatchCarrierItem.EquipResult result = BatchCarrierItem.equipSelected(player, hand);
        if (result != BatchCarrierItem.EquipResult.EQUIPPED) {
            ModNetwork.notice(player, Component.translatable("notice.immersive_brewing.carrier.equip." + result.name().toLowerCase(java.util.Locale.ROOT)), true);
        }
    }
}
