package com.otectus.immersivebrewing.network.packet;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.blockentity.BrewersKettleBlockEntity;
import com.otectus.immersivebrewing.config.EffectivePolicy;
import com.otectus.immersivebrewing.menu.StationMenu;
import com.otectus.immersivebrewing.recipe.CatalogSearch;
import com.otectus.immersivebrewing.recipe.PlanIndex;
import com.otectus.immersivebrewing.recipe.PlanKey;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public record SelectPlanC2S(BlockPos pos, long syncEpoch, int menuId, int focusEpoch, int request, PlanKey key, int count)
        implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<SelectPlanC2S> TYPE =
            new CustomPacketPayload.Type<>(ImmersiveBrewing.id("select_plan_c2_s"));
    public static final StreamCodec<FriendlyByteBuf, SelectPlanC2S> STREAM_CODEC =
            StreamCodec.ofMember(SelectPlanC2S::encode, SelectPlanC2S::decode);

    public SelectPlanC2S {
        if (syncEpoch < 0 || menuId < StationMenu.FOCUS_MENU_ID || focusEpoch < 0 || request < 0 || count < 1 || count > 6) {
            throw new IllegalArgumentException("select plan bounds");
        }
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public void encode(FriendlyByteBuf b) {
        b.writeBlockPos(pos);
        b.writeVarLong(syncEpoch);
        b.writeVarInt(menuId);
        b.writeVarInt(focusEpoch);
        b.writeVarInt(request);
        key.write(b);
        b.writeByte(count);
    }

    public static SelectPlanC2S decode(FriendlyByteBuf b) {
        return new SelectPlanC2S(b.readBlockPos(), b.readVarLong(), b.readVarInt(), b.readVarInt(), b.readVarInt(),
                PlanKey.read(b), b.readUnsignedByte());
    }

    public void handle(IPayloadContext ctx) {
        if (!(ctx.player() instanceof ServerPlayer player) || count < 1 || count > 6) return;
        if (syncEpoch > 0 && syncEpoch != EffectivePolicy.serverEpoch()) return;
        if (!(StationMenu.openStation(player, pos, menuId, focusEpoch) instanceof BrewersKettleBlockEntity kettle)) return;
        var index = PlanIndex.get(player.server.getRecipeManager());
        CatalogSearch.select(player, kettle, key, index.inputForKey(key, kettle.queryRack(count).input()), count, menuId, focusEpoch, request);
    }
}
