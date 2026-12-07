package com.otectus.immersivebrewing.network.packet;
import com.otectus.immersivebrewing.ImmersiveBrewing;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.minecraft.server.level.ServerPlayer;
import com.otectus.immersivebrewing.blockentity.BrewersKettleBlockEntity;
import com.otectus.immersivebrewing.menu.StationMenu;
import com.otectus.immersivebrewing.recipe.*;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
public record SelectPlanC2S(BlockPos pos,PlanKey key,int count) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<SelectPlanC2S> TYPE = new CustomPacketPayload.Type<>(ImmersiveBrewing.id("select_plan_c2_s"));
    public static final StreamCodec<FriendlyByteBuf, SelectPlanC2S> STREAM_CODEC = StreamCodec.ofMember(SelectPlanC2S::encode, SelectPlanC2S::decode);
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public void encode(FriendlyByteBuf b){b.writeBlockPos(pos);key.write(b);b.writeByte(count);}
    public static SelectPlanC2S decode(FriendlyByteBuf b){return new SelectPlanC2S(b.readBlockPos(),PlanKey.read(b),b.readUnsignedByte());}
    public void handle(IPayloadContext ctx){
        ServerPlayer player = ctx.player() instanceof ServerPlayer sp ? sp : null;if(player==null||count<1||count>6)return;
        if(!(StationMenu.openStation(player,pos) instanceof BrewersKettleBlockEntity kettle))return;
        var index=PlanIndex.get(player.server.getRecipeManager());
        CatalogSearch.select(player,kettle,key,index.inputForKey(key,kettle.queryRack(count).input()),count);
    }
}
