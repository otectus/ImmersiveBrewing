package com.otectus.immersivebrewing.network.packet;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.blockentity.BrewersKettleBlockEntity;
import com.otectus.immersivebrewing.blockentity.StationBlockEntity;
import com.otectus.immersivebrewing.config.EffectivePolicy;
import com.otectus.immersivebrewing.menu.StationMenu;
import com.otectus.immersivebrewing.network.ModNetwork;
import com.otectus.immersivebrewing.recipe.PlanIndex;
import com.otectus.immersivebrewing.recipe.PlanKey;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Start a brew with a server-known plan key, open context, epoch/generation correlation and bounded assist request
 * (Protocol 10 §3.6). The server re-resolves the key against the Kettle's actual bottles and tray and caps assist.
 */
public record StartBrewC2S(
        BlockPos pos,
        long syncEpoch,
        int menuId,
        int focusEpoch,
        int request,
        int catalogGeneration,
        PlanKey key,
        float assistTime,
        float assistBand) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<StartBrewC2S> TYPE =
            new CustomPacketPayload.Type<>(ImmersiveBrewing.id("start_brew_c2_s"));
    public static final StreamCodec<FriendlyByteBuf, StartBrewC2S> STREAM_CODEC =
            StreamCodec.ofMember(StartBrewC2S::encode, StartBrewC2S::decode);

    public StartBrewC2S {
        if (syncEpoch < 0 || menuId < StationMenu.FOCUS_MENU_ID || focusEpoch < 0 || request < 0 || catalogGeneration < 0) {
            throw new IllegalArgumentException("start brew context bounds");
        }
        if (!Float.isFinite(assistTime) || !Float.isFinite(assistBand)) {
            throw new IllegalArgumentException("non-finite assist request");
        }
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeBlockPos(pos);
        buf.writeVarLong(syncEpoch);
        buf.writeVarInt(menuId);
        buf.writeVarInt(focusEpoch);
        buf.writeVarInt(request);
        buf.writeVarInt(catalogGeneration);
        key.write(buf);
        buf.writeFloat(assistTime);
        buf.writeFloat(assistBand);
    }

    public static StartBrewC2S decode(FriendlyByteBuf buf) {
        return new StartBrewC2S(
                buf.readBlockPos(),
                buf.readVarLong(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                PlanKey.read(buf),
                buf.readFloat(),
                buf.readFloat());
    }

    public void handle(IPayloadContext ctx) {
        if (!(ctx.player() instanceof ServerPlayer player)) return;
        StationBlockEntity station = StationMenu.openStation(player, pos, menuId, focusEpoch);
        if (!(station instanceof BrewersKettleBlockEntity kettle)) return;
        if (syncEpoch > 0 && syncEpoch != EffectivePolicy.serverEpoch()) {
            ModNetwork.notice(player, Component.translatable("staging.immersive_brewing.changed"), true);
            return;
        }
        if (catalogGeneration > 0 && catalogGeneration != PlanIndex.get(player.server.getRecipeManager()).generation()) {
            ModNetwork.notice(player, Component.translatable("staging.immersive_brewing.changed"), true);
            kettle.sendPlans(player, menuId, focusEpoch, request);
            return;
        }
        kettle.startBrew(player, key, assistTime, assistBand);
    }
}
