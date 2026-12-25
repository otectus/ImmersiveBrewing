package com.otectus.immersivebrewing.network.packet;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.client.ClientPacketHandler;
import com.otectus.immersivebrewing.config.EffectivePolicy;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.Arrays;
import java.util.Objects;

/**
 * One chunk of the active server policy + brewing definitions payload (1.5.0 Protocol 10, §3.6, §4.6).
 *
 * <p>Every chunk carries the committed positive {@code syncEpoch}, definition {@code generation}, chunk {@code index}
 * and fixed {@code count}. Chunk 0 additionally carries {@code expectedIndexGeneration}, {@code totalDefinitionBytes}
 * and {@code policyVersion} (= 1) so clients assemble and commit definitions, policy and catalog support as one
 * matching atomic pair.
 */
public record DefinitionsSyncS2C(
        long syncEpoch,
        int generation,
        int index,
        int count,
        int expectedIndexGeneration,
        int totalDefinitionBytes,
        int policyVersion,
        byte[] data) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<DefinitionsSyncS2C> TYPE =
            new CustomPacketPayload.Type<>(ImmersiveBrewing.id("definitions_sync_s2_c"));
    public static final StreamCodec<FriendlyByteBuf, DefinitionsSyncS2C> STREAM_CODEC =
            StreamCodec.ofMember(DefinitionsSyncS2C::encode, DefinitionsSyncS2C::decode);

    public static final int CHUNK = 256 * 1024;
    public static final int MAX_CHUNKS = 16;
    public static final int MAX_TOTAL_BYTES = MAX_CHUNKS * CHUNK;

    /** Convenience constructor for non-zero chunks (index > 0). */
    public DefinitionsSyncS2C(long syncEpoch, int generation, int index, int count, byte[] data) {
        this(syncEpoch, generation, index, count, 0, 0, 0, data);
    }

    public DefinitionsSyncS2C {
        if (syncEpoch <= 0L) throw new IllegalArgumentException("syncEpoch must be positive: " + syncEpoch);
        if (generation < 0) throw new IllegalArgumentException("generation negative: " + generation);
        if (count < 1 || count > MAX_CHUNKS) throw new IllegalArgumentException("chunk count out of range: " + count);
        if (index < 0 || index >= count) throw new IllegalArgumentException("chunk index out of range: " + index + "/" + count);
        if (index == 0) {
            if (expectedIndexGeneration < 0) throw new IllegalArgumentException("expectedIndexGeneration negative: " + expectedIndexGeneration);
            if (totalDefinitionBytes < 1 || totalDefinitionBytes > MAX_TOTAL_BYTES) {
                throw new IllegalArgumentException("totalDefinitionBytes out of range: " + totalDefinitionBytes);
            }
            if (policyVersion != EffectivePolicy.POLICY_VERSION) {
                throw new IllegalArgumentException("unsupported policyVersion: " + policyVersion);
            }
        }
        if (data == null || data.length > CHUNK) {
            throw new IllegalArgumentException("chunk data length out of bounds: " + (data == null ? -1 : data.length));
        }
        data = Arrays.copyOf(data, data.length);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeVarLong(syncEpoch);
        buf.writeVarInt(generation);
        buf.writeVarInt(index);
        buf.writeVarInt(count);
        if (index == 0) {
            buf.writeVarInt(expectedIndexGeneration);
            buf.writeVarInt(totalDefinitionBytes);
            buf.writeVarInt(policyVersion);
        }
        buf.writeByteArray(data);
    }

    public static DefinitionsSyncS2C decode(FriendlyByteBuf buf) {
        long syncEpoch = buf.readVarLong();
        int generation = buf.readVarInt();
        int index = buf.readVarInt();
        int count = buf.readVarInt();
        if (syncEpoch <= 0L || generation < 0 || count < 1 || count > MAX_CHUNKS || index < 0 || index >= count) {
            throw new IllegalArgumentException("invalid DefinitionsSyncS2C header");
        }
        int expectedIndexGeneration = 0;
        int totalDefinitionBytes = 0;
        int policyVersion = 0;
        if (index == 0) {
            expectedIndexGeneration = buf.readVarInt();
            totalDefinitionBytes = buf.readVarInt();
            policyVersion = buf.readVarInt();
        }
        byte[] data = buf.readByteArray(CHUNK);
        return new DefinitionsSyncS2C(syncEpoch, generation, index, count,
                expectedIndexGeneration, totalDefinitionBytes, policyVersion, data);
    }

    public void handle(IPayloadContext ctx) {
        ClientPacketHandler.definitions(this);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof DefinitionsSyncS2C other)) return false;
        return syncEpoch == other.syncEpoch
                && generation == other.generation
                && index == other.index
                && count == other.count
                && expectedIndexGeneration == other.expectedIndexGeneration
                && totalDefinitionBytes == other.totalDefinitionBytes
                && policyVersion == other.policyVersion
                && Arrays.equals(data, other.data);
    }

    @Override
    public int hashCode() {
        return Objects.hash(syncEpoch, generation, index, count, expectedIndexGeneration, totalDefinitionBytes, policyVersion,
                Arrays.hashCode(data));
    }
}
