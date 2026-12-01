package com.otectus.immersivebrewing;

import com.otectus.immersivebrewing.interaction.EffectActor;
import com.otectus.immersivebrewing.network.ModNetwork;
import com.otectus.immersivebrewing.network.packet.StationEffectEvent;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** The protocol 8 wire contract: effect actors and protocol version 8. */
class ProtocolEightCodecTest {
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
    void protocolEightAndEffectActors() {
        assertEquals("8", ModNetwork.VERSION);
        UUID actor = UUID.randomUUID();
        assertEquals(EffectActor.NONE, EffectActor.current(), "an actor leaked outside an action");
        UUID seen = EffectActor.as(actor, EffectActor::current);
        assertEquals(actor, seen, "the actor was not current during the action");
        assertEquals(EffectActor.NONE, EffectActor.current(), "the actor outlived the action");
        UUID nested = EffectActor.as(actor, () -> EffectActor.as(null, EffectActor::current));
        assertEquals(EffectActor.NONE, nested, "a nested tick-driven effect must not borrow an actor");
    }
}
