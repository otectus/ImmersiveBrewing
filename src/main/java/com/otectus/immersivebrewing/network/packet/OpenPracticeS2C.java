package com.otectus.immersivebrewing.network.packet;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.client.ClientPacketHandler;
import com.otectus.immersivebrewing.session.SessionKind;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * A practice setup resolved by the server (handoff 10): the same hands-on process parameters a real batch of that route
 * or reagent would use, and what to show (doses, servings, the output's look). The client runs it locally at an idle
 * station; nothing it does is ever sent back, so practice can create no item, quality metadata, XP or advancement.
 */
public record OpenPracticeS2C(SessionKind kind, CompoundTag practice) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<OpenPracticeS2C> TYPE =
            new CustomPacketPayload.Type<>(ImmersiveBrewing.id("open_practice_s2c"));
    public static final StreamCodec<FriendlyByteBuf, OpenPracticeS2C> STREAM_CODEC =
            StreamCodec.ofMember(OpenPracticeS2C::encode, OpenPracticeS2C::decode);
    public static final long MAX_BYTES = 16 * 1024;

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeEnum(kind);
        buf.writeNbt(practice);
    }

    public static OpenPracticeS2C decode(FriendlyByteBuf buf) {
        SessionKind kind = buf.readEnum(SessionKind.class);
        return new OpenPracticeS2C(kind, buf.readNbt(NbtAccounter.create(MAX_BYTES * 8)) instanceof CompoundTag tag ? tag : new CompoundTag());
    }

    public void handle(IPayloadContext ctx) {
        ClientPacketHandler.practice(this);
    }
}
