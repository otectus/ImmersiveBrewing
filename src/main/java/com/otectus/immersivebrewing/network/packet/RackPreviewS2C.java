package com.otectus.immersivebrewing.network.packet;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.blockentity.ApothecaryRackBlockEntity;
import com.otectus.immersivebrewing.client.ClientPacketHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.function.Consumer;

/**
 * Server-computed preview or commit outcome for an Apothecary Rack transfer (Protocol 10 §3.6).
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
        String reasonKey) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<RackPreviewS2C> TYPE =
            new CustomPacketPayload.Type<>(ImmersiveBrewing.id("rack_preview_s2c"));
    public static final StreamCodec<FriendlyByteBuf, RackPreviewS2C> STREAM_CODEC =
            StreamCodec.ofMember(RackPreviewS2C::encode, RackPreviewS2C::decode);

    public static final int MAX_COUNT = 384;
    public static final int MAX_REASON_LEN = 512;
    public static volatile Consumer<RackPreviewS2C> clientHandler = msg -> ClientPacketHandler.rackPreview(msg);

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

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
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

    public void handle(IPayloadContext ctx) {
        clientHandler.accept(this);
    }
}
