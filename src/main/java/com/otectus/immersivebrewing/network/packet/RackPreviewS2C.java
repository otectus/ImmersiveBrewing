package com.otectus.immersivebrewing.network.packet;

import com.otectus.immersivebrewing.blockentity.ApothecaryRackBlockEntity;
import com.otectus.immersivebrewing.client.ClientPacketHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Server-computed preview or commit outcome for an Apothecary Rack transfer (Protocol 10 §3.6, discriminator 35).
 */
public record RackPreviewS2C(
        BlockPos pos,
        int menuId,
        int request,
        RackTransferC2S.Direction direction,
        int carrierSlot,
        int movable,
        int remaining,
        int firstBlockingShelf,
        String reasonKey) {

    public static final int MAX_COUNT = 384;
    public static final int MAX_REASON_LEN = 512;
    public static volatile Consumer<RackPreviewS2C> clientHandler = msg ->
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientPacketHandler.rackPreview(msg));

    public RackPreviewS2C {
        if (menuId < 0) throw new IllegalArgumentException("rack preview menuId < 0");
        if (request < 0) throw new IllegalArgumentException("rack preview request < 0");
        if (!RackTransferC2S.validExplicitCarrier(carrierSlot)) {
            throw new IllegalArgumentException("rack preview carrier slot invalid: " + carrierSlot);
        }
        if (movable < 0 || movable > MAX_COUNT || remaining < 0 || remaining > MAX_COUNT) {
            throw new IllegalArgumentException("rack preview counts out of bounds: " + movable + "/" + remaining);
        }
        if (firstBlockingShelf < -1 || firstBlockingShelf >= ApothecaryRackBlockEntity.SLOTS) {
            throw new IllegalArgumentException("rack preview blocking shelf out of bounds: " + firstBlockingShelf);
        }
        if (reasonKey == null) reasonKey = "";
        if (reasonKey.length() > MAX_REASON_LEN) {
            throw new IllegalArgumentException("rack preview reason exceeds " + MAX_REASON_LEN + " chars");
        }
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeBlockPos(pos);
        buf.writeVarInt(menuId);
        buf.writeVarInt(request);
        buf.writeEnum(direction);
        buf.writeVarInt(carrierSlot);
        buf.writeVarInt(movable);
        buf.writeVarInt(remaining);
        buf.writeByte(firstBlockingShelf);
        buf.writeUtf(reasonKey, MAX_REASON_LEN);
    }

    public static RackPreviewS2C decode(FriendlyByteBuf buf) {
        BlockPos pos = buf.readBlockPos();
        int menuId = buf.readVarInt();
        int request = buf.readVarInt();
        RackTransferC2S.Direction direction = buf.readEnum(RackTransferC2S.Direction.class);
        int carrierSlot = buf.readVarInt();
        int movable = buf.readVarInt();
        int remaining = buf.readVarInt();
        int blocking = buf.readByte();
        String reason = buf.readUtf(MAX_REASON_LEN);
        return new RackPreviewS2C(pos, menuId, request, direction, carrierSlot, movable, remaining, blocking, reason);
    }

    public void handle(Supplier<NetworkEvent.Context> ctx) {
        clientHandler.accept(this);
    }
}
