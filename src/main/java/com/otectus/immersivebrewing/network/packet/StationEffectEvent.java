package com.otectus.immersivebrewing.network.packet;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.interaction.EffectActor;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.UUID;
import java.util.function.Consumer;

/**
 * Accepted server action, never an instruction to play a client-supplied resource. Since protocol 7 it names the player whose
 * validated action caused it ({@code actor}, {@code EffectActor.NONE} for the station's own tick), so watchers pose that
 * brewer's body; a client never supplies it. {@code sequence} increases per station incarnation, so a repeated or reordered
 * event can be recognised and never replays a sound or a gesture.
 */
public record StationEffectEvent(BlockPos pos, UUID incarnation, UUID jobId, long sequence, long sampleTime,
                                 int simulationStep, Kind kind, int index, int outcome, UUID actor) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<StationEffectEvent> TYPE =
            new CustomPacketPayload.Type<>(ImmersiveBrewing.id("station_effect_event"));
    public static final StreamCodec<FriendlyByteBuf, StationEffectEvent> STREAM_CODEC =
            StreamCodec.ofMember(StationEffectEvent::encode, StationEffectEvent::decode);

    public StationEffectEvent(BlockPos pos, UUID incarnation, UUID jobId, long sequence, long sampleTime, int simulationStep, Kind kind,
                              int index, int outcome) {
        this(pos, incarnation, jobId, sequence, sampleTime, simulationStep, kind, index, outcome, EffectActor.NONE);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    /** Accepted outcomes observers hear and see. Appended kinds (POUR onwards) are the hands-on workshop's. */
    public enum Kind {
        LOAD, ADDITION, FOLD, RECEIVER, COMPLETE, SEAL, RECOVERY_INSTALL, COLLECT, WATER, VALVE,
        POUR, FILL, PRESS, RESUME, GRAB, DROP, SETTLED, BLOCKED
    }

    public static volatile Consumer<StationEffectEvent> clientHandler = packet -> {};

    public void encode(FriendlyByteBuf b) {
        b.writeBlockPos(pos);
        b.writeUUID(incarnation);
        b.writeUUID(jobId);
        b.writeVarLong(sequence);
        b.writeVarLong(sampleTime);
        b.writeVarInt(simulationStep);
        b.writeEnum(kind);
        b.writeVarInt(index);
        b.writeVarInt(outcome);
        b.writeUUID(actor);
    }

    public static StationEffectEvent decode(FriendlyByteBuf b) {
        return new StationEffectEvent(
                b.readBlockPos(),
                b.readUUID(),
                b.readUUID(),
                b.readVarLong(),
                b.readVarLong(),
                b.readVarInt(),
                b.readEnum(Kind.class),
                b.readVarInt(),
                b.readVarInt(),
                b.readUUID());
    }

    public void handle(IPayloadContext context) {
        clientHandler.accept(this);
    }
}
