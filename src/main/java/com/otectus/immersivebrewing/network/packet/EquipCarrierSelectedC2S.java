package com.otectus.immersivebrewing.network.packet;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.item.BatchCarrierItem;
import com.otectus.immersivebrewing.network.ModNetwork;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.Locale;

/** Remappable equip intent (hand intent only; never accepts client inventory contents). */
public record EquipCarrierSelectedC2S(InteractionHand hand) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<EquipCarrierSelectedC2S> TYPE =
            new CustomPacketPayload.Type<>(ImmersiveBrewing.id("equip_carrier_selected_c2_s"));
    public static final StreamCodec<FriendlyByteBuf, EquipCarrierSelectedC2S> STREAM_CODEC =
            StreamCodec.ofMember(EquipCarrierSelectedC2S::encode, EquipCarrierSelectedC2S::decode);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeEnum(hand);
    }

    public static EquipCarrierSelectedC2S decode(FriendlyByteBuf buf) {
        return new EquipCarrierSelectedC2S(buf.readEnum(InteractionHand.class));
    }

    public void handle(IPayloadContext ctx) {
        if (!(ctx.player() instanceof ServerPlayer player)) return;
        BatchCarrierItem.EquipResult result = BatchCarrierItem.equipSelected(player, hand);
        if (result != BatchCarrierItem.EquipResult.EQUIPPED) {
            String key = switch (result) {
                case SOURCE_CHANGED -> "staging.immersive_brewing.changed";
                case BUSY -> "notice.immersive_brewing.busy";
                default -> "notice.immersive_brewing.carrier.equip." + result.name().toLowerCase(Locale.ROOT);
            };
            ModNetwork.notice(player, Component.translatable(key), true);
        }
    }
}
