package com.otectus.immersivebrewing.network.packet;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.interaction.WorkshopIntent;
import com.otectus.immersivebrewing.interaction.WorkshopIntents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.UUID;

/**
 * The compact action envelope of the hands-on workshop (handoff 12.2): station dimension and position, the batch the
 * client believes it is acting on, the working-view epoch it was sent from, a per-player sequence (the operation id an
 * acknowledgement names), the part, the action, bounded action data and the revision the client saw for what the action
 * commits. The client sends intent only; every field is re-validated on the server, and a malformed envelope is dropped as
 * a violation.
 */
public record WorkshopIntentC2S(ResourceLocation dimension, BlockPos pos, UUID job, int epoch, int sequence, int part, int action, int argument,
                                float x, float z, int flags, long expected, int assistTimeHundredths, int assistBandHundredths)
        implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<WorkshopIntentC2S> TYPE =
            new CustomPacketPayload.Type<>(ImmersiveBrewing.id("workshop_intent_c2_s"));
    public static final StreamCodec<FriendlyByteBuf, WorkshopIntentC2S> STREAM_CODEC =
            StreamCodec.ofMember(WorkshopIntentC2S::encode, WorkshopIntentC2S::decode);

    public static final int CONTACT = 1;
    public static final int OFFHAND = 2;
    public static final int BATCH = 4;
    /** The sender wants a {@link WorkshopAckS2C} for this envelope (commits: pours, doses, fills, takes, set-out). */
    public static final int ACK = 8;
    /** Effort occupies bits 4-5. */
    public static final int EFFORT_SHIFT = 4;
    /** The held tool is worked deep, at the bottom of the material. */
    public static final int DEEP = 64;
    /** The action also accepts the displayed recipe page ({@link #expected} is its revision). */
    public static final int SETUP = 128;
    /** Stands in for an unparseable dimension id: never matches a real level, so the server refuses the envelope. */
    public static final ResourceLocation INVALID = ImmersiveBrewing.id("invalid_dimension");
    public static final int MAX_ASSIST_TIME = 50;
    public static final int MAX_ASSIST_BAND = 25;

    /** An envelope with default assist (1.00 / 1.00). */
    public WorkshopIntentC2S(ResourceLocation dimension, BlockPos pos, UUID job, int epoch, int sequence, int part, int action, int argument,
                             float x, float z, int flags, long expected) {
        this(dimension, pos, job, epoch, sequence, part, action, argument, x, z, flags, expected, 0, 0);
    }

    /** An envelope without an epoch, acknowledgement or revision (server code and protocol tests). */
    public WorkshopIntentC2S(ResourceLocation dimension, BlockPos pos, UUID job, int sequence, int part, int action, int argument,
                             float x, float z, int flags) {
        this(dimension, pos, job, WorkshopIntent.ANY_EPOCH, sequence, part, action, argument, x, z, flags, WorkshopIntent.NO_REVISION, 0, 0);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static int flags(boolean contact, boolean offhand, boolean batch, int effort) {
        return (contact ? CONTACT : 0) | (offhand ? OFFHAND : 0) | (batch ? BATCH : 0) | (Math.max(0, Math.min(2, effort)) << EFFORT_SHIFT);
    }

    public boolean wantsAck() {
        return (flags & ACK) != 0;
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeResourceLocation(dimension);
        buf.writeBlockPos(pos);
        buf.writeUUID(job);
        buf.writeVarInt(epoch);
        buf.writeVarInt(sequence);
        buf.writeByte(part);
        buf.writeByte(action);
        buf.writeVarInt(argument);
        buf.writeFloat(x);
        buf.writeFloat(z);
        buf.writeByte(flags);
        buf.writeVarLong(expected);
        buf.writeByte(Math.max(0, Math.min(255, assistTimeHundredths)));
        buf.writeByte(Math.max(0, Math.min(255, assistBandHundredths)));
    }

    public static WorkshopIntentC2S decode(FriendlyByteBuf buf) {
        ResourceLocation parsed = ResourceLocation.tryParse(buf.readUtf(256));
        ResourceLocation dimension = parsed == null ? INVALID : parsed;
        return new WorkshopIntentC2S(dimension, buf.readBlockPos(), buf.readUUID(), buf.readVarInt(), buf.readVarInt(), buf.readUnsignedByte(),
                buf.readUnsignedByte(), buf.readVarInt(), buf.readFloat(), buf.readFloat(), buf.readUnsignedByte(), buf.readVarLong(),
                buf.readUnsignedByte(), buf.readUnsignedByte());
    }

    public void handle(IPayloadContext ctx) {
        if (ctx.player() instanceof ServerPlayer player) WorkshopIntents.receive(player, this);
    }
}
