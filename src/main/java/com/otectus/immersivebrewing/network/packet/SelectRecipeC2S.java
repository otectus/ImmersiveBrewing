package com.otectus.immersivebrewing.network.packet;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.blockentity.BrewersKettleBlockEntity;
import com.otectus.immersivebrewing.menu.StationMenu;
import com.otectus.immersivebrewing.recipe.*;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import java.util.*;

public record SelectRecipeC2S(BlockPos pos, ResourceLocation recipe, int count) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<SelectRecipeC2S> TYPE =
            new CustomPacketPayload.Type<>(ImmersiveBrewing.id("select_recipe_c2s"));
    public static final StreamCodec<FriendlyByteBuf, SelectRecipeC2S> STREAM_CODEC =
            StreamCodec.ofMember(SelectRecipeC2S::encode, SelectRecipeC2S::decode);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public void encode(FriendlyByteBuf b) { b.writeBlockPos(pos); b.writeResourceLocation(recipe); b.writeByte(count); }
    public static SelectRecipeC2S decode(FriendlyByteBuf b) { return new SelectRecipeC2S(b.readBlockPos(), b.readResourceLocation(), b.readUnsignedByte()); }

    public void handle(IPayloadContext ctx) {
        if (!(ctx.player() instanceof ServerPlayer player) || count < 1 || count > 6) return;
        if (!(StationMenu.openStation(player, pos) instanceof BrewersKettleBlockEntity kettle)) return;
        var found = player.server.getRecipeManager().byKey(recipe);
        if (found.isEmpty() || !(found.get().value() instanceof InfusionRecipe infusion)) return;
        var input = infusion.generic() ? kettle.queryRack(count).input() : infusion.input().stack(null);
        var key = new PlanKey(List.of(new PlanKey.Part(recipe, 0, infusion.steps().size(), recipe)));
        CatalogSearch.select(player, kettle, key, input, count);
    }
}
