package com.otectus.immersivebrewing.network.packet;
import com.otectus.immersivebrewing.ImmersiveBrewing;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import com.otectus.immersivebrewing.client.ClientPacketHandler;
import com.otectus.immersivebrewing.minigame.SimData;
import net.minecraft.network.FriendlyByteBuf;

import java.util.UUID;

/** The server's authoritative simulation state at {@code step}, for client reconciliation (every half second). */
public record StateSnapshotS2C(UUID sessionId, int step, long[] state) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<StateSnapshotS2C> TYPE = new CustomPacketPayload.Type<>(ImmersiveBrewing.id("state_snapshot_s2_c"));
    public static final StreamCodec<FriendlyByteBuf, StateSnapshotS2C> STREAM_CODEC = StreamCodec.ofMember(StateSnapshotS2C::encode, StateSnapshotS2C::decode);
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public void encode(FriendlyByteBuf buf) {
        buf.writeUUID(sessionId);
        buf.writeVarInt(step);
        buf.writeLongArray(state);
    }

    public static StateSnapshotS2C decode(FriendlyByteBuf buf) {
        return new StateSnapshotS2C(buf.readUUID(), buf.readVarInt(), buf.readLongArray(null, SimData.MAX_LENGTH));
    }

    public void handle(IPayloadContext ctx) {
        ClientPacketHandler.snapshot(this);
    }
}
