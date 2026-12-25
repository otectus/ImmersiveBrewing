package com.otectus.immersivebrewing.network.packet;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.blockentity.StationBlockEntity;
import com.otectus.immersivebrewing.blockentity.StationVisual;
import com.otectus.immersivebrewing.menu.StationMenu;
import com.otectus.immersivebrewing.network.ModNetwork;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.UUID;

/**
 * A button on a station's menu (Protocol 10 §3.6). Carries open menu/focus ownership context, station incarnation
 * UUID, and viewed state revision so stale or misrouted actions fail closed.
 */
public record StationActionC2S(BlockPos pos, int menuId, int focusEpoch, UUID incarnation, long stateRevision, Action action, int argument)
        implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<StationActionC2S> TYPE =
            new CustomPacketPayload.Type<>(ImmersiveBrewing.id("station_action_c2_s"));
    public static final StreamCodec<FriendlyByteBuf, StationActionC2S> STREAM_CODEC =
            StreamCodec.ofMember(StationActionC2S::encode, StationActionC2S::decode);

    public enum Action {
        REQUEST_PLANS, START_PREPARATION, RESUME, TOGGLE_COMPARATOR, START_PURIFICATION, START_RECLAMATION, CANCEL_PASSIVE
    }

    public static final int MAX_ASSIST_TIME_OFFSET = 50;
    public static final int MAX_ASSIST_BAND_OFFSET = 25;

    public StationActionC2S {
        if (menuId < StationMenu.FOCUS_MENU_ID) throw new IllegalArgumentException("station action menuId < -1");
        if (focusEpoch < 0) throw new IllegalArgumentException("station action focusEpoch < 0");
        if (incarnation == null) incarnation = StationVisual.NONE;
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    /**
     * Packs a small action argument (bits 0-7, e.g. a kit count) with a bounded accessibility request: slowing in
     * bits 8-15 (0..50 hundredths above 1.00) and band widening in bits 16-23 (0..25 hundredths above 1.00).
     */
    public static int withAssist(int base, double time, double band) {
        int t = (int) Math.round(Math.max(0.0, Math.min(MAX_ASSIST_TIME_OFFSET / 100.0, (Double.isFinite(time) ? time : 1.0) - 1.0)) * 100.0);
        int b = (int) Math.round(Math.max(0.0, Math.min(MAX_ASSIST_BAND_OFFSET / 100.0, (Double.isFinite(band) ? band : 1.0) - 1.0)) * 100.0);
        return (base & 0xFF) | (t << 8) | (b << 16);
    }

    public static int base(int argument) {
        return argument & 0xFF;
    }

    public static double assistTime(int argument) {
        int offset = Math.min(MAX_ASSIST_TIME_OFFSET, (argument >> 8) & 0xFF);
        return 1.0 + offset / 100.0;
    }

    public static double assistBand(int argument) {
        int offset = Math.min(MAX_ASSIST_BAND_OFFSET, (argument >> 16) & 0xFF);
        return 1.0 + offset / 100.0;
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeBlockPos(pos);
        buf.writeVarInt(menuId);
        buf.writeVarInt(focusEpoch);
        buf.writeUUID(incarnation);
        buf.writeVarLong(stateRevision);
        buf.writeEnum(action);
        buf.writeVarInt(argument);
    }

    public static StationActionC2S decode(FriendlyByteBuf buf) {
        return new StationActionC2S(
                buf.readBlockPos(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readUUID(),
                buf.readVarLong(),
                buf.readEnum(Action.class),
                buf.readVarInt());
    }

    public void handle(IPayloadContext ctx) {
        if (!(ctx.player() instanceof ServerPlayer player)) return;
        StationBlockEntity station = StationMenu.openStation(player, pos, menuId, focusEpoch);
        if (station == null) return;
        if (!incarnation.equals(StationVisual.NONE) && !station.incarnation().equals(incarnation)) {
            ModNetwork.notice(player, Component.translatable("staging.immersive_brewing.changed"), true);
            return;
        }
        boolean stateSensitive = action != Action.REQUEST_PLANS && action != Action.TOGGLE_COMPARATOR;
        if (stateSensitive && stateRevision >= 0 && station.stateRevision() != stateRevision) {
            station.markWorkshopDirty(true);
            var pkt = station.getUpdatePacket();
            if (pkt != null && player.connection != null) player.connection.send(pkt);
            ModNetwork.notice(player, Component.translatable("staging.immersive_brewing.changed"), true);
            return;
        }
        station.handleAction(player, action, argument);
    }
}
