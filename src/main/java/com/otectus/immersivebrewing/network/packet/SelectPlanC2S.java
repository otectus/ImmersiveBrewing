package com.otectus.immersivebrewing.network.packet;

import com.otectus.immersivebrewing.blockentity.BrewersKettleBlockEntity;
import com.otectus.immersivebrewing.config.EffectivePolicy;
import com.otectus.immersivebrewing.menu.StationMenu;
import com.otectus.immersivebrewing.recipe.CatalogSearch;
import com.otectus.immersivebrewing.recipe.PlanIndex;
import com.otectus.immersivebrewing.recipe.PlanKey;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public record SelectPlanC2S(BlockPos pos, long syncEpoch, int menuId, int focusEpoch, int request, PlanKey key, int count) {
    public SelectPlanC2S {
        if (syncEpoch < 0 || menuId < StationMenu.FOCUS_MENU_ID || focusEpoch < 0 || request < 0 || count < 1 || count > 6) {
            throw new IllegalArgumentException("select plan bounds");
        }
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

    public void handle(Supplier<NetworkEvent.Context> ctx) {
        var player = ctx.get().getSender();
        if (player == null || count < 1 || count > 6) return;
        if (syncEpoch > 0 && syncEpoch != EffectivePolicy.serverEpoch()) return;
        if (!(StationMenu.openStation(player, pos, menuId, focusEpoch) instanceof BrewersKettleBlockEntity kettle)) return;
        var index = PlanIndex.get(player.server.getRecipeManager());
        CatalogSearch.select(player, kettle, key, index.inputForKey(key, kettle.queryRack(count).input()), count, menuId, focusEpoch, request);
    }
}
