package com.otectus.immersivebrewing.network.packet;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.blockentity.BatchStaging;
import com.otectus.immersivebrewing.blockentity.StationVisual;
import com.otectus.immersivebrewing.client.ClientPacketHandler;
import com.otectus.immersivebrewing.menu.StationMenu;
import com.otectus.immersivebrewing.network.DisplayStacks;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;

/**
 * Correlated batch-staging preview response (Protocol 10 §3.6): echoes menu/focus context, request ID, sync epoch,
 * station incarnation, count, kit mode, carrier slot, and bounded {@link DisplayStacks.Summary} remainders.
 */
public record BatchPreviewS2C(
        BlockPos pos,
        int menuId,
        int focusEpoch,
        int request,
        long syncEpoch,
        UUID incarnation,
        String plan,
        int count,
        BatchStaging.Kits kits,
        int carrier,
        long revision,
        @Nullable Component problem,
        int extraction,
        int paddleUses,
        DisplayStacks.Summary remainders) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<BatchPreviewS2C> TYPE =
            new CustomPacketPayload.Type<>(ImmersiveBrewing.id("batch_preview_s2c"));
    public static final StreamCodec<RegistryFriendlyByteBuf, BatchPreviewS2C> STREAM_CODEC =
            StreamCodec.ofMember(BatchPreviewS2C::encode, BatchPreviewS2C::decode);
    public static final int MAX_PLAN_LEN = 2048;

    public BatchPreviewS2C {
        if (menuId < StationMenu.FOCUS_MENU_ID || focusEpoch < 0 || request < 0 || syncEpoch < 0) {
            throw new IllegalArgumentException("batch preview correlation bounds");
        }
        if (incarnation == null) incarnation = StationVisual.NONE;
        if (plan == null || plan.length() > MAX_PLAN_LEN) throw new IllegalArgumentException("batch preview plan length");
        if (count < 1 || count > 6) throw new IllegalArgumentException("batch preview count bounds");
        if (!BatchStaging.validCarrierSlot(carrier)) throw new IllegalArgumentException("batch preview carrier bounds");
        remainders = remainders == null ? DisplayStacks.Summary.EMPTY : remainders;
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    /** Convenience factory from raw remainder stacks. */
    public static BatchPreviewS2C of(
            BlockPos pos, int menuId, int focusEpoch, int request, long syncEpoch, UUID incarnation,
            String plan, int count, BatchStaging.Kits kits, int carrier, long revision,
            @Nullable Component problem, int extraction, int paddleUses, List<ItemStack> rawRemainders) {
        return new BatchPreviewS2C(pos, menuId, focusEpoch, request, syncEpoch, incarnation,
                plan, count, kits, carrier, revision, problem, extraction, paddleUses,
                DisplayStacks.summarize(rawRemainders));
    }

    public void encode(FriendlyByteBuf b) {
        int start = b.writerIndex();
        b.writeBlockPos(pos);
        b.writeVarInt(menuId);
        b.writeVarInt(focusEpoch);
        b.writeVarInt(request);
        b.writeVarLong(syncEpoch);
        b.writeUUID(incarnation);
        b.writeUtf(plan, MAX_PLAN_LEN);
        b.writeByte(count);
        b.writeEnum(kits);
        b.writeVarInt(carrier);
        b.writeLong(revision);
        b.writeBoolean(problem != null);
        if (problem != null) DisplayStacks.writeComponent(b, problem);
        b.writeVarInt(extraction);
        b.writeVarInt(paddleUses);
        remainders.write(b);
        int written = b.writerIndex() - start;
        if (written > DisplayStacks.MAX_PAGE_BYTES) {
            throw new IllegalArgumentException("batch preview exceeds " + DisplayStacks.MAX_PAGE_BYTES + " bytes: " + written);
        }
    }

    public static BatchPreviewS2C decode(FriendlyByteBuf b) {
        int start = b.readerIndex();
        BlockPos pos = b.readBlockPos();
        int menuId = b.readVarInt();
        int focusEpoch = b.readVarInt();
        int request = b.readVarInt();
        long syncEpoch = b.readVarLong();
        UUID incarnation = b.readUUID();
        String plan = b.readUtf(MAX_PLAN_LEN);
        int count = b.readUnsignedByte();
        BatchStaging.Kits kits = b.readEnum(BatchStaging.Kits.class);
        int carrier = b.readVarInt();
        long revision = b.readLong();
        Component problem = b.readBoolean() ? DisplayStacks.readComponent(b) : null;
        int extraction = b.readVarInt();
        int paddleUses = b.readVarInt();
        DisplayStacks.Summary remainders = DisplayStacks.Summary.read(b);
        if (b.readerIndex() - start > DisplayStacks.MAX_PAGE_BYTES) {
            throw new IllegalArgumentException("batch preview exceeds " + DisplayStacks.MAX_PAGE_BYTES + " bytes");
        }
        return new BatchPreviewS2C(pos, menuId, focusEpoch, request, syncEpoch, incarnation,
                plan, count, kits, carrier, revision, problem, extraction, paddleUses, remainders);
    }

    public void handle(IPayloadContext ctx) {
        ClientPacketHandler.batchPreview(this);
    }
}
