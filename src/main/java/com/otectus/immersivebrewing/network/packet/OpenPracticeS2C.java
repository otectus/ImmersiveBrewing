package com.otectus.immersivebrewing.network.packet;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.client.ClientPacketHandler;
import com.otectus.immersivebrewing.config.EffectivePolicy;
import com.otectus.immersivebrewing.network.DisplayStacks;
import com.otectus.immersivebrewing.session.SessionKind;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * A practice setup resolved by the server (handoff 10, Protocol 10 §3.6): carries server sync epoch and request ID,
 * bounded strictly to {@link #MAX_BYTES} actual wire bytes, with display-only exemplars. The client runs it locally
 * at an idle station; nothing it does is ever sent back.
 */
public record OpenPracticeS2C(long syncEpoch, int request, SessionKind kind, CompoundTag practice) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<OpenPracticeS2C> TYPE =
            new CustomPacketPayload.Type<>(ImmersiveBrewing.id("open_practice_s2c"));
    public static final StreamCodec<FriendlyByteBuf, OpenPracticeS2C> STREAM_CODEC =
            StreamCodec.ofMember(OpenPracticeS2C::encode, OpenPracticeS2C::decode);
    public static final int MAX_BYTES = DisplayStacks.MAX_PRACTICE_NBT_BYTES;

    public OpenPracticeS2C(SessionKind kind, CompoundTag practice) {
        this(EffectivePolicy.serverEpoch(), 0, kind, practice);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public OpenPracticeS2C withCorrelation(long syncEpoch, int request) {
        return new OpenPracticeS2C(syncEpoch, request, kind, practice);
    }

    public void encode(FriendlyByteBuf buf) {
        int nbtBytes = DisplayStacks.measuredNbtSize(practice);
        if (nbtBytes > MAX_BYTES) {
            throw new IllegalArgumentException("practice payload exceeds " + MAX_BYTES + " bytes: " + nbtBytes);
        }
        buf.writeVarLong(syncEpoch);
        buf.writeVarInt(request);
        buf.writeEnum(kind);
        buf.writeNbt(practice);
    }

    public static OpenPracticeS2C decode(FriendlyByteBuf buf) {
        long syncEpoch = buf.readVarLong();
        int request = buf.readVarInt();
        if (syncEpoch < 0 || request < 0) throw new IllegalArgumentException("invalid practice correlation");
        SessionKind kind = buf.readEnum(SessionKind.class);
        int start = buf.readerIndex();
        CompoundTag tag = buf.readNbt(NbtAccounter.create(MAX_BYTES * 8L)) instanceof CompoundTag ct ? ct : new CompoundTag();
        int wireBytes = buf.readerIndex() - start;
        if (wireBytes > MAX_BYTES) {
            throw new IllegalArgumentException("practice payload wire size exceeds " + MAX_BYTES + " bytes: " + wireBytes);
        }
        return new OpenPracticeS2C(syncEpoch, request, kind, tag);
    }

    public void handle(IPayloadContext ctx) {
        ClientPacketHandler.practice(this);
    }
}
