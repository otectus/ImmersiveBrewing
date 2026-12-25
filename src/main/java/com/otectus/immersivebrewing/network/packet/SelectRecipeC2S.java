package com.otectus.immersivebrewing.network.packet;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.blockentity.BrewersKettleBlockEntity;
import com.otectus.immersivebrewing.config.EffectivePolicy;
import com.otectus.immersivebrewing.menu.StationMenu;
import com.otectus.immersivebrewing.recipe.CatalogSearch;
import com.otectus.immersivebrewing.recipe.InfusionRecipe;
import com.otectus.immersivebrewing.recipe.PlanKey;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.List;

public record SelectRecipeC2S(BlockPos pos, long syncEpoch, int menuId, int focusEpoch, int request, ResourceLocation recipe, int count)
        implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<SelectRecipeC2S> TYPE =
            new CustomPacketPayload.Type<>(ImmersiveBrewing.id("select_recipe_c2s"));
    public static final StreamCodec<FriendlyByteBuf, SelectRecipeC2S> STREAM_CODEC =
            StreamCodec.ofMember(SelectRecipeC2S::encode, SelectRecipeC2S::decode);

    public SelectRecipeC2S {
        if (syncEpoch < 0 || menuId < StationMenu.FOCUS_MENU_ID || focusEpoch < 0 || request < 0 || count < 1 || count > 6) {
            throw new IllegalArgumentException("select recipe bounds");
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
        b.writeResourceLocation(recipe);
        b.writeByte(count);
    }

    public static SelectRecipeC2S decode(FriendlyByteBuf b) {
        return new SelectRecipeC2S(b.readBlockPos(), b.readVarLong(), b.readVarInt(), b.readVarInt(), b.readVarInt(),
                b.readResourceLocation(), b.readUnsignedByte());
    }

    public void handle(IPayloadContext ctx) {
        if (!(ctx.player() instanceof ServerPlayer player) || count < 1 || count > 6) return;
        if (syncEpoch > 0 && syncEpoch != EffectivePolicy.serverEpoch()) return;
        if (!(StationMenu.openStation(player, pos, menuId, focusEpoch) instanceof BrewersKettleBlockEntity kettle)) return;
        var found = player.server.getRecipeManager().byKey(recipe);
        if (found.isEmpty() || !(found.get().value() instanceof InfusionRecipe infusion)) return;
        var input = infusion.generic() ? kettle.queryRack(count).input() : infusion.input().stack(null);
        var key = new PlanKey(List.of(new PlanKey.Part(recipe, 0, infusion.steps().size(), recipe)));
        CatalogSearch.select(player, kettle, key, input, count, menuId, focusEpoch, request);
    }
}
