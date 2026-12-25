package com.otectus.immersivebrewing.network.packet;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.blockentity.AlembicBlockEntity;
import com.otectus.immersivebrewing.blockentity.StationBlockEntity;
import com.otectus.immersivebrewing.blockentity.StationVisual;
import com.otectus.immersivebrewing.menu.AlembicMenu;
import com.otectus.immersivebrewing.network.ModNetwork;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.UUID;

/** Server-checked request to retain the largest exact-compatible complete purification group (Protocol 10 §3.6). */
public record AlembicGroupC2S(BlockPos pos, int menuId, UUID incarnation, long stateRevision) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<AlembicGroupC2S> TYPE =
            new CustomPacketPayload.Type<>(ImmersiveBrewing.id("alembic_group_c2_s"));
    public static final StreamCodec<FriendlyByteBuf, AlembicGroupC2S> STREAM_CODEC =
            StreamCodec.ofMember(AlembicGroupC2S::encode, AlembicGroupC2S::decode);

    public AlembicGroupC2S {
        if (menuId < 0) throw new IllegalArgumentException("alembic group requires open drawer menuId >= 0");
        if (incarnation == null) incarnation = StationVisual.NONE;
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeBlockPos(pos);
        buf.writeVarInt(menuId);
        buf.writeUUID(incarnation);
        buf.writeVarLong(stateRevision);
    }

    public static AlembicGroupC2S decode(FriendlyByteBuf buf) {
        return new AlembicGroupC2S(buf.readBlockPos(), buf.readVarInt(), buf.readUUID(), buf.readVarLong());
    }

    public void handle(IPayloadContext ctx) {
        if (!(ctx.player() instanceof ServerPlayer player)
                || !(player.containerMenu instanceof AlembicMenu menu)
                || menu.containerId != menuId
                || !menu.pos().equals(pos)
                || !menu.stillValid(player)) return;
        StationBlockEntity station = menu.station();
        if (!(station instanceof AlembicBlockEntity alembic)) return;
        if (!incarnation.equals(StationVisual.NONE) && !alembic.incarnation().equals(incarnation)) {
            ModNetwork.notice(player, Component.translatable("staging.immersive_brewing.changed"), true);
            return;
        }
        if (stateRevision >= 0 && alembic.stateRevision() != stateRevision) {
            alembic.markWorkshopDirty(true);
            ModNetwork.notice(player, Component.translatable("staging.immersive_brewing.changed"), true);
            return;
        }
        int moved = alembic.selectCompatibleGroup(player);
        ModNetwork.notice(player, Component.translatable(moved < 0 ? "notice.immersive_brewing.alembic.group.no_room"
                : moved == 0 ? "notice.immersive_brewing.alembic.group.none" : "notice.immersive_brewing.alembic.group.done", Math.max(0, moved)), moved <= 0);
    }
}
