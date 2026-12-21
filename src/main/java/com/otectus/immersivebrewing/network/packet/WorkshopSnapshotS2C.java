package com.otectus.immersivebrewing.network.packet;

import com.otectus.immersivebrewing.network.DisplayStacks;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.NetworkEvent;

import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * A station's compact material/control snapshot for everyone tracking its chunk (handoff 15, Protocol 10 §3.6):
 * prefixed with dimension ID and station incarnation UUID, bounded strictly to {@link #MAX_BYTES} actual wire bytes.
 * Never carries the ledger, an inventory or anyone's notebook. Stale revisions or mismatched dimension/incarnation
 * envelopes are ignored by the receiver.
 */
public record WorkshopSnapshotS2C(ResourceLocation dimension, BlockPos pos, UUID incarnation, long revision, CompoundTag snapshot) {
    public static final int MAX_BYTES = DisplayStacks.MAX_WORKSHOP_NBT_BYTES;
    public static final int MAX_DIMENSION_LENGTH = 256;
    public static volatile Consumer<WorkshopSnapshotS2C> clientHandler = message -> {};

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
        CompoundTag tag = buf.readNbt(new NbtAccounter(MAX_BYTES * 8L));
        int wireBytes = buf.readerIndex() - start;
        if (wireBytes > MAX_BYTES) {
            throw new IllegalArgumentException("workshop snapshot wire size exceeds " + MAX_BYTES + " bytes: " + wireBytes);
        }
        return new WorkshopSnapshotS2C(dim, pos, incarnation, revision, tag == null ? new CompoundTag() : tag);
    }

    public void handle(Supplier<NetworkEvent.Context> ctx) {
        clientHandler.accept(this);
    }
}
