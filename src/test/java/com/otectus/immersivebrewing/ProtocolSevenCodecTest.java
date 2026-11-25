package com.otectus.immersivebrewing;

import com.otectus.immersivebrewing.integration.diegesis.HostPreference;
import com.otectus.immersivebrewing.interaction.EffectActor;
import com.otectus.immersivebrewing.network.packet.StationEffectEvent;
import com.otectus.immersivebrewing.network.packet.WorkshopHostC2S;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** The protocol 7 wire additions: an effect's actor, and the client's presentation host (bounded). */
class ProtocolSevenCodecTest {
    @Test
    void effectEventsCarryTheirActor() {
        UUID actor = UUID.randomUUID();
        StationEffectEvent event = new StationEffectEvent(new BlockPos(1, 2, 3), UUID.randomUUID(), UUID.randomUUID(), 7, 100, 3,
                StationEffectEvent.Kind.PRESS, 2, 1, actor);
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        event.encode(buf);
        assertEquals(event, StationEffectEvent.decode(buf));
        assertEquals(0, buf.readableBytes());
    }

    @Test
    void effectsWithoutAnActorSayNone() {
        StationEffectEvent event = new StationEffectEvent(BlockPos.ZERO, UUID.randomUUID(), UUID.randomUUID(), 1, 1, 0,
                StationEffectEvent.Kind.COMPLETE, 0, 0);
        assertEquals(EffectActor.NONE, event.actor());
    }

    @Test
    void theHostPreferenceIsBounded() {
        for (HostPreference.Host host : HostPreference.Host.values()) {
            FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
            new WorkshopHostC2S(host).encode(buf);
            assertEquals(host, WorkshopHostC2S.decode(buf).host());
        }
        FriendlyByteBuf forged = new FriendlyByteBuf(Unpooled.buffer());
        forged.writeByte(99);
        assertEquals(HostPreference.Host.NATIVE, WorkshopHostC2S.decode(forged).host(), "an unknown host falls back to native");
    }
}
