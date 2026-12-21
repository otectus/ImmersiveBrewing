package com.otectus.immersivebrewing.network.packet;

import com.otectus.immersivebrewing.blockentity.StationVisual;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.NetworkEvent;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Compact observer update prefixed with dimension ID and station stateRevision (Protocol 10 §3.6), with no inventory or ledger payload. */
public record StationVisualS2C(ResourceLocation dimension, BlockPos pos, StationVisual visual, long stateRevision) {
    public static final int MAX_DIMENSION_LENGTH = 256;
    public static volatile Consumer<StationVisualS2C> clientHandler = packet -> {};

    public void encode(FriendlyByteBuf b) {
        b.writeUtf(dimension.toString(), MAX_DIMENSION_LENGTH);
        b.writeBlockPos(pos);
        visual.write(b);
        b.writeVarLong(stateRevision);
    }

    public static StationVisualS2C decode(FriendlyByteBuf b) {
        ResourceLocation dim = ResourceLocation.tryParse(b.readUtf(MAX_DIMENSION_LENGTH));
        if (dim == null) throw new IllegalArgumentException("invalid station visual dimension");
        return new StationVisualS2C(dim, b.readBlockPos(), StationVisual.read(b), b.readVarLong());
    }

    public void handle(Supplier<NetworkEvent.Context> context) {
        clientHandler.accept(this);
    }
}
