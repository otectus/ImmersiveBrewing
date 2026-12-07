package com.otectus.immersivebrewing.network.packet;
import com.otectus.immersivebrewing.ImmersiveBrewing;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import com.otectus.immersivebrewing.blockentity.AlembicBlockEntity;
import com.otectus.immersivebrewing.blockentity.StationBlockEntity;
import com.otectus.immersivebrewing.menu.AlembicMenu;
import com.otectus.immersivebrewing.network.ModNetwork;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;


/** Server-checked request to retain the largest exact-compatible complete purification group. */
public record AlembicGroupC2S(BlockPos pos) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<AlembicGroupC2S> TYPE = new CustomPacketPayload.Type<>(ImmersiveBrewing.id("alembic_group_c2_s"));
    public static final StreamCodec<FriendlyByteBuf, AlembicGroupC2S> STREAM_CODEC = StreamCodec.ofMember(AlembicGroupC2S::encode, AlembicGroupC2S::decode);
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public void encode(FriendlyByteBuf buf) { buf.writeBlockPos(pos); }
    public static AlembicGroupC2S decode(FriendlyByteBuf buf) { return new AlembicGroupC2S(buf.readBlockPos()); }
    public void handle(IPayloadContext ctx) {
        ServerPlayer player = ctx.player() instanceof ServerPlayer sp ? sp : null;
        if (player == null || !(player.containerMenu instanceof AlembicMenu menu) || !menu.pos().equals(pos) || !menu.stillValid(player)) return;
        StationBlockEntity station = menu.station();
        if (!(station instanceof AlembicBlockEntity alembic)) return;
        int moved = alembic.selectCompatibleGroup(player);
        ModNetwork.notice(player, Component.translatable(moved < 0 ? "notice.immersive_brewing.alembic.group.no_room"
                : moved == 0 ? "notice.immersive_brewing.alembic.group.none" : "notice.immersive_brewing.alembic.group.done", Math.max(0, moved)), moved <= 0);
    }
}
