package com.otectus.immersivebrewing.network.packet;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.network.DisplayStacks;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.UUID;
import java.util.function.Consumer;

/**
 * A station's compact material/control snapshot for everyone tracking its chunk (handoff 15, Protocol 10 §3.6):
 * prefixed with dimension ID and station incarnation UUID, bounded strictly to {@link #MAX_BYTES} actual wire bytes.
 * Never carries the ledger, an inventory or anyone's notebook. Stale revisions or mismatched dimension/incarnation
 * envelopes are ignored by the receiver.
 */
public record WorkshopSnapshotS2C(ResourceLocation dimension, BlockPos pos, UUID incarnation, long revision, CompoundTag snapshot)
        implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<WorkshopSnapshotS2C> TYPE =
            new CustomPacketPayload.Type<>(ImmersiveBrewing.id("workshop_snapshot_s2c"));
    public static final StreamCodec<FriendlyByteBuf, WorkshopSnapshotS2C> STREAM_CODEC =
            StreamCodec.ofMember(WorkshopSnapshotS2C::encode, WorkshopSnapshotS2C::decode);
    public static final int MAX_BYTES = DisplayStacks.MAX_WORKSHOP_NBT_BYTES;
    public static final int MAX_DIMENSION_LENGTH = 256;
    public static volatile Consumer<WorkshopSnapshotS2C> clientHandler = message -> {};

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public void encode(FriendlyByteBuf buf) {
        int nbtBytes = DisplayStacks.measuredNbtSize(snapshot);
        if (nbtBytes > MAX_BYTES) {
            throw new IllegalArgumentException("workshop snapshot exceeds " + MAX_BYTES + " bytes: " + nbtBytes);
        }
        buf.writeUtf(dimension.toString(), MAX_DIMENSION_LENGTH);
        buf.writeBlockPos(pos);
        buf.writeUUID(incarnation);
        buf.writeVarLong(revision);
        buf.writeNbt(snapshot);
    }

    public static WorkshopSnapshotS2C decode(FriendlyByteBuf buf) {
        ResourceLocation dim = ResourceLocation.tryParse(buf.readUtf(MAX_DIMENSION_LENGTH));
        if (dim == null) throw new IllegalArgumentException("invalid workshop snapshot dimension");
        BlockPos pos = buf.readBlockPos();
        UUID incarnation = buf.readUUID();
        long revision = buf.readVarLong();
        if (revision < 0) throw new IllegalArgumentException("negative workshop snapshot revision");
        int start = buf.readerIndex();
        CompoundTag tag = buf.readNbt(NbtAccounter.create(MAX_BYTES * 8L)) instanceof CompoundTag ct ? ct : new CompoundTag();
        int wireBytes = buf.readerIndex() - start;
        if (wireBytes > MAX_BYTES) {
            throw new IllegalArgumentException("workshop snapshot wire size exceeds " + MAX_BYTES + " bytes: " + wireBytes);
        }
        return new WorkshopSnapshotS2C(dim, pos, incarnation, revision, tag);
    }

    public void handle(IPayloadContext ctx) {
        clientHandler.accept(this);
    }
}
