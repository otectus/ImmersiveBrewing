package com.otectus.immersivebrewing.network.packet;
import com.otectus.immersivebrewing.ImmersiveBrewing;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import com.otectus.immersivebrewing.blockentity.BrewersKettleBlockEntity;
import com.otectus.immersivebrewing.blockentity.StationBlockEntity;
import com.otectus.immersivebrewing.menu.StationMenu;
import com.otectus.immersivebrewing.recipe.PlanKey;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;


/**
 * Start a brew with a server-known plan key and the player's accessibility request (spec 21.1). The server re-resolves
 * the key against the Kettle's actual bottles and tray and caps the request.
 */
public record StartBrewC2S(BlockPos pos, PlanKey key, float assistTime, float assistBand) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<StartBrewC2S> TYPE = new CustomPacketPayload.Type<>(ImmersiveBrewing.id("start_brew_c2_s"));
    public static final StreamCodec<FriendlyByteBuf, StartBrewC2S> STREAM_CODEC = StreamCodec.ofMember(StartBrewC2S::encode, StartBrewC2S::decode);
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public void encode(FriendlyByteBuf buf) {
        buf.writeBlockPos(pos);
        key.write(buf);
        buf.writeFloat(assistTime);
        buf.writeFloat(assistBand);
    }

    public static StartBrewC2S decode(FriendlyByteBuf buf) {
        return new StartBrewC2S(buf.readBlockPos(), PlanKey.read(buf), buf.readFloat(), buf.readFloat());
    }

    public void handle(IPayloadContext ctx) {
        ServerPlayer player = ctx.player() instanceof ServerPlayer sp ? sp : null;
        if (player == null) return;
        StationBlockEntity station = StationMenu.openStation(player, pos);
        if (station instanceof BrewersKettleBlockEntity kettle) kettle.startBrew(player, key, assistTime, assistBand);
    }
}
