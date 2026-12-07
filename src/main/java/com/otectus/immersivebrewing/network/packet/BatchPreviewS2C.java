package com.otectus.immersivebrewing.network.packet;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.client.ClientPacketHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.ArrayList;
import java.util.List;

public record BatchPreviewS2C(BlockPos pos, String plan, long revision, Component problem, int extraction, int paddleUses, List<ItemStack> remainders) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<BatchPreviewS2C> TYPE =
            new CustomPacketPayload.Type<>(ImmersiveBrewing.id("batch_preview_s2c"));
    public static final StreamCodec<RegistryFriendlyByteBuf, BatchPreviewS2C> STREAM_CODEC =
            StreamCodec.ofMember(BatchPreviewS2C::encode, BatchPreviewS2C::decode);
    private static final int MAX_REMAINDERS = 32;

    public BatchPreviewS2C {
        if (remainders.size() > MAX_REMAINDERS) throw new IllegalArgumentException("batch remainder count");
        remainders = remainders.stream().map(ItemStack::copy).toList();
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public void encode(RegistryFriendlyByteBuf b) {
        b.writeBlockPos(pos);
        b.writeUtf(plan, 2048);
        b.writeLong(revision);
        b.writeBoolean(problem != null);
        if (problem != null) ComponentSerialization.TRUSTED_STREAM_CODEC.encode(b, problem);
        b.writeVarInt(extraction);
        b.writeVarInt(paddleUses);
        b.writeVarInt(remainders.size());
        for (ItemStack stack : remainders) ItemStack.OPTIONAL_STREAM_CODEC.encode(b, stack);
    }

    public static BatchPreviewS2C decode(RegistryFriendlyByteBuf b) {
        BlockPos pos = b.readBlockPos();
        String plan = b.readUtf(2048);
        long revision = b.readLong();
        Component problem = b.readBoolean() ? ComponentSerialization.TRUSTED_STREAM_CODEC.decode(b) : null;
        int extraction = b.readVarInt(), paddleUses = b.readVarInt(), count = b.readVarInt();
        if (count < 0 || count > MAX_REMAINDERS) throw new IllegalArgumentException("batch remainder count");
        List<ItemStack> remainders = new ArrayList<>(count);
        for (int i = 0; i < count; i++) remainders.add(ItemStack.OPTIONAL_STREAM_CODEC.decode(b));
        return new BatchPreviewS2C(pos, plan, revision, problem, extraction, paddleUses, remainders);
    }

    public void handle(IPayloadContext ctx) {
        ClientPacketHandler.batchPreview(this);
    }
}
