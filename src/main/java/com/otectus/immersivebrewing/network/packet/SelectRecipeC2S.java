package com.otectus.immersivebrewing.network.packet;

import com.otectus.immersivebrewing.blockentity.BrewersKettleBlockEntity;
import com.otectus.immersivebrewing.config.EffectivePolicy;
import com.otectus.immersivebrewing.menu.StationMenu;
import com.otectus.immersivebrewing.recipe.CatalogSearch;
import com.otectus.immersivebrewing.recipe.InfusionRecipe;
import com.otectus.immersivebrewing.recipe.PlanKey;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.NetworkEvent;

import java.util.List;
import java.util.function.Supplier;

public record SelectRecipeC2S(BlockPos pos, long syncEpoch, int menuId, int focusEpoch, int request, ResourceLocation recipe, int count) {
    public SelectRecipeC2S {
        if (syncEpoch < 0 || menuId < StationMenu.FOCUS_MENU_ID || focusEpoch < 0 || request < 0 || count < 1 || count > 6) {
            throw new IllegalArgumentException("select recipe bounds");
        }
    }

    public void encode(FriendlyByteBuf b) {
        b.writeBlockPos(pos);
        b.writeVarLong(syncEpoch);
        b.writeVarInt(menuId);
        b.writeVarInt(focusEpoch);
        b.writeVarInt(request);
        b.writeResourceLocation(recipe);
        b.writeByte(count);
    }

    public static SelectRecipeC2S decode(FriendlyByteBuf b) {
        return new SelectRecipeC2S(b.readBlockPos(), b.readVarLong(), b.readVarInt(), b.readVarInt(), b.readVarInt(),
                b.readResourceLocation(), b.readUnsignedByte());
    }

    public void handle(Supplier<NetworkEvent.Context> ctx) {
        var player = ctx.get().getSender();
        if (player == null || count < 1 || count > 6) return;
        if (syncEpoch > 0 && syncEpoch != EffectivePolicy.serverEpoch()) return;
        if (!(StationMenu.openStation(player, pos, menuId, focusEpoch) instanceof BrewersKettleBlockEntity kettle)) return;
        var found = player.server.getRecipeManager().byKey(recipe);
        if (found.isEmpty() || !(found.get() instanceof InfusionRecipe infusion)) return;
        var input = infusion.generic() ? kettle.queryRack(count).input() : infusion.input().stack(null);
        var key = new PlanKey(List.of(new PlanKey.Part(recipe, 0, infusion.steps().size(), recipe)));
        CatalogSearch.select(player, kettle, key, input, count, menuId, focusEpoch, request);
    }
}
