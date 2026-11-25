package com.otectus.immersivebrewing.network.packet;

import com.otectus.immersivebrewing.integration.diegesis.HostPreference;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Which host should present this client's working views (protocol 7): the Diegesis close-up host, or the native host for the
 * camera styles the library can not express (instant cut, eye level) and for players who chose it. Sent at login and when
 * the client options change. Presentation only: it grants no reach, opens nothing by itself and changes no rule; the server
 * still opens a view only after an ordinary validated block use.
 */
public record WorkshopHostC2S(HostPreference.Host host) {
    public void encode(FriendlyByteBuf buf) {
        buf.writeByte(host.ordinal());
    }

    public static WorkshopHostC2S decode(FriendlyByteBuf buf) {
        int id = buf.readByte();
        HostPreference.Host[] all = HostPreference.Host.values();
        return new WorkshopHostC2S(id >= 0 && id < all.length ? all[id] : HostPreference.Host.NATIVE);
    }

    public void handle(Supplier<NetworkEvent.Context> context) {
        var player = context.get().getSender();
        if (player != null) HostPreference.set(player.getUUID(), host);
    }
}
