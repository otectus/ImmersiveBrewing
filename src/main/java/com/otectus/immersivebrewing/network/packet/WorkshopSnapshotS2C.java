package com.otectus.immersivebrewing.network.packet;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.function.Consumer;

/**
 * A station's compact material/control snapshot for everyone tracking its chunk (handoff 15): process stage, quantised
 * temperature, circulation and trouble, portion states, visible tool poses and their holders. Never the ledger, an
 * inventory or anyone's notebook. Stale revisions are ignored by the receiver.
 */
public record WorkshopSnapshotS2C(BlockPos pos, long revision, CompoundTag snapshot) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<WorkshopSnapshotS2C> TYPE =
            new CustomPacketPayload.Type<>(ImmersiveBrewing.id("workshop_snapshot_s2c"));
    public static final StreamCodec<FriendlyByteBuf, WorkshopSnapshotS2C> STREAM_CODEC =
            StreamCodec.ofMember(WorkshopSnapshotS2C::encode, WorkshopSnapshotS2C::decode);
    public static final long MAX_BYTES = 8192;
    public static volatile Consumer<WorkshopSnapshotS2C> clientHandler = message -> {};

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeBlockPos(pos);
        buf.writeVarLong(revision);
        buf.writeNbt(snapshot);
    }

    public static WorkshopSnapshotS2C decode(FriendlyByteBuf buf) {
        BlockPos pos = buf.readBlockPos();
        long revision = buf.readVarLong();
        return new WorkshopSnapshotS2C(pos, revision,
                buf.readNbt(NbtAccounter.create(MAX_BYTES * 8)) instanceof CompoundTag tag ? tag : new CompoundTag());
    }

    public void handle(IPayloadContext ctx) {
        clientHandler.accept(this);
    }
}
