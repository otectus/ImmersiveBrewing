package com.otectus.immersivebrewing.integration.diegesis;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Each connected player's chosen presentation host (server side, never saved). A player who has not said anything yet
 * (or a fake player: automation, tests) gets the native host, which is exactly the 1.2 behaviour. A server without Diegesis
 * hosts no library sessions, so there every player gets the native host, whatever their client asks for.
 */
public final class HostPreference {
    /** NATIVE: Brewing's own camera and screen (INSTANT and EYE styles). DIEGESIS: the cinematic Diegesis station host. */
    public enum Host { NATIVE, DIEGESIS }

    private static final Map<UUID, Host> HOSTS = new ConcurrentHashMap<>();

    public static void set(UUID player, Host host) {
        if (host == Host.NATIVE || !DiegesisPresence.loaded()) HOSTS.remove(player);
        else HOSTS.put(player, host);
    }

    public static Host of(UUID player) {
        return HOSTS.getOrDefault(player, Host.NATIVE);
    }

    public static void forget(UUID player) {
        HOSTS.remove(player);
    }

    public static void clear() {
        HOSTS.clear();
    }

    private HostPreference() {}
}
